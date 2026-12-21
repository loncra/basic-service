package io.github.loncra.basic.service.ai.server.resolver.mcp;

import io.agentscope.core.tool.mcp.McpClientWrapper;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.type.McpUserPluginInstallSource;
import io.github.loncra.basic.service.ai.api.domain.metadata.mcp.AbstractMcpClientTransportMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallStatusEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.domain.entity.hub.AiMcpPackageEntity;
import io.github.loncra.basic.service.ai.server.resolver.PluginInstallResolver;
import io.github.loncra.basic.service.ai.server.service.hub.AiMcpPackageService;
import io.github.loncra.basic.service.commons.enumerate.ApiKeyModeEnum;
import io.github.loncra.framework.commons.CastUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;


@Component
@RequiredArgsConstructor
public class McpPluginInstallResolver implements PluginInstallResolver {

    private final AiMcpPackageService aiMcpPackageService;

    /*@Override
    protected PluginPackageMetadata doGetPluginPackage(Long packageId) {
        return aiMcpPackageService.get(packageId);
    }

    @Override
    protected void doCloudInstall(
            UserPluginInstallMetadata userInstall,
            BasicAgentExecutionMetadata execution
    ) {
        McpUserPluginInstallSource metadata = CastUtils.convertValue(userInstall.getMetadata(), McpUserPluginInstallSource.class);
        if (ApiKeyModeEnum.NONE.equals(metadata.getAuthMode())) {
            userInstall.setStatus(PluginInstallStatusEnum.ACTIVATED);
        } else if (ApiKeyModeEnum.MANUAL.equals(metadata.getAuthMode())) {
            userInstall.setStatus(PluginInstallStatusEnum.PENDING);
            AiMcpPackageEntity mcpEntity =  CastUtils.cast(getPluginPackage(userInstall.getPackageId()));
            AbstractMcpClientTransportMetadata transport = mcpEntity.obtainMetadata()
                    .obtainClientTransport(mcpEntity.obtainClientDefaultConfig(userInstall.getMetadata()));
            aiMcpPackageService.createMcpClientWrapper(mcpEntity.getPackageKey(), transport)
                    .ifPresent(mcp -> this.validMcpClientWrapper(mcp, userInstall, mcpEntity));
        }

        userInstall.setMetadata(CastUtils.convertValue(metadata, CastUtils.MAP_TYPE_REFERENCE));
    }

    @Override
    protected void doWorkspaceInstall(
            AgentConversationEntity workspaceEntity,
            UserPluginInstallMetadata data,
            BasicAgentExecutionMetadata execution
    ) {
        doCloudInstall(data, execution);
    }*/

    @Override
    public PluginTypeEnum getType() {
        return PluginTypeEnum.MCP;
    }

    @Override
    public PluginPackageMetadata getPluginPackage(Long packageId) {
        return aiMcpPackageService.get(packageId);
    }

    @Override
    public void install(
            UserPluginInstallMetadata userInstall,
            AbstractFilesystem filesystem
    ) {
        McpUserPluginInstallSource metadata = CastUtils.convertValue(userInstall.getMetadata(), McpUserPluginInstallSource.class);
        if (ApiKeyModeEnum.NONE.equals(metadata.getAuthMode())) {
            userInstall.setStatus(PluginInstallStatusEnum.ACTIVATED);
        } else if (ApiKeyModeEnum.MANUAL.equals(metadata.getAuthMode())) {
            userInstall.setStatus(PluginInstallStatusEnum.PENDING);
            AiMcpPackageEntity mcpEntity =  CastUtils.cast(getPluginPackage(userInstall.getPackageId()));
            AbstractMcpClientTransportMetadata transport = mcpEntity.obtainMetadata()
                    .obtainClientTransport(mcpEntity.obtainClientDefaultConfig(userInstall.getMetadata()));
            aiMcpPackageService.createMcpClientWrapper(mcpEntity.getPackageKey(), transport)
                    .ifPresent(mcp -> this.validMcpClientWrapper(mcp, userInstall, mcpEntity));
        }

        userInstall.setMetadata(CastUtils.convertValue(metadata, CastUtils.MAP_TYPE_REFERENCE));
    }

    private void validMcpClientWrapper(
            McpClientWrapper mcpClientWrapper,
            UserPluginInstallMetadata entity,
            AiMcpPackageEntity mcpPackage
    ) {
        try (McpClientWrapper client = mcpClientWrapper) {
            client.initialize().block();
            aiMcpPackageService.initializeClient(client, mcpPackage.getInitializeTimeout());
            entity.setStatus(PluginInstallStatusEnum.ACTIVATED);
        } catch (Exception e) {
            entity.setStatus(PluginInstallStatusEnum.FAILURE);
            entity.setException(e.getMessage());
        }
    }
}
