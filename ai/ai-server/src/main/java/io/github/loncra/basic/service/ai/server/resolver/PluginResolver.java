package io.github.loncra.basic.service.ai.server.resolver;

import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;

import java.util.List;

public interface PluginResolver {

    void removeFromCloud(
            PluginMetadata metadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    );

    void removeFromWorkspace(
            PluginMetadata metadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    );

    PluginTypeEnum getType();

    PluginPackageMetadata getPluginPackage(Long packageId);

    void install(
            UserPluginInstallMetadata metadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    );

    List<PluginInstallMetadata> findByCloud(BasicAgentExecutionMetadata agentExecution);

    List<PluginInstallMetadata> findByWorkspace(
            AuditAuthenticationToken token,
            String deviceIdentified
    );
}
