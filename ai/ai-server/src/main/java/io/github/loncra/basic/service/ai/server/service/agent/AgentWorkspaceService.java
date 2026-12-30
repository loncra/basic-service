package io.github.loncra.basic.service.ai.server.service.agent;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.agentscope.harness.agent.filesystem.model.*;
import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.domain.body.agent.workspace.AgentWorkspaceContentBody;
import io.github.loncra.basic.service.ai.server.domain.body.agent.workspace.AgentWorkspaceNodeBody;
import io.github.loncra.basic.service.ai.server.domain.body.agent.workspace.AgentWorkspacePathBody;
import io.github.loncra.basic.service.ai.server.domain.body.agent.workspace.AgentWorkspaceRenameBody;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentRuntimeResolver;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemFactory;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@Component
@RequiredArgsConstructor
public class AgentWorkspaceService extends AgentExecuteChannelService<AgentRuntimeResolver> {

    private final AgentConversationService agentConversationService;

    private AbstractFilesystem getWorkspaceFilesystem(
            IdValueMetadata<String, BasicSourceOfTruthMetadata> sourceOfTruth,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        SourceOfTruthMetadata execution = CastUtils.of(sourceOfTruth.getValue(), SourceOfTruthMetadata.class);
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);
        AgentConversationEntity workspace = Objects.requireNonNull(
                agentConversationService.get(sourceOfTruth.getId(), execution),
                "找不到 ID 为 [" + sourceOfTruth.getId() + "] 的工作空间"
        );
        PrincipalDetailsConstants.equals(workspace, token);
        SystemException.isTrue(
                AgentConversationTypeEnum.WORKSPACE_TYPES.contains(workspace.getType()),
                "ID 为 [" + sourceOfTruth.getId() + "] 的记录不是工作空间"
        );
        return getChannelResolver(execution.getChannel()).getWorkspaceFilesystem(execution, workspace);
    }

    private String normalizeWorkspacePath(String path) {
        String value = StringUtils.defaultString(path).replace('\\', '/').trim();
        boolean rooted = value.startsWith(AntPathMatcher.DEFAULT_PATH_SEPARATOR);
        while (value.startsWith(AntPathMatcher.DEFAULT_PATH_SEPARATOR)) {
            value = value.substring(1);
        }
        while (value.endsWith(AntPathMatcher.DEFAULT_PATH_SEPARATOR)) {
            value = value.substring(0, value.length() - 1);
        }
        if (value.isEmpty()) {
            return StringUtils.EMPTY;
        }
        for (String segment : value.split(AntPathMatcher.DEFAULT_PATH_SEPARATOR)) {
            SystemException.isTrue(StringUtils.isNotBlank(segment) && !".".equals(segment) && !"..".equals(segment), "路径越出工作空间执行目录");
        }
        return rooted ? AntPathMatcher.DEFAULT_PATH_SEPARATOR + value : value;
    }

    public List<AgentWorkspaceNodeBody> list(
            AgentWorkspacePathBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        String path = normalizeWorkspacePath(body.getPath());
        AbstractFilesystem filesystem = getWorkspaceFilesystem(body.getSourceOfTruth(), token, deviceIdentified);
        LsResult result = filesystem.ls(RuntimeContext.empty(), path);
        SystemException.isTrue(result.isSuccess(), result.error());
        List<AgentWorkspaceNodeBody> nodes = new LinkedList<>();
        List<FileInfo> entries = result.entries() == null ? List.of() : result.entries();
        for (FileInfo info : entries) {
            AgentWorkspaceNodeBody node = new AgentWorkspaceNodeBody();
            String itemPath = StringUtils.defaultString(info.path()).replace('\\', '/');
            node.setPath(itemPath);
            int slash = itemPath.lastIndexOf('/');
            node.setName(slash >= 0 ? itemPath.substring(slash + 1) : itemPath);
            node.setDir(info.isDirectory());
            node.setSize(info.size());
            nodes.add(node);
        }
        return nodes;
    }

    public AgentWorkspaceContentBody download(
            AgentWorkspacePathBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        String path = normalizeWorkspacePath(body.getPath());
        SystemException.isTrue(StringUtils.isNotBlank(path), "文件路径不能为空");
        AbstractFilesystem filesystem = getWorkspaceFilesystem(body.getSourceOfTruth(), token, deviceIdentified);
        List<FileDownloadResponse> responses = filesystem.downloadFiles(RuntimeContext.empty(), List.of(path));
        SystemException.isTrue(responses != null && !responses.isEmpty(), "下载文件失败");
        FileDownloadResponse response = responses.getFirst();
        SystemException.isTrue(response.isSuccess() && response.content() != null, response.error());
        AgentWorkspaceContentBody content = new AgentWorkspaceContentBody();
        content.setPath(path);
        content.setContent(Base64.getEncoder().encodeToString(response.content()));
        content.setEncoding("base64");
        return content;
    }

    public void upload(
            IdValueMetadata<String, BasicSourceOfTruthMetadata> sourceOfTruth,
            String path,
            MultipartFile[] files,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        String dir = normalizeWorkspacePath(path);
        SystemException.isTrue(files != null && files.length > 0, "上传文件不能为空");
        AbstractFilesystem filesystem = getWorkspaceFilesystem(sourceOfTruth, token, deviceIdentified);
        RuntimeContext context = RuntimeContext.empty();
        List<Map.Entry<String, byte[]>> payload = new LinkedList<>();
        for (MultipartFile file : files) {
            String originalFilename = file.getOriginalFilename();
            SystemException.isTrue(StringUtils.isNotBlank(originalFilename), "上传文件名不能为空");
            String relative = originalFilename.replace('\\', '/');
            String target = normalizeWorkspacePath(StringUtils.isBlank(dir) ? relative : dir + AntPathMatcher.DEFAULT_PATH_SEPARATOR + relative);
            if (filesystem.exists(context, target)) {
                SourceOfTruthFilesystemFactory.deleteFile(filesystem, target);
            }
            payload.add(Map.entry(target, SystemException.convertSupplier(file::getBytes)));
        }
        for (FileUploadResponse response : filesystem.uploadFiles(context, payload)) {
            SystemException.isTrue(response.isSuccess(), response.error());
        }
    }

    public void rename(
            AgentWorkspaceRenameBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        String path = normalizeWorkspacePath(body.getPath());
        String name = StringUtils.trimToEmpty(body.getName());
        SystemException.isTrue(StringUtils.isNotBlank(path), "文件路径不能为空");
        SystemException.isTrue(StringUtils.isNotBlank(name) && !name.contains(AntPathMatcher.DEFAULT_PATH_SEPARATOR) && !name.contains("\\") && !".".equals(name) && !"..".equals(name), "名称不合法");
        int slash = path.lastIndexOf(AntPathMatcher.DEFAULT_PATH_SEPARATOR);
        String target = normalizeWorkspacePath(slash >= 0 ? path.substring(0, slash + 1) + name : name);
        AbstractFilesystem filesystem = getWorkspaceFilesystem(body.getSourceOfTruth(), token, deviceIdentified);
        WriteResult moved = filesystem.move(RuntimeContext.empty(), path, target);
        SystemException.isTrue(moved.isSuccess(), moved.error());
    }

    public void delete(
            AgentWorkspacePathBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        String path = normalizeWorkspacePath(body.getPath());
        SystemException.isTrue(StringUtils.isNotBlank(path), "文件路径不能为空");
        AbstractFilesystem filesystem = getWorkspaceFilesystem(body.getSourceOfTruth(), token, deviceIdentified);
        SourceOfTruthFilesystemFactory.deleteFile(filesystem, path);
    }
}
