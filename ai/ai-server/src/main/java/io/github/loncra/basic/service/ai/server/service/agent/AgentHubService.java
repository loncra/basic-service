package io.github.loncra.basic.service.ai.server.service.agent;

import io.github.loncra.basic.service.ai.api.domain.body.PluginInstallWorkspaceBody;
import io.github.loncra.basic.service.ai.api.domain.body.UserPluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.body.WorkspacePluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.WorkspacePluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallStatusEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallWorkspaceScopeEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginOrderEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.domain.body.UserPluginRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.resolver.PluginResolver;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.basic.service.commons.service.SnowflakeIdGenerateService;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.ServiceException;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.idempotent.annotation.Concurrent;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 插件广场：安装、卸载、启用/禁用与生效仲裁。
 *
 * <p>生效判定 = 安装记录 × 工作空间归属：企业行（tenant 级）只对企业归属空间生效，
 * 个人行（principal 级）对个人空间与客户端空间生效，并在企业空间作为叠加层。
 * 指定工作空间安装只写 {@code metadata["plugin"]}，不落 tb_ai_user_plugin_install 行。
 * 广场列表返回全部安装；运行时按当前工作空间过滤后再仲裁：
 * 个人空间为 工作空间 &gt; 个人云端，企业空间为 工作空间 &gt; 企业云端 &gt; 个人云端。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentHubService {

    public final static String CONCURRENT_PREFIX = "loncra:basic-service:ai:app:agent:hub:concurrent:";

    private final SnowflakeIdGenerateService snowflakeIdGenerateService;

    private final List<PluginResolver> pluginResolvers;

    public PluginResolver getPluginResolver(PluginTypeEnum targetType) {
        return pluginResolvers.stream()
                .filter(s -> s.getType().equals(targetType))
                .findFirst()
                .orElseThrow(() -> new SystemException("找不到类型为 [" + targetType + "] 的插件解析器"));
    }

    @Transactional(rollbackFor = Exception.class)
    @Concurrent(value = CONCURRENT_PREFIX + "plugin:[#token.name]")
    public List<UserPluginInstallResponseBody> install(
            List<UserPluginRequestBody> bodies,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        return bodies.stream()
                .map(s -> saveUserPluginInstall(token, deviceIdentified, s))
                .toList();
    }

    private UserPluginInstallResponseBody saveUserPluginInstall(
            AuditAuthenticationToken token,
            String deviceIdentified,
            UserPluginRequestBody body
    ) {
        OwnershipEnum scope = Objects.requireNonNullElse(body.getOwnership(), OwnershipEnum.USER);
        if (ResourceSourceEnum.CONSOLE_SOURCE_VALUE.equals(token.getType())) {
            SystemException.isTrue(OwnershipEnum.USER.equals(scope), "控制台用户不能安装企业插件");
        }
        if (OwnershipEnum.ENTERPRISE.equals(scope)) {
            SystemException.isTrue(PrincipalDetailsConstants.isEnterpriseOwner(token), "仅企业管理员可以安装企业插件");
        }

        PluginResolver pluginResolver = getPluginResolver(body.getType());
        UserPluginInstallMetadata entity = CastUtils.of(body, UserPluginInstallMetadata.class);
        entity.setId(snowflakeIdGenerateService.generateSnowflakeId());

        pluginResolver.removeFromWorkspace(entity, token, deviceIdentified);
        pluginResolver.removeFromCloud(entity, token, deviceIdentified);

        if (PluginInstallWorkspaceScopeEnum.ALL.equals(body.getScope())) {
            pluginResolver.install(entity, token, deviceIdentified);
            return toResult(entity, OwnershipEnum.ENTERPRISE.equals(scope) ? PluginOrderEnum.ENTERPRISE.getValue() : PluginOrderEnum.USER.getValue());
        } else {
            SystemException.isTrue(CollectionUtils.isNotEmpty(body.getWorkspaces()), () -> new ServiceException("指定工作空间数据不能为空"));
            for (PluginInstallWorkspaceBody workspace : body.getWorkspaces()) {
                WorkspacePluginInstallMetadata userInstall = CastUtils.of(entity, WorkspacePluginInstallMetadata.class);
                userInstall.setMetadata(workspace.getMetadata());
                userInstall.setId(snowflakeIdGenerateService.generateSnowflakeId());
                userInstall.setEnabled(workspace.getEnabled());
                userInstall.setWorkspaceId(workspace.getId());
                userInstall.setExecuteChannel(workspace.getValue());

                pluginResolver.install(userInstall, token, deviceIdentified);
            }
            PluginInstallMetadata result = pluginResolver.findByWorkspace(token, deviceIdentified).stream()
                    .filter(s -> s.getType().equals(entity.getType()))
                    .filter(s -> s.getPackageId().equals(entity.getPackageId()))
                    .findFirst()
                    .orElseThrow(() -> new SystemException("找不到 ID 为 [" + entity.getId() + "] 的 [" + entity.getType() + "] 插件安装响应"));
            return toResult(result, PluginOrderEnum.WORKSPACE.getValue());
        }
    }

    /**
     * 卸载广场插件。全部范围删安装行（企业行任意 owner 可卸，个人行仅本人）；
     * 指定范围移除所选工作空间 metadata 中的安装项。
     */
    @Transactional(rollbackFor = Exception.class)
    @Concurrent(value = CONCURRENT_PREFIX + "plugin:[#token.name]")
    public void uninstall(
            PluginMetadata body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        PluginResolver pluginResolver = getPluginResolver(body.getType());
        if (PluginInstallWorkspaceScopeEnum.ALL.equals(body.getScope())) {
            pluginResolver.removeFromCloud(body, token, deviceIdentified);
        } else if (PluginInstallWorkspaceScopeEnum.SPECIFIED.equals(body.getScope())) {
            pluginResolver.removeFromWorkspace(body, token, deviceIdentified);
        } else {
            throw new SystemException("暂不支持 [" + body.getScope() + "] 的工作空间范围卸载插件");
        }

    }

    public List<UserPluginInstallResponseBody> findInstalls(
            AuditAuthenticationToken token,
            String deviceIdentified,
            PluginTypeEnum type
    ) {
        List<PluginResolver> search = pluginResolvers;
        if (Objects.nonNull(type)) {
            search = search.stream().filter(s -> s.getType().equals(type)).toList();
        }

        List<PluginInstallMetadata> pluginInstalls = new LinkedList<>();

        BasicAgentExecutionMetadata execution = new BasicAgentExecutionMetadata();
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);
        execution.setChannel(ExecutionChannelEnum.CLOUD);
        search.stream()
                .flatMap(s -> s.findByCloud(execution).stream())
                .forEach(pluginInstalls::add);

        search.stream()
                .flatMap(s -> s.findByWorkspace(token, deviceIdentified).stream())
                .forEach(pluginInstalls::add);

        return toResults(pluginInstalls);
    }

    public List<UserPluginInstallResponseBody> findInstalls(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        return findInstalls(token, deviceIdentified, null);
    }

    /**
     * 运行时安装：先按当前工作空间过滤，再按工作空间归属仲裁。
     * 个人空间：工作空间 &gt; 个人云端；企业空间：工作空间 &gt; 企业云端 &gt; 个人云端。
     */
    public List<UserPluginInstallResponseBody> findRuntimeInstalls(
            AuditAuthenticationToken token,
            String deviceIdentified,
            PluginTypeEnum type,
            AgentConversationEntity workspace
    ) {
        List<UserPluginInstallResponseBody> installs = findInstalls(token, deviceIdentified, type);
        if (CollectionUtils.isEmpty(installs) || Objects.isNull(workspace)) {
            return List.of();
        }
        Map<String, UserPluginInstallResponseBody> winners = new LinkedHashMap<>();
        installs.stream()
                .filter(body -> appliesToWorkspace(body, workspace))
                .sorted(Comparator.comparingInt(UserPluginInstallResponseBody::getOrder).reversed())
                .forEach(body -> winners.putIfAbsent(body.getInstall().toPluginKey(), body));
        return new LinkedList<>(winners.values());
    }

    private boolean appliesToWorkspace(
            UserPluginInstallResponseBody body,
            AgentConversationEntity workspace
    ) {
        PluginInstallMetadata install = body.getInstall();
        if (install instanceof WorkspacePluginInstallResponseBody workspaceInstall) {
            return workspaceInstall.getWorkspaces()
                    .stream()
                    .filter(s -> s.getEnabled().toBoolean())
                    .filter(s -> PluginInstallStatusEnum.ACTIVATED.equals(s.getStatus()))
                    .anyMatch(item -> workspace.getId().equals(item.getId()));
        }
        if (install instanceof UserPluginInstallMetadata userInstall) {
            if (Objects.isNull(userInstall.getEnabled())
                    || !userInstall.getEnabled().toBoolean()
                    || !PluginInstallStatusEnum.ACTIVATED.equals(userInstall.getStatus())) {
                return false;
            }
            return !(OwnershipEnum.USER.equals(workspace.getOwnership()) && OwnershipEnum.ENTERPRISE.equals(install.getOwnership()));
        }
        return false;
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
}
