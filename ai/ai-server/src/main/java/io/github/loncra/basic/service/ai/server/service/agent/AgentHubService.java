package io.github.loncra.basic.service.ai.server.service.agent;

import io.github.loncra.basic.service.ai.api.domain.body.PluginInstallWorkspaceBody;
import io.github.loncra.basic.service.ai.api.domain.body.UserPluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.body.WorkspacePluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.WorkspacePluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallWorkspaceScopeEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginOrderEnum;
import io.github.loncra.basic.service.ai.server.domain.body.UserPluginRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.basic.service.commons.service.SnowflakeIdGenerateService;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.ServiceException;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import io.github.loncra.framework.idempotent.annotation.Concurrent;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.LinkedList;
import java.util.List;
import java.util.Objects;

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

    private final UserPluginInstallManager userPluginInstallManager;

    //private final AgentRuntimeService agentRuntimeService;

    private final AgentConversationService agentConversationService;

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

        UserPluginInstallMetadata entity = CastUtils.of(body, UserPluginInstallMetadata.class);
        entity.setId(snowflakeIdGenerateService.generateSnowflakeId());

        uninstallAll(token, deviceIdentified, body);

        if (PluginInstallWorkspaceScopeEnum.ALL.equals(body.getScope())) {
            userPluginInstallManager.install(entity, token, deviceIdentified);
            return userPluginInstallManager.toResult(entity, OwnershipEnum.ENTERPRISE.equals(scope) ? PluginOrderEnum.ENTERPRISE.getValue() : PluginOrderEnum.USER.getValue());
        } else {
            SystemException.isTrue(CollectionUtils.isNotEmpty(body.getWorkspaces()), () -> new ServiceException("指定工作空间数据不能为空"));
            for (PluginInstallWorkspaceBody b : body.getWorkspaces()) {
                SourceOfTruthMetadata execution = new SourceOfTruthMetadata();
                execution.setDeviceIdentified(deviceIdentified);
                execution.setToken(token);
                execution.setChannel(b.getValue());
                execution.setOwnership(body.getOwnership());

                AgentConversationEntity workspace = agentConversationService.get(
                        IdValueMetadata.of(b.getId(), execution),
                        execution.getToken(),
                        execution.getDeviceIdentified()
                );

                userPluginInstallManager.install(workspace, entity, token, deviceIdentified);
            }

            List<WorkspacePluginInstallMetadata> workspacePluginInstalls = agentConversationService.findWorkspaces(token, deviceIdentified).stream()
                    .filter(s -> s.getOwnership().equals(entity.getOwnership()))
                    .flatMap(s -> userPluginInstallManager.readDataFromWorkspaces(s, token, deviceIdentified, entity.getType()).stream())
                    .filter(s -> s.getPackageId().equals(entity.getPackageId()))
                    .toList();

            List<WorkspacePluginInstallResponseBody> result = userPluginInstallManager.convertWorkspacePluginInstallResponseBody(workspacePluginInstalls);

            return userPluginInstallManager.toResult(result.getFirst(), PluginOrderEnum.WORKSPACE.getValue());
        }
    }

    private void uninstallAll(
            AuditAuthenticationToken token,
            String deviceIdentified,
            UserPluginRequestBody body
    ) {
        PluginMetadata cloudMetadata = CastUtils.of(body, PluginMetadata.class);
        cloudMetadata.setScope(PluginInstallWorkspaceScopeEnum.ALL);
        uninstall(cloudMetadata, token, deviceIdentified);

        PluginMetadata workspaceMetadata = CastUtils.of(body, PluginMetadata.class);
        workspaceMetadata.setScope(PluginInstallWorkspaceScopeEnum.SPECIFIED);
        uninstall(workspaceMetadata, token, deviceIdentified);
    }

    /**
     * 卸载广场插件。全部范围删安装行（企业行任意 owner 可卸，个人行仅本人）；
     * 指定范围移除所选工作空间 metadata 中的安装项。
     */
    @Concurrent(value = CONCURRENT_PREFIX + "plugin:[#token.name]")
    public void uninstall(
            PluginMetadata body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        if (PluginInstallWorkspaceScopeEnum.ALL.equals(body.getScope())) {
            userPluginInstallManager.removeFromCloud(body, token, deviceIdentified);
        } else if (PluginInstallWorkspaceScopeEnum.SPECIFIED.equals(body.getScope())) {

            List<AgentConversationEntity> workspaces = agentConversationService.findWorkspaces(token, deviceIdentified);

            for (AgentConversationEntity workspace : workspaces) {
                userPluginInstallManager.removeFromWorkspace(workspace, body, token, deviceIdentified);
            }
        } else {
            throw new SystemException("暂不支持 [" + body.getScope() + "] 的工作空间范围卸载插件");
        }

    }

    public List<UserPluginInstallResponseBody> findInstalls(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        List<PluginInstallMetadata> pluginInstalls = new LinkedList<>(userPluginInstallManager.readDataFromCloud(token, deviceIdentified, null));

        List<WorkspacePluginInstallMetadata> workspacePluginInstalls = new LinkedList<>();
        List<AgentConversationEntity> workspaces = agentConversationService.findWorkspaces(token, deviceIdentified);
        for (AgentConversationEntity workspace : workspaces) {
            workspacePluginInstalls.addAll(userPluginInstallManager.readDataFromWorkspaces(workspace, token, deviceIdentified, null));
        }

        pluginInstalls.addAll(userPluginInstallManager.convertWorkspacePluginInstallResponseBody(workspacePluginInstalls));

        return userPluginInstallManager.toResults(pluginInstalls);
    }

}
