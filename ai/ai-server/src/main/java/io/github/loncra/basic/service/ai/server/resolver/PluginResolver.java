package io.github.loncra.basic.service.ai.server.resolver;

import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.AbstractUserPluginInstallSource;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentPluginInstructionContext;
import io.github.loncra.basic.service.commons.domain.metadata.chat.InstructionMessageMetadata;

import java.util.List;

public interface PluginResolver {

    List<InstructionMessageMetadata> getUserAgentMessageHits(AgentMessageEntity userMessage);

    void applyAgentPluginInstruction(
            AgentPluginInstructionContext context,
            List<InstructionMessageMetadata> hits
    );

    PluginTypeEnum getTargetType();

    void applyAgentHubInstall(UserPluginInstallMetadata entity);

    AbstractUserPluginInstallSource getAgentHubInstallMetadata(Long packageId);

    PluginPackageMetadata getPluginPackage(Long packageId);
}
