package io.github.loncra.basic.service.ai.server.resolver;

import com.fasterxml.jackson.core.type.TypeReference;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.api.domain.body.PluginInstallWorkspaceBody;
import io.github.loncra.basic.service.ai.api.domain.body.WorkspacePluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.WorkspacePluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PackageTypeEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallWorkspaceScopeEnum;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFileSystemFactory;
import io.github.loncra.basic.service.ai.server.service.agent.AgentManager;
import io.github.loncra.basic.service.commons.enumerate.DataStatusEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.ServiceException;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.metadata.IdNameValueMetadata;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.Setter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Setter(onMethod_ = {@Autowired})
public abstract class AbstractPluginResolver implements PluginResolver {

    public static final String SOURCE_KEY = "plugin";

    protected SourceOfTruthFileSystemFactory sourceOfTruthFileSystemFactory;

    protected AgentManager agentManager;

    @Override
    public PluginPackageMetadata getPluginPackage(Long packageId) {
        PluginPackageMetadata entity = Objects.requireNonNull(doGetPluginPackage(packageId), "找不到 ID 为 [" + packageId + "] 的 [" + getType() + "] 目录");
        assertHubReleased(entity, getType() + " 目录 [" + entity.getPackageKey() + "]");
        return entity;
    }

    protected abstract PluginPackageMetadata doGetPluginPackage(Long packageId);

    @Override
    public void removeFromCloud(
            PluginMetadata metadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        BasicAgentExecutionMetadata execution = new BasicAgentExecutionMetadata();
        execution.setDeviceIdentified(deviceIdentified);
        execution.setToken(token);
        execution.setChannel(ExecutionChannelEnum.CLOUD);

        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getCloudFilesystem(metadata.getOwnership(), execution);

        List<UserPluginInstallMetadata> current = readData(filesystem);
        boolean write = current.removeIf(s -> s.getPackageId().equals(metadata.getPackageId()) && s.getOwnership().equals(metadata.getOwnership()));
        if (write) {
            writeData(filesystem, current);
        }
    }

    public void removeFromWorkspace(
            PluginMetadata metadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        List<AgentConversationEntity> workspaces = agentManager.findWorkspaces(token, deviceIdentified);

        for (AgentConversationEntity workspace : workspaces) {
            BasicAgentExecutionMetadata execution = new BasicAgentExecutionMetadata();
            execution.setDeviceIdentified(deviceIdentified);
            execution.setToken(token);
            execution.setChannel(workspace.toIdNameValueMetadata().getValue());
            AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getWorkspaceDataFilesystem(token, deviceIdentified, workspace, StringUtils.EMPTY);
            List<UserPluginInstallMetadata> workspacePluginInstalls = readData(filesystem);
            boolean write = workspacePluginInstalls.removeIf(s -> s.getPackageId().equals(metadata.getPackageId()) && s.getOwnership().equals(metadata.getOwnership()));
            if (write) {
                writeData(filesystem, workspacePluginInstalls);
            }
        }
    }

    private void writeData(
            AbstractFilesystem filesystem,
            List<UserPluginInstallMetadata> current
    ) {
        String path = SourceOfTruthFileSystemFactory.getDataFile(getType().getValue());
        SourceOfTruthFileSystemFactory.writeObject(filesystem, path, current);
    }

    private List<UserPluginInstallMetadata> readData(AbstractFilesystem filesystem) {
        String path = SourceOfTruthFileSystemFactory.getDataFile(getType().getValue());
        List<UserPluginInstallMetadata> current = SourceOfTruthFileSystemFactory.readObject(
                filesystem,
                path,
                new TypeReference<>() {
                }
        );
        if (Objects.isNull(current)) {
            return new LinkedList<>();
        }

        return current.stream()
                .filter(s -> s.getType().equals(getType()))
                .collect(Collectors.toCollection(LinkedList::new));
    }

    protected void assertHubReleased(
            PluginPackageMetadata entity,
            String label
    ) {
        SystemException.isTrue(
                PackageTypeEnum.HUB.equals(entity.getType()),
                () -> new ServiceException(label + "不是广场插件，不能安装")
        );
        SystemException.isTrue(
                DataStatusEnum.RELEASE.equals(entity.getStatus()),
                () -> new ServiceException(label + "尚未发布，不能安装")
        );
    }

    private void rewriteData(AbstractFilesystem filesystem, UserPluginInstallMetadata userInstall) {
        List<UserPluginInstallMetadata> current = readData(filesystem);
        current.removeIf(s -> s.getPackageId().equals(userInstall.getPackageId()) && s.getType().equals(getType()));
        current.add(userInstall);
        writeData(filesystem, current);
    }

    @Override
    public List<PluginInstallMetadata> findByCloud(BasicAgentExecutionMetadata agentExecution) {
        AbstractFilesystem user = sourceOfTruthFileSystemFactory.getUserDataDirFilesystem(agentExecution);
        List<PluginInstallMetadata> result = new LinkedList<>(readData(user));

        if (ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE.equals(agentExecution.getToken().getType())) {
            AbstractFilesystem enterprise = sourceOfTruthFileSystemFactory.getEnterpriseDataDriFilesystem(agentExecution);
            result.addAll(readData(enterprise));
        }

        return result;
    }

    @Override
    public List<PluginInstallMetadata> findByWorkspace(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        List<WorkspacePluginInstallResponseBody> result = new LinkedList<>();
        List<AgentConversationEntity> workspaces = agentManager.findWorkspaces(token, deviceIdentified);

        for (AgentConversationEntity workspace : workspaces) {
            IdNameValueMetadata<String, ExecutionChannelEnum> idNameValueMetadata = workspace.toIdNameValueMetadata();

            BasicAgentExecutionMetadata execution = new BasicAgentExecutionMetadata();
            execution.setDeviceIdentified(deviceIdentified);
            execution.setToken(token);
            execution.setChannel(idNameValueMetadata.getValue());

            AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getWorkspaceDataFilesystem(
                    token,
                    deviceIdentified,
                    workspace,
                    StringUtils.EMPTY
            );

            List<UserPluginInstallMetadata> workspacePluginInstalls = readData(filesystem);
            for (UserPluginInstallMetadata workspacePluginInstall : workspacePluginInstalls) {
                Optional<PluginInstallMetadata> currentInstall = result.stream()
                        .filter(s -> PluginInstallWorkspaceScopeEnum.SPECIFIED.equals(s.getScope()))
                        .filter(s -> s.getOwnership().equals(workspacePluginInstall.getOwnership()))
                        .filter(s -> s.getPackageId().equals(workspacePluginInstall.getPackageId()))
                        .findFirst()
                        .map(s -> CastUtils.of(s, WorkspacePluginInstallResponseBody.class));

                WorkspacePluginInstallResponseBody entity;
                if (currentInstall.isEmpty()) {
                    entity = CastUtils.of(workspacePluginInstall, WorkspacePluginInstallResponseBody.class);
                    result.add(entity);
                } else {
                    entity = CastUtils.cast(currentInstall.get());
                }

                PluginInstallWorkspaceBody workspaceMetadata = CastUtils.of(workspacePluginInstall, PluginInstallWorkspaceBody.class);
                workspaceMetadata.setId(idNameValueMetadata.getId());
                workspaceMetadata.setValue(idNameValueMetadata.getValue());
                entity.getWorkspaces().add(workspaceMetadata);
            }

        }

        return new LinkedList<>(result);
    }


    @Override
    public void install(
            UserPluginInstallMetadata metadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        BasicAgentExecutionMetadata execution = new BasicAgentExecutionMetadata();
        execution.setDeviceIdentified(deviceIdentified);
        execution.setToken(token);

        AbstractFilesystem filesystem;
        if (metadata instanceof WorkspacePluginInstallMetadata workspaceInstall){
            execution.setChannel(workspaceInstall.getExecuteChannel());
            AgentConversationEntity workspaceEntity = agentManager.getChannelResolver(execution.getChannel())
                    .getAgentRecordStore()
                    .getConversation(execution, workspaceInstall.getWorkspaceId());
            filesystem = sourceOfTruthFileSystemFactory.getWorkspaceDataFilesystem(
                    token,
                    deviceIdentified,
                    workspaceEntity,
                    StringUtils.EMPTY
            );
        } else {
            execution.setChannel(ExecutionChannelEnum.CLOUD);
            filesystem = sourceOfTruthFileSystemFactory.getCloudFilesystem(metadata.getOwnership(), execution);
        }

        UserPluginInstallMetadata data = CastUtils.of(metadata, UserPluginInstallMetadata.class);

        doInstall(filesystem, data, execution);
        rewriteData(filesystem, data);
    }

    protected abstract void doInstall(
            AbstractFilesystem filesystem,
            UserPluginInstallMetadata pluginInstall,
            BasicAgentExecutionMetadata execution
    );
}
