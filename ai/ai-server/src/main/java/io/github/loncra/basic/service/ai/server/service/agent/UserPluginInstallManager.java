package io.github.loncra.basic.service.ai.server.service.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.api.domain.body.PluginInstallWorkspaceBody;
import io.github.loncra.basic.service.ai.api.domain.body.UserPluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.body.WorkspacePluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.WorkspacePluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.*;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.resolver.PluginInstallResolver;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFileSystemFactory;
import io.github.loncra.basic.service.commons.enumerate.DataStatusEnum;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.RestResult;
import io.github.loncra.framework.commons.enumerate.basic.YesOrNo;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class UserPluginInstallManager {

    private final SourceOfTruthFileSystemFactory sourceOfTruthFileSystemFactory;

    private final List<PluginInstallResolver> pluginInstallResolvers;

    public PluginInstallResolver getPluginResolver(PluginTypeEnum targetType) {
        return pluginInstallResolvers.stream()
                .filter(s -> s.getType().equals(targetType))
                .findFirst()
                .orElseThrow(() -> new SystemException("找不到类型为 [" + targetType + "] 的插件解析器"));
    }


    public List<PluginInstallMetadata> readDataFromCloud(
            AuditAuthenticationToken token,
            String deviceIdentified,
            PluginTypeEnum type
    ) {
        return readDataFromCloud(token, deviceIdentified, type, YesOrNo.No);
    }

    public List<PluginInstallMetadata> readDataFromCloud(
            AuditAuthenticationToken token,
            String deviceIdentified,
            PluginTypeEnum type,
            YesOrNo runtime
    ) {
        List<PluginTypeEnum> searchPlugin = List.of(PluginTypeEnum.values());
        if (Objects.nonNull(type)) {
            searchPlugin = searchPlugin.stream().filter(s -> s.equals(type)).toList();
        }
        BasicAgentExecutionMetadata execution = new BasicAgentExecutionMetadata();
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);
        execution.setChannel(ExecutionChannelEnum.CLOUD);

        List<PluginInstallMetadata> pluginInstalls = new LinkedList<>();

        searchPlugin.stream()
                .flatMap(s -> readData(OwnershipEnum.USER, execution, s, runtime).stream())
                .forEach(pluginInstalls::add);
        if (ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE.equals(execution.getToken().getType())){
            searchPlugin.stream()
                    .flatMap(s -> readData(OwnershipEnum.ENTERPRISE, execution, s, runtime).stream())
                    .forEach(pluginInstalls::add);
        }

        return pluginInstalls;
    }

    public List<WorkspacePluginInstallMetadata> readDataFromWorkspaces(
            AgentConversationEntity workspace,
            AuditAuthenticationToken token,
            String deviceIdentified,
            PluginTypeEnum type
    ) {
        return readDataFromWorkspaces(workspace, token, deviceIdentified, type, YesOrNo.No);
    }

    public List<WorkspacePluginInstallMetadata> readDataFromWorkspaces(
            AgentConversationEntity workspace,
            AuditAuthenticationToken token,
            String deviceIdentified,
            PluginTypeEnum type,
            YesOrNo runtime
    ) {
        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getWorkspaceDataFilesystem(
                token,
                deviceIdentified,
                workspace,
                type.getValue()
        );
        IdValueMetadata<String, ExecutionChannelEnum> idValueMetadata = workspace.toIdNameValueMetadata();
        Stream<WorkspacePluginInstallMetadata> stream = readData(filesystem).stream()
                .map(s -> CastUtils.of(s, WorkspacePluginInstallMetadata.class))
                .peek(s -> s.setWorkspaceId(idValueMetadata.getId()))
                .peek(s -> s.setExecuteChannel(idValueMetadata.getValue()));
        if (runtime.toBoolean()) {
            stream = stream.filter(s -> s.getEnabled().toBoolean())
                    .filter(s -> PluginInstallStatusEnum.ACTIVATED.equals(s.getStatus()));
        }
        return stream.toList();
    }

    public List<UserPluginInstallMetadata> readData(
            OwnershipEnum ownership,
            BasicAgentExecutionMetadata execution,
            PluginTypeEnum type
    ) {
        return readData(ownership, execution, type, YesOrNo.No);
    }

    public List<UserPluginInstallMetadata> readData(
            OwnershipEnum ownership,
            BasicAgentExecutionMetadata execution,
            PluginTypeEnum type,
            YesOrNo runtime
    ) {
        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getCloudFilesystem(ownership, execution, type.getValue());
        Stream<UserPluginInstallMetadata> stream = readData(filesystem).stream();

        if (runtime.toBoolean()) {
            stream = stream.filter(s -> s.getEnabled().toBoolean())
                    .filter(s -> PluginInstallStatusEnum.ACTIVATED.equals(s.getStatus()));
        }
        return stream.toList();
    }

    private List<UserPluginInstallMetadata> readData(
            AbstractFilesystem filesystem
    ) {
        List<UserPluginInstallMetadata> current = SourceOfTruthFileSystemFactory.readObject(
                filesystem,
                RestResult.DEFAULT_DATA_NAME + SourceOfTruthFileSystemFactory.JSON_SUFFIX,
                new TypeReference<>() {
                }
        );
        if (Objects.isNull(current)) {
            return new LinkedList<>();
        }

        return current;
    }

    public void writeData(
            OwnershipEnum ownership,
            BasicAgentExecutionMetadata execution,
            PluginTypeEnum type,
            List<UserPluginInstallMetadata> current
    ) {
        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getCloudFilesystem(ownership, execution, type.getValue());
        SourceOfTruthFileSystemFactory.writeObject(
                filesystem,
                RestResult.DEFAULT_DATA_NAME + SourceOfTruthFileSystemFactory.JSON_SUFFIX,
                current
        );
    }

    public void writeData(
            PluginTypeEnum type,
            AgentConversationEntity workspace,
            AuditAuthenticationToken token,
            String deviceIdentified,
            List<UserPluginInstallMetadata> current
    ) {
        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getWorkspaceDataFilesystem(
                token,
                deviceIdentified,
                workspace,
                type.getValue()
        );
        SourceOfTruthFileSystemFactory.writeObject(
                filesystem,
                RestResult.DEFAULT_DATA_NAME + SourceOfTruthFileSystemFactory.JSON_SUFFIX,
                current
        );
    }

    public void rewriteData(
            AuditAuthenticationToken token,
            String deviceIdentified,
            AgentConversationEntity workspace,
            UserPluginInstallMetadata data
    ) {
        List<UserPluginInstallMetadata> current = new LinkedList<>(readDataFromWorkspaces(workspace, token, deviceIdentified, data.getType()));
        current.removeIf(s -> s.toPluginKey().equals(data.toPluginKey()) && s.getOwnership().equals(data.getOwnership()));
        current.add(data);
        writeData(data.getType(), workspace, token, deviceIdentified, current);
    }

    public void rewriteData(
            BasicAgentExecutionMetadata execution,
            UserPluginInstallMetadata data
    ) {
        List<UserPluginInstallMetadata> current = readData(data.getOwnership(), execution, data.getType());
        current.removeIf(s -> s.toPluginKey().equals(data.toPluginKey()) && s.getOwnership().equals(data.getOwnership()));
        current.add(data);
        writeData(data.getOwnership(), execution, data.getType(), current);
    }

    public List<UserPluginInstallResponseBody> findRuntimeInstalls(
            AuditAuthenticationToken token,
            String deviceIdentified,
            PluginTypeEnum type,
            AgentConversationEntity workspace
    ) {
        List<PluginInstallMetadata> pluginInstalls = new LinkedList<>(readDataFromCloud(token, deviceIdentified, type, YesOrNo.Yes));
        pluginInstalls.addAll(readDataFromWorkspaces(workspace, token, deviceIdentified, type, YesOrNo.Yes));

        List<UserPluginInstallResponseBody> installs = toResults(pluginInstalls);

        Map<String, UserPluginInstallResponseBody> winners = new LinkedHashMap<>();
        installs.forEach(body -> winners.putIfAbsent(body.getInstall().toPluginKey(), body));
        return new LinkedList<>(winners.values());
    }

    public List<WorkspacePluginInstallResponseBody> convertWorkspacePluginInstallResponseBody(List<WorkspacePluginInstallMetadata> workspacePluginInstalls) {
        List<WorkspacePluginInstallResponseBody> result = new LinkedList<>();
        for (WorkspacePluginInstallMetadata workspacePluginInstall : workspacePluginInstalls) {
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
            workspaceMetadata.setId(workspacePluginInstall.getWorkspaceId());
            workspaceMetadata.setValue(workspacePluginInstall.getExecuteChannel());
            entity.getWorkspaces().add(workspaceMetadata);
        }
        return result;
    }

    public List<UserPluginInstallResponseBody> toResults(List<PluginInstallMetadata> pluginInstalls) {
        Map<String, PluginPackageMetadata> cache = new LinkedHashMap<>();
        List<UserPluginInstallResponseBody> result = new LinkedList<>();

        for (PluginInstallMetadata metadata : pluginInstalls) {
            int order = PluginOrderEnum.USER.getValue();
            if (metadata instanceof WorkspacePluginInstallResponseBody) {
                order = PluginOrderEnum.WORKSPACE.getValue();
            } else if (OwnershipEnum.ENTERPRISE.equals(metadata.getOwnership())) {
                order = PluginOrderEnum.ENTERPRISE.getValue();
            }

            PluginPackageMetadata packageMetadata = cache.get(metadata.getUniqueIdentification());
            if (Objects.isNull(packageMetadata)) {
                packageMetadata = getPluginResolver(metadata.getType()).getPluginPackage(metadata.getPackageId());
                cache.put(metadata.getUniqueIdentification(), packageMetadata);
            }

            if (PackageTypeEnum.HUB.equals(packageMetadata.getType()) && DataStatusEnum.RELEASE.equals(packageMetadata.getStatus())) {
                continue;
            }

            UserPluginInstallResponseBody responseBody = new UserPluginInstallResponseBody();
            responseBody.setInstall(metadata);
            responseBody.setOrder(order);
            responseBody.setPluginPackage(packageMetadata);
            result.add(responseBody);
        }

        return result.stream()
                .sorted(Comparator.comparingInt(UserPluginInstallResponseBody::getOrder).reversed())
                .toList();
    }

    public UserPluginInstallResponseBody toResult(
            PluginInstallMetadata pluginInstallMetadata,
            int order
    ) {
        UserPluginInstallResponseBody result = new UserPluginInstallResponseBody();
        PluginPackageMetadata pluginPackage = getPluginResolver(pluginInstallMetadata.getType()).getPluginPackage(pluginInstallMetadata.getPackageId());
        if (PackageTypeEnum.HUB.equals(pluginPackage.getType()) && DataStatusEnum.RELEASE.equals(pluginPackage.getStatus())) {
            return null;
        }
        result.setPluginPackage(CastUtils.of(pluginPackage, PluginPackageMetadata.class));
        result.setOrder(order);
        result.setInstall(pluginInstallMetadata);
        return result;
    }

    public void install(
            UserPluginInstallMetadata entity,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        BasicAgentExecutionMetadata execution = new BasicAgentExecutionMetadata();
        execution.setDeviceIdentified(deviceIdentified);
        execution.setToken(token);
        execution.setChannel(ExecutionChannelEnum.CLOUD);
        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getCloudFilesystem(entity.getOwnership(), execution, entity.getType().getValue());

        getPluginResolver(entity.getType()).install(entity, filesystem);

        rewriteData(execution, entity);
    }

    public void install(
            AgentConversationEntity workspace,
            UserPluginInstallMetadata entity,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getWorkspaceDataFilesystem(
                token,
                deviceIdentified,
                workspace,
                entity.getType().getValue()
        );

        getPluginResolver(entity.getType()).install(entity, filesystem);

        rewriteData(token, deviceIdentified, workspace, entity);
    }

    public void removeFromCloud(
            PluginMetadata metadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        BasicAgentExecutionMetadata execution = new BasicAgentExecutionMetadata();
        execution.setDeviceIdentified(deviceIdentified);
        execution.setToken(token);
        execution.setChannel(ExecutionChannelEnum.CLOUD);

        List<UserPluginInstallMetadata> current = readData(metadata.getOwnership(), execution, metadata.getType());
        boolean write = current.removeIf(s -> s.getPackageId().equals(metadata.getPackageId()) && s.getOwnership().equals(metadata.getOwnership()));
        if (write) {
            writeData(metadata.getOwnership(), execution, metadata.getType(), current);
        }
    }

    public void removeFromWorkspace(
            AgentConversationEntity workspace,
            PluginMetadata metadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        List<WorkspacePluginInstallMetadata> current = readDataFromWorkspaces(workspace, token, deviceIdentified, metadata.getType());
        boolean write = current.removeIf(s -> s.getPackageId().equals(metadata.getPackageId()) && s.getOwnership().equals(metadata.getOwnership()));
        if (write) {
            List<UserPluginInstallMetadata> data =  current.stream()
                    .map(s -> CastUtils.of(s, UserPluginInstallMetadata.class))
                    .toList();
            writeData(metadata.getType(), workspace, token, deviceIdentified, data);
        }
    }
}
