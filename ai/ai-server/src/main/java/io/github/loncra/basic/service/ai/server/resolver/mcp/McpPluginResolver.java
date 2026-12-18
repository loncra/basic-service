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
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.resolver.AbstractPluginResolver;
import io.github.loncra.basic.service.ai.server.service.hub.AiMcpPackageService;
import io.github.loncra.basic.service.commons.enumerate.ApiKeyModeEnum;
import io.github.loncra.framework.commons.CastUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class McpPluginResolver extends AbstractPluginResolver /*extends AbstractPluginResolver*/ {

    private final AiMcpPackageService aiMcpPackageService;

    @Override
    protected PluginPackageMetadata doGetPluginPackage(Long packageId) {
        return aiMcpPackageService.get(packageId);
    }

    @Override
    protected void doInstall(
            AbstractFilesystem filesystem,
            UserPluginInstallMetadata userInstall,
            BasicAgentExecutionMetadata execution
    ) {
        McpUserPluginInstallSource metadata = CastUtils.convertValue(userInstall.getMetadata(), McpUserPluginInstallSource.class);
        if (ApiKeyModeEnum.NONE.equals(metadata.getAuthMode())) {
            userInstall.setStatus(PluginInstallStatusEnum.ACTIVATED);
        } else if (ApiKeyModeEnum.MANUAL.equals(metadata.getAuthMode())) {
            userInstall.setStatus(PluginInstallStatusEnum.PENDING);
            AiMcpPackageEntity mcpEntity =  CastUtils.cast(getPluginPackage(userInstall.getPackageId()));
            Map<String, Object> config = new LinkedHashMap<>();
            metadata.getConfig().forEach(item -> config.put(item.getId(), item.getValue()));
            AbstractMcpClientTransportMetadata transport = mcpEntity.obtainMetadata().obtainClientTransport(config);
            aiMcpPackageService.createMcpClientWrapper(mcpEntity.getPackageKey(), transport)
                    .ifPresent(mcp -> this.validMcpClientWrapper(mcp, userInstall, mcpEntity));
        }

        userInstall.setMetadata(CastUtils.convertValue(metadata, CastUtils.MAP_TYPE_REFERENCE));
    }

    @Override
    public PluginTypeEnum getType() {
        return PluginTypeEnum.MCP;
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
