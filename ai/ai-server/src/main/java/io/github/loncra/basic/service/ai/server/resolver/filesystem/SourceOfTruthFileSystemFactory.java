package io.github.loncra.basic.service.ai.server.resolver.filesystem;

import cn.hutool.core.text.AntPathMatcher;
import com.fasterxml.jackson.core.type.TypeReference;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.agentscope.harness.agent.filesystem.model.FileData;
import io.agentscope.harness.agent.filesystem.model.LsResult;
import io.agentscope.harness.agent.filesystem.model.ReadResult;
import io.agentscope.harness.agent.filesystem.model.WriteResult;
import io.agentscope.harness.agent.workspace.WorkspaceConstants;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.RestResult;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Component;

import java.util.LinkedList;
import java.util.List;
import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
public class SourceOfTruthFileSystemFactory {

    private static final String EMPTY_FILE = "System reminder: File exists but has empty contents";

    public static final String TRANSCRIPTS_DIR = "transcripts";

    public static final String WORKSPACE_DIR = "workspace";

    public static final String CONVERSATIONS_DIR = "conversations";

    public static final String MESSAGES_DIR = "messages";

    public static final String INDEXES_DIR = "indexes";

    public static final String STATE_DIR = "state";

    public static final String JSON_SUFFIX = ".json";

    public static final String JSONL_SUFFIX = ".jsonl";

    /** 列表状态的哈希校验文件后缀，用于判断列表是纯追加还是被改写。 */
    public static final String HASH_SUFFIX = ".hash";

    public static final String PRINCIPAL_UNSAFE_PATTERN = "[^a-zA-Z0-9_\\-.]";

    public static final List<UserLevelRoute> USER_LEVEL_ROUTES = List.of(
            new UserLevelRoute(WorkspaceConstants.AGENTS_MD, WorkspaceConstants.AGENTS_MD),
            new UserLevelRoute(WorkspaceConstants.MEMORY_MD, WorkspaceConstants.MEMORY_MD),
            new UserLevelRoute(WorkspaceConstants.TOOLS_JSON, WorkspaceConstants.TOOLS_JSON),
            new UserLevelRoute(WorkspaceConstants.MEMORY_DIR + AntPathMatcher.DEFAULT_PATH_SEPARATOR, WorkspaceConstants.MEMORY_DIR),
            new UserLevelRoute(WorkspaceConstants.KNOWLEDGE_DIR + AntPathMatcher.DEFAULT_PATH_SEPARATOR, WorkspaceConstants.KNOWLEDGE_DIR),
            new UserLevelRoute(WorkspaceConstants.AGENTS_DIR + AntPathMatcher.DEFAULT_PATH_SEPARATOR, WorkspaceConstants.AGENTS_DIR),
            new UserLevelRoute(TRANSCRIPTS_DIR + AntPathMatcher.DEFAULT_PATH_SEPARATOR, TRANSCRIPTS_DIR)
    );

    private final List<SourceOfTruthFileSystemResolver> resolvers;

    public record UserLevelRoute(String prefix, String dir) {
    }

    public record PathFileData(String path, FileData fileData) {
        public String content() {
            return fileData.content();
        }

        public String encoding() {
            return fileData.encoding();
        }
    }

    public AbstractFilesystem getCloudFilesystem(OwnershipEnum ownership, BasicAgentExecutionMetadata execution){
        AbstractFilesystem filesystem;
        if (OwnershipEnum.ENTERPRISE.equals(ownership)) {
            filesystem = getEnterpriseDataDriFilesystem(execution);
        } else if (OwnershipEnum.USER.equals(ownership)) {
            filesystem = getUserDataDirFilesystem(execution);
        } else {
            throw new SystemException("不支持 [" + ownership + "] 的 skill 插件安装");
        }

        return filesystem;
    }

    public AbstractFilesystem getUserDataDirFilesystem(
            BasicAgentExecutionMetadata execution,
            String... relativeDir
    ) {
        String baseStore = segment(execution.getToken().getName());

        return getAbstractFilesystem(execution, baseStore, relativeDir);
    }

    public AbstractFilesystem getEnterpriseDataDriFilesystem(
            BasicAgentExecutionMetadata execution,
            String... relativeDir
    ) {
        SystemException.isTrue(!ResourceSourceEnum.CONSOLE_SOURCE_VALUE.equals(execution.getToken().getType()), "当前用户类型为 [" + execution.getToken().getType() + "]，不支持获取租户数据");
        String baseStore = PrincipalDetailsConstants.getTenantId(execution.getToken());

        return getAbstractFilesystem(execution, baseStore, relativeDir);
    }

    private AbstractFilesystem getAbstractFilesystem(
            BasicAgentExecutionMetadata execution,
            String baseStore,
            String... relativeDir
    ) {
        List<String> paths = new LinkedList<>();
        paths.add(baseStore);
        if (ArrayUtils.isNotEmpty(relativeDir)) {
            paths.addAll(List.of(relativeDir));
        }

        return getSourceOfTruthFileSystem(execution, String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, paths));
    }

    public String getCloudWorkspaceDir(
            AgentConversationEntity workspace
    ) {
        String baseStore;
        if (OwnershipEnum.USER.equals(workspace.getOwnership())) {
            baseStore = segment(workspace.getPrincipal());
        } else if (OwnershipEnum.ENTERPRISE.equals(workspace.getOwnership())) {
            baseStore = workspace.getTenantId();
        } else {
            throw new SystemException("不支持 [" + workspace.getOwnership() + "] 的获取工作空间目录操作");
        }
        return String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, baseStore, WORKSPACE_DIR, workspace.getId());
    }

    public AbstractFilesystem getWorkspaceDataFilesystem(
            AuditAuthenticationToken token,
            String deviceIdentified,
            AgentConversationEntity workspace,
            String dir
    ) {
        String defaultBackend = getCloudWorkspaceDir(workspace) + CastUtils.UNDERSCORE + RestResult.DEFAULT_DATA_NAME;

        BasicAgentExecutionMetadata execution = new BasicAgentExecutionMetadata();
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);
        execution.setChannel(workspace.toIdNameValueMetadata().getValue());

        String relativePath = String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, defaultBackend, Strings.CS.removeStart(dir, AntPathMatcher.DEFAULT_PATH_SEPARATOR));

        return getSourceOfTruthFileSystem(execution, relativePath);
    }

   /* @Deprecated
    public AbstractFilesystem getWorkspaceFilesystem(
            AuditAuthenticationToken token,
            String deviceIdentified,
            AgentConversationEntity workspace
    ) {
        Object roots = workspace.getMetadata()
                .get(AgentChannelResolver.WORKSPACE_ROOT_METADATA_KEY);
        List<String> paths = CastUtils.convertValue(
                roots,
                new TypeReference<>() {
                }
        );

        BasicAgentExecutionMetadata execution = new BasicAgentExecutionMetadata();
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);
        execution.setChannel(workspace.toIdNameValueMetadata().getValue());

        if (paths.size() == 1) {
            return getSourceOfTruthFileSystem(execution, paths.getFirst());
        } else {
            String defaultBackend = getWorkspaceDir(execution, workspace);

            Map<String, AbstractFilesystem> routes = new LinkedHashMap<>(paths.size());
            paths.stream()
                    .filter(s -> !Strings.CS.equals(s, defaultBackend))
                    .forEach(s -> routes.put(s, getSourceOfTruthFileSystem(execution, s)));

            return new CompositeFilesystem(
                    getSourceOfTruthFileSystem(execution, defaultBackend),
                    routes
            );
        }
    }*/

    public AbstractFilesystem getSourceOfTruthFileSystem(BasicAgentExecutionMetadata execution, String relativePath) {
        return resolvers.stream()
                .filter(s -> s.getChannel().equals(execution.getChannel()))
                .findFirst()
                .orElseThrow(() -> new SystemException("找不到类型为 [" + execution.getChannel()+ "] 的文件系统解析器"))
                .getSourceOfTruthFileSystem(execution, relativePath);
    }

    public static String segment(String value) {
        return value.replaceAll(PRINCIPAL_UNSAFE_PATTERN, CastUtils.UNDERSCORE);
    }

    public static String getStateSession(String sessionId) {
        return String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, STATE_DIR, segment(sessionId));
    }

    public static String getConversationFile(String conversationId) {
        return String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, CONVERSATIONS_DIR, conversationId + JSON_SUFFIX);
    }

    public static String getMessageFile(String messageId) {
        return String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, MESSAGES_DIR, messageId + JSON_SUFFIX);
    }

    public static String getMessageIndexFile(String conversationId) {
        return String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, INDEXES_DIR, conversationId + JSON_SUFFIX);
    }

    public static String getStateFile(
            String sessionId,
            String key
    ) {
        return String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, getStateSession(sessionId), key + JSON_SUFFIX);
    }


    public static String getDataFile(String dir) {
        return String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, dir, RestResult.DEFAULT_DATA_NAME + JSON_SUFFIX);
    }

    public static String getStateListFile(
            String sessionId,
            String key
    ) {
        return String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, getStateSession(sessionId), key + JSONL_SUFFIX);
    }

    public static String getStateListHashFile(
            String sessionId,
            String key
    ) {
        return String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, getStateSession(sessionId), key + HASH_SUFFIX);
    }

    public static void writeObject(AbstractFilesystem filesystem, String path, Object object) {
        String content = SystemException.convertSupplier(() -> CastUtils.getObjectMapper().writeValueAsString(object));
        if (StringUtils.isBlank(content)) {
            log.warn("{} 转换为 JSON 字符串为空", object);
        }
        writeText(filesystem, path, content);
    }

    public static void writeText(AbstractFilesystem filesystem, String path, String content) {
        RuntimeContext context = RuntimeContext.empty();
        if (filesystem.exists(context, path)) {
            deleteFile(filesystem, path);
        }
        WriteResult written = filesystem.write(context, path, content);
        if (!written.isSuccess()) {
            throw new SystemException("写入沙箱文件 [" + path + "] 失败: " + written.error());
        }
    }

    public static void deleteFile(AbstractFilesystem filesystem, String path) {
        WriteResult deleted = filesystem.delete(RuntimeContext.empty(), path);
        if (!deleted.isSuccess()) {
            throw new SystemException("删除沙箱文件 [" + path + "] 失败: " + deleted.error());
        }
    }

    public static String readText(AbstractFilesystem filesystem, String path) {
        ReadResult result = filesystem.read(RuntimeContext.empty(), path, 0, 0);
        if (!result.isSuccess() || result.fileData() == null || result.fileData().content() == null) {
            return null;
        }
        String content = result.fileData().content();
        if (content.isBlank() || content.startsWith(EMPTY_FILE)) {
            return StringUtils.EMPTY;
        }
        return content;
    }

    public static <T> T readObject(AbstractFilesystem filesystem, String path, Class<T> targetType) {
        String content = readText(filesystem, path);
        if (Objects.isNull(content)) {
            return null;
        }
        return SystemException.convertSupplier(() -> CastUtils.getObjectMapper().readValue(content, targetType));
    }

    public static <T> T readObject(AbstractFilesystem filesystem, String path, TypeReference<T> targetType) {
        String content = readText(filesystem, path);
        if (Objects.isNull(content)) {
            return null;
        }
        return SystemException.convertSupplier(() -> CastUtils.getObjectMapper().readValue(content, targetType));
    }

    public static List<String> listNames(AbstractFilesystem filesystem, String directory) {
        LsResult result = filesystem.ls(RuntimeContext.empty(), directory);
        if (!result.isSuccess() || result.entries() == null) {
            return List.of();
        }
        return result.entries().stream()
                .map(entry -> {
                    String path = entry.path().replace(IOUtils.DIR_SEPARATOR_WINDOWS, AntPathMatcher.DEFAULT_PATH_SEPARATOR.charAt(0));
                    if (path.endsWith(AntPathMatcher.DEFAULT_PATH_SEPARATOR)) {
                        path = path.substring(0, path.length() - 1);
                    }
                    int slash = path.lastIndexOf(IOUtils.DIR_SEPARATOR_UNIX);
                    return slash < 0 ? path : path.substring(slash + 1);
                })
                .filter(name -> !name.isEmpty())
                .toList();
    }
}
