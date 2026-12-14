package io.github.loncra.basic.service.ai.server.service.agent;

import io.github.loncra.basic.service.ai.api.domain.body.UserPluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.BasicPluginWorkspaceMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.WorkspacePluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallStatusEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginOrderEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.plugin.WorkspacePluginInstallEntity;
import io.github.loncra.basic.service.ai.server.resolver.PluginResolver;
import io.github.loncra.basic.service.ai.server.service.AiUserPluginInstallService;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.RestResult;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.metadata.IdNameValueMetadata;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class PluginInstallManager {

    public static final String WORKSPACE_PLUGIN_KEY = "plugin";

    private final AiUserPluginInstallService aiUserPluginInstallService;

    private final List<PluginResolver> pluginResolvers;

    public PluginResolver getPluginResolver(PluginTypeEnum targetType) {
        return pluginResolvers.stream()
                .filter(s -> s.getTargetType().equals(targetType))
                .findFirst()
                .orElseThrow(() -> new SystemException("找不到类型为 [" + targetType + "] 的插件解析器"));
    }

    public List<PluginInstallMetadata> findAiUserPluginInstalls(
            AuditAuthenticationToken token,
            PluginTypeEnum type
    ) {
        List<PluginInstallMetadata> pluginInstalls = new LinkedList<>(aiUserPluginInstallService.findByPrincipal(token, OwnershipEnum.USER, type));

        if (ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE.equals(token.getType())) {
            pluginInstalls.addAll(aiUserPluginInstallService.findByPrincipal(token, OwnershipEnum.ENTERPRISE, type));
        }

        return pluginInstalls;
    }

    public List<UserPluginInstallResponseBody> toResults(List<PluginInstallMetadata> pluginInstalls) {
        Map<String, PluginPackageMetadata> cache = new LinkedHashMap<>();
        List<UserPluginInstallResponseBody> result = new LinkedList<>();
        for (PluginInstallMetadata metadata : pluginInstalls) {
            int order = PluginOrderEnum.USER.getValue();
            if (metadata instanceof WorkspacePluginInstallEntity) {
                order = PluginOrderEnum.WORKSPACE.getValue();
            } else if (OwnershipEnum.ENTERPRISE.equals(metadata.getOwnership())) {
                order = PluginOrderEnum.ENTERPRISE.getValue();
            }

            PluginPackageMetadata packageMetadata = cache.get(metadata.getUniqueIdentification());
            if (Objects.isNull(packageMetadata)) {
                packageMetadata = getPluginResolver(metadata.getType()).getPluginPackage(metadata.getPackageId());
                cache.put(metadata.getUniqueIdentification(), packageMetadata);
            }

            UserPluginInstallResponseBody responseBody = new UserPluginInstallResponseBody();
            responseBody.setInstall(metadata);
            responseBody.setOrder(order);
            responseBody.setPluginPackage(packageMetadata);
            result.add(responseBody);
        }
        return result;
    }

    public UserPluginInstallResponseBody toResult(
            PluginInstallMetadata pluginInstallMetadata,
            int order
    ) {
        UserPluginInstallResponseBody result = new UserPluginInstallResponseBody();
        PluginPackageMetadata pluginPackage = getPluginResolver(pluginInstallMetadata.getType()).getPluginPackage(pluginInstallMetadata.getPackageId());
        result.setPluginPackage(CastUtils.of(pluginPackage, PluginPackageMetadata.class));
        result.setOrder(order);
        result.setInstall(pluginInstallMetadata);
        return result;
    }

    public List<UserPluginInstallMetadata> getWorkspacePluginInstall(
            AgentConversationEntity workspaceEntity
    ) {
        Object specificsObject = workspaceEntity.getMetadata().getOrDefault(WORKSPACE_PLUGIN_KEY, new LinkedList<>());
        List<Map<String, Object>> specifics = CastUtils.cast(specificsObject);
        return specifics.stream()
                .map(m -> CastUtils.convertValue(m, WorkspacePluginInstallMetadata.class))
                .collect(Collectors.toCollection(LinkedList::new));
    }

    public WorkspacePluginInstallEntity getWorkspacePluginInstall(
            AgentConversationEntity workspace,
            PluginTypeEnum type
    ) {
        List<UserPluginInstallMetadata> installs = getWorkspacePluginInstall(workspace);
        if (CollectionUtils.isEmpty(installs)) {
            return null;
        }
        if (Objects.nonNull(type)) {
            installs = installs.stream().filter(s -> type.equals(s.getType())).toList();
        }
        WorkspacePluginInstallEntity specifiedUserPluginInstall = null;
        for (UserPluginInstallMetadata install : installs) {
            if (Objects.isNull(specifiedUserPluginInstall)) {
                specifiedUserPluginInstall = CastUtils.of(
                        install,
                        WorkspacePluginInstallEntity.class,
                        RestResult.DEFAULT_METADATA_NAME
                );
            }
            IdNameValueMetadata<String, ExecutionChannelEnum> idNameValueMetadata = workspace.toIdNameValueMetadata();

            BasicPluginWorkspaceMetadata workspaceMetadata = new BasicPluginWorkspaceMetadata();
            workspaceMetadata.setId(idNameValueMetadata.getId());
            workspaceMetadata.setValue(idNameValueMetadata.getValue());
            workspaceMetadata.setEnabled(install.getEnabled());
            workspaceMetadata.setStatus(install.getStatus());
            workspaceMetadata.setMetadata(install.getMetadata());
            specifiedUserPluginInstall.getWorkspaces().add(workspaceMetadata);
        }

        return specifiedUserPluginInstall;
    }

    public void addWorkspacePluginInstall(
            AgentConversationEntity workspaceEntity,
            UserPluginInstallMetadata pluginMetadata
    ) {
        List<UserPluginInstallMetadata> current = getWorkspacePluginInstall(workspaceEntity);

        String id = UserPluginInstallMetadata.toUniqueIdentification(pluginMetadata);
        current.removeIf(s -> s.getType().equals(pluginMetadata.getType()) && UserPluginInstallMetadata.toUniqueIdentification(s).equals(id));

        current.add(pluginMetadata);
        workspaceEntity.getMetadata().put(PluginInstallManager.WORKSPACE_PLUGIN_KEY, current);
    }

    public boolean removeWorkspacePluginInstall(
            AgentConversationEntity workspaceEntity,
            PluginInstallMetadata entity
    ) {
        List<UserPluginInstallMetadata> exists = getWorkspacePluginInstall(workspaceEntity);
        String id = entity.getUniqueIdentification();
        boolean removed = exists.removeIf(m -> UserPluginInstallMetadata.toUniqueIdentification(m).equals(id));
        if (!removed) {
            return false;
        }
        workspaceEntity.getMetadata().put(PluginInstallManager.WORKSPACE_PLUGIN_KEY, exists);
        return true;
    }

    public List<UserPluginInstallResponseBody> groupByPackageId(List<UserPluginInstallResponseBody> results) {
        // 按 packageId 分组，同一插件只保留 order 最大的安装记录（工作空间 > 企业 > 用户）
        Map<Long, UserPluginInstallResponseBody> effective = new LinkedHashMap<>();
        for (UserPluginInstallResponseBody body : results) {
            if (Objects.isNull(body.getPluginPackage())) {
                continue;
            }
            Long packageId = body.getPluginPackage().getId();
            UserPluginInstallResponseBody current = effective.get(packageId);
            if (Objects.isNull(current) || body.getOrder() > current.getOrder()) {
                effective.put(packageId, body);
            }
        }

        return new LinkedList<>(effective.values());
    }

    public BasicPluginWorkspaceMetadata getAvailableBasicPluginWorkspaceMetadata(
            WorkspacePluginInstallEntity workspacePluginInstallEntity,
            AgentConversationEntity workspace
    ) {
        Optional<BasicPluginWorkspaceMetadata> optional = workspacePluginInstallEntity.getWorkspaces()
                .stream()
                .filter(s -> s.getId().equals(workspace.getId()))
                .findFirst();
        if (optional.isEmpty()) {
            return null;
        }
        BasicPluginWorkspaceMetadata workspaceMetadata = optional.get();
        if (!workspaceMetadata.getEnabled().toBoolean() || !PluginInstallStatusEnum.ACTIVATED.equals(workspaceMetadata.getStatus())) {
            return null;
        }

        return workspaceMetadata;
    }
}
