package io.github.loncra.basic.service.ai.server.service.agent;

import io.github.loncra.basic.service.ai.api.domain.body.UserPluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.BasicPluginWorkspaceMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.WorkspacePluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallWorkspaceScopeEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginOrderEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.domain.body.UserPluginRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.plugin.AiUserPluginInstallEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.plugin.WorkspacePluginInstallEntity;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentRecordStore;
import io.github.loncra.basic.service.ai.server.resolver.PluginResolver;
import io.github.loncra.basic.service.ai.server.resolver.channel.AbstractAgentChannelResolver;
import io.github.loncra.basic.service.ai.server.service.AiUserPluginInstallService;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.basic.service.commons.service.SnowflakeIdGenerateService;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.enumerate.ValueEnum;
import io.github.loncra.framework.commons.exception.ServiceException;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import io.github.loncra.framework.commons.tenant.holder.TenantContextHolder;
import io.github.loncra.framework.idempotent.annotation.Concurrent;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * 插件广场：安装、卸载、启用/禁用与生效仲裁。
 *
 * <p>生效判定 = 安装记录 × 工作空间归属：企业行（tenant 级）只对企业归属空间生效，
 * 个人行（principal 级）对个人空间与客户端空间生效，并在企业空间作为叠加层；
 * 同一 (targetType, packageId) 冲突时按 企业行 &gt; 工作空间级 metadata &gt; 个人行 仲裁，
 * 指定工作空间安装只写 {@code metadata["plugin"]}，不落 tb_ai_user_plugin_install 行。
 * 运行时（Skill/MCP Toolkit）接入不在当前范围
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentHubService {

    private final AgentManager agentManager;

    private final AiUserPluginInstallService aiUserPluginInstallService;

    private final PluginInstallManager pluginInstallManager;

    private final SnowflakeIdGenerateService snowflakeIdGenerateService;

    @Transactional(rollbackFor = Exception.class)
    @Concurrent(value = "installPlugin:[#token.name]")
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

        PluginResolver pluginResolver = pluginInstallManager.getPluginResolver(body.getType());
        UserPluginInstallMetadata entity = CastUtils.of(body, UserPluginInstallMetadata.class);
        entity.setId(snowflakeIdGenerateService.generateSnowflakeId());

        cleanWorkspaceStaleInstalls(token, body, deviceIdentified);
        AiUserPluginInstallEntity orm = aiUserPluginInstallService.getByPrincipal(token, body);
        if (Objects.nonNull(orm)) {
            assertOwner(orm, token);
            aiUserPluginInstallService.deleteByEntity(orm);
        }

        if (PluginInstallWorkspaceScopeEnum.ALL.equals(body.getScope())) {
            AiUserPluginInstallEntity userPluginInstallEntity = CastUtils.of(entity, AiUserPluginInstallEntity.class);
            userPluginInstallEntity.setPrincipal(token.getName());
            userPluginInstallEntity.setTenantId(currentTenantId(token));

            pluginResolver.applyAgentHubInstall(userPluginInstallEntity);
            aiUserPluginInstallService.insert(userPluginInstallEntity);

            return pluginInstallManager.toResult(userPluginInstallEntity, OwnershipEnum.ENTERPRISE.equals(scope) ? PluginOrderEnum.ENTERPRISE.getValue() : PluginOrderEnum.USER.getValue());
        } else {
            SystemException.isTrue(CollectionUtils.isNotEmpty(body.getWorkspaces()), () -> new ServiceException("指定工作空间数据不能为空"));
            if (StringUtils.isNotEmpty(body.getId())) {
                aiUserPluginInstallService.deleteById(body.getId());
            }
            for (BasicPluginWorkspaceMetadata workspace : body.getWorkspaces()) {
                AgentConversationEntity workspaceEntity = loadWorkspace(workspace, token, deviceIdentified);
                WorkspacePluginInstallMetadata userInstall = CastUtils.of(entity, WorkspacePluginInstallMetadata.class);
                userInstall.setMetadata(workspace.getMetadata());
                pluginResolver.applyAgentHubInstall(userInstall);
                userInstall.setId(snowflakeIdGenerateService.generateSnowflakeId());
                userInstall.setEnabled(workspace.getEnabled());

                pluginInstallManager.addWorkspacePluginInstall(workspaceEntity, userInstall);
                agentManager.getChannelResolver(workspace.getValue())
                        .getAgentRecordStore()
                        .updateConversation(workspaceEntity, deviceIdentified);
            }
            WorkspacePluginInstallEntity specifiedUserPluginInstall = CastUtils.of(entity, WorkspacePluginInstallEntity.class);
            specifiedUserPluginInstall.setWorkspaces(body.getWorkspaces());
            return pluginInstallManager.toResult(specifiedUserPluginInstall, PluginOrderEnum.WORKSPACE.getValue());
        }
    }

    private void cleanWorkspaceStaleInstalls(
            AuditAuthenticationToken token,
            PluginInstallMetadata entity,
            String deviceIdentified
    ) {
        List<AgentConversationEntity> workspaces = agentManager.findWorkspaces(token, deviceIdentified);
        workspaces.forEach(s -> removeWorkspacePluginInstall(entity, s, deviceIdentified));
    }

    /**
     * 卸载广场插件。全部范围删安装行（企业行任意 owner 可卸，个人行仅本人）；
     * 指定范围移除所选工作空间 metadata 中的安装项。
     */
    @Transactional(rollbackFor = Exception.class)
    @Concurrent(value = "installPlugin:[#token.name]")
    public void uninstall(
            UserPluginRequestBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        OwnershipEnum scope = Objects.requireNonNullElse(body.getOwnership(), OwnershipEnum.USER);

        if (PluginInstallWorkspaceScopeEnum.ALL.equals(body.getScope())) {
            AiUserPluginInstallEntity entity = aiUserPluginInstallService.getByPrincipal(token, body);
            SystemException.isTrue(Objects.nonNull(entity), () -> new ServiceException("找不到 ID 为 [" + body.getPackageId() + "] 的 [" + body.getType().getName() + "] 插件安装"));
            assertOwner(entity, token);
            aiUserPluginInstallService.deleteByEntity(entity);
        } else if (PluginInstallWorkspaceScopeEnum.SPECIFIED.equals(body.getScope())) {
            if (OwnershipEnum.ENTERPRISE.equals(scope)) {
                SystemException.isTrue(PrincipalDetailsConstants.isEnterpriseOwner(token), "仅企业管理员可以卸载企业插件");
            }
            for (IdValueMetadata<String, ExecutionChannelEnum> workspace : body.getWorkspaces()) {
                AgentConversationEntity workspaceEntity = loadWorkspace(workspace, token, deviceIdentified);
                AgentRecordStore agentRecordStore = agentManager.getChannelResolver(workspace.getValue())
                        .getAgentRecordStore();
                if (!pluginInstallManager.removeWorkspacePluginInstall(workspaceEntity, body)) {
                    continue;
                }
                agentRecordStore.updateConversation(workspaceEntity, deviceIdentified);
            }
        } else {
            throw new SystemException("暂不支持 [" + body.getScope() + "] 的工作空间范围卸载插件");
        }

    }

    public List<UserPluginInstallResponseBody> findInstalls(
            AuditAuthenticationToken token,
            String deviceIdentified,
            PluginTypeEnum type
    ) {
        List<PluginInstallMetadata> pluginInstalls = pluginInstallManager.findAiUserPluginInstalls(token, type);

        List<AgentConversationEntity> workspaces = agentManager.findWorkspaces(token, deviceIdentified);
        for (AgentConversationEntity workspace : workspaces) {
            WorkspacePluginInstallEntity workspacePluginInstall = pluginInstallManager.getWorkspacePluginInstall(workspace, type);
            if (Objects.isNull(workspacePluginInstall)) {
                continue;
            }
            pluginInstalls.add(workspacePluginInstall);
        }

        return pluginInstallManager.toResults(pluginInstalls);
    }

    public List<UserPluginInstallResponseBody> findInstalls(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        return findInstalls(token, deviceIdentified, null);
    }

    private String currentTenantId(AuditAuthenticationToken token) {
        return ResourceSourceEnum.CONSOLE_SOURCE_VALUE.equals(token.getType())
                ? token.getName()
                : TenantContextHolder.get().getId().toString();
    }

    private AgentConversationEntity loadWorkspace(
            IdValueMetadata<String, ExecutionChannelEnum> workspace,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        AgentConversationEntity workspaceEntity = agentManager.getChannelResolver(workspace.getValue())
                .getAgentRecordStore()
                .getConversation(token.getName(), workspace.getId(), deviceIdentified);
        SystemException.isTrue(
                AgentConversationTypeEnum.WORKSPACE_TYPES.contains(workspaceEntity.getType()),
                "该工作空间的类型为会话类型，无法安装插件"
        );
        return workspaceEntity;
    }

    public void removeWorkspacePluginInstall(
            PluginInstallMetadata entity,
            AgentConversationEntity workspace,
            String deviceIdentified
    ) {
        boolean flag = pluginInstallManager.removeWorkspacePluginInstall(
                workspace,
                entity
        );
        if (!flag) {
            return;
        }
        String kind = workspace.getMetadata()
                .getOrDefault(AbstractAgentChannelResolver.WORKSPACE_KIND_METADATA_KEY, StringUtils.EMPTY)
                .toString();
        ExecutionChannelEnum executionChannelEnum = ValueEnum.ofEnum(ExecutionChannelEnum.class, kind);
        agentManager.getChannelResolver(executionChannelEnum)
                .getAgentRecordStore()
                .updateConversation(workspace, deviceIdentified);
    }

    private void assertOwner(AiUserPluginInstallEntity entity, AuditAuthenticationToken token) {
        if (OwnershipEnum.USER.equals(entity.getOwnership())) {
            PrincipalDetailsConstants.equals(entity, token);
        } else {
            SystemException.isTrue(PrincipalDetailsConstants.isEnterpriseOwner(token), "仅企业管理员可以操作企业插件");
        }
    }
}
