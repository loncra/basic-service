package io.github.loncra.basic.service.ai.server.service.agent;

import io.agentscope.core.tool.Toolkit;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import io.github.loncra.basic.service.ai.api.domain.body.UserPluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.type.McpUserPluginInstallSource;
import io.github.loncra.basic.service.ai.api.domain.metadata.mcp.AbstractMcpClientTransportMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.BasicPluginWorkspaceMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallStatusEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.hub.AiMcpPackageEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.plugin.AiUserPluginInstallEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.plugin.WorkspacePluginInstallEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.resolver.AgentChannelResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentToolkitContributor;
import io.github.loncra.basic.service.ai.server.service.hub.AiMcpPackageService;
import io.github.loncra.basic.service.commons.enumerate.ApiKeyModeEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.SystemException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.util.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class UserPluginRuntimeContextMcpToolkitContributor implements AgentToolkitContributor {

    private final PluginInstallManager pluginInstallManager;

    private final AiMcpPackageService aiMcpPackageService;

    @Override
    public void contribute(
            Toolkit toolkit,
            AgentExecutionMetadata execution,
            AgentChannelResolver agentChannelResolver
    ) {

        List<PluginInstallMetadata> pluginInstalls = pluginInstallManager.findAiUserPluginInstalls(execution.getToken(), PluginTypeEnum.MCP);
        if (CollectionUtils.isNotEmpty(pluginInstalls)) {
            registerUserInstall(toolkit, execution, agentChannelResolver, pluginInstalls);
        }

        List<AiMcpPackageEntity> packages = aiMcpPackageService.findSystemMcpPackage();
        for (AiMcpPackageEntity p : packages) {
            if (Objects.nonNull(toolkit.getToolGroup(p.getPackageKey()))) {
                continue;
            }
            Optional<McpClientWrapper> optional = aiMcpPackageService.convertMcpClientWrapper(p);
            if (optional.isEmpty()) {
                continue;
            }
            McpClientWrapper mcpClientWrapper = optional.get();
            toolkit.createToolGroup(
                    p.getPackageKey(),
                    p.getName(),
                    false
            );

            toolkit.registration()
                    .mcpClient(mcpClientWrapper)
                    .group(p.getPackageKey())
                    .apply();
        }
    }

    private void registerUserInstall(
            Toolkit toolkit,
            AgentExecutionMetadata execution,
            AgentChannelResolver agentChannelResolver,
            List<PluginInstallMetadata> pluginInstalls
    ) {
        AgentConversationEntity workspace = agentChannelResolver.getAgentRecordStore().getConversation(
                execution.getToken().getName(),
                execution.getConversation().getParentId(),
                execution.getDeviceIdentified()
        );

        List<UserPluginInstallResponseBody> results = pluginInstallManager.toResults(pluginInstalls);
        List<UserPluginInstallResponseBody> grouping = pluginInstallManager.groupByPackageId(results);

        for (UserPluginInstallResponseBody body : grouping) {
            AiMcpPackageEntity mcpPackage = CastUtils.cast(body.getPluginPackage());
            if (Objects.nonNull(toolkit.getToolGroup(mcpPackage.getPackageKey()))) {
                continue;
            }

            McpClientWrapper mcpClientWrapper;
            if (body.getInstall() instanceof WorkspacePluginInstallEntity workspacePluginInstallEntity && Objects.nonNull(workspace)) {
                BasicPluginWorkspaceMetadata workspaceMetadata = pluginInstallManager.getAvailableBasicPluginWorkspaceMetadata(workspacePluginInstallEntity, workspace);
                if (Objects.isNull(workspaceMetadata)) {
                    continue;
                }
                mcpClientWrapper = getMcpClientWrapper(mcpPackage, workspaceMetadata.getMetadata());
                if (Objects.isNull(mcpClientWrapper)) {
                    continue;
                }
                if (log.isDebugEnabled()) {
                    log.debug("加载工作空间 {} ID 为 {} 的 mcp {} 内容", body.getInstall().getScope().getName(), mcpPackage.getId(), mcpPackage.getPackageKey());
                }
            } else if (body.getInstall() instanceof AiUserPluginInstallEntity install) {
                if (!install.getEnabled().toBoolean() || !PluginInstallStatusEnum.ACTIVATED.equals(install.getStatus())) {
                    continue;
                }

                mcpClientWrapper = getMcpClientWrapper(mcpPackage, install.getMetadata());
                if (Objects.isNull(mcpClientWrapper)) {
                    continue;
                }
                if (log.isDebugEnabled()) {
                    log.debug("加载 {} ID 为 {} 的 mcp {} 内容", body.getInstall().getScope().getName(), mcpPackage.getId(), mcpPackage.getPackageKey());
                }
            } else {
                continue;
            }

            toolkit.createToolGroup(
                    mcpPackage.getPackageKey(),
                    mcpPackage.getName(),
                    false
            );

            toolkit.registration()
                    .mcpClient(mcpClientWrapper)
                    .group(mcpPackage.getPackageKey())
                    .apply();
        }
    }

    private @Nullable McpClientWrapper getMcpClientWrapper(
            AiMcpPackageEntity mcpPackage,
            Map<String, Object> sourceMap
    ) {
        McpUserPluginInstallSource source = CastUtils.convertValue(sourceMap, McpUserPluginInstallSource.class);
        Map<String, Object> config = new LinkedHashMap<>();

        if (!ApiKeyModeEnum.NONE.equals(mcpPackage.getAuthMode())) {
            Map<String, Object> autConfig = CastUtils.convertValue(mcpPackage.getMetadata().get(AiMcpPackageEntity.AUTH_CONFIG_KEY), CastUtils.MAP_TYPE_REFERENCE);
            String position = autConfig.getOrDefault(AiMcpPackageEntity.POSITION_KEY, StringUtils.EMPTY).toString();
            SystemException.isTrue(StringUtils.isNotEmpty(position), "mcp认证配置中 position 不能为空");
            config.put(position, source.getConfig());
        }
        AbstractMcpClientTransportMetadata metadata = mcpPackage.obtainMetadata().obtainClientTransport(config);
        Optional<McpClientWrapper> mcpClientOptional = aiMcpPackageService.createMcpClientWrapper(mcpPackage.getPackageKey(), metadata);
        return mcpClientOptional.orElse(null);
    }
}
