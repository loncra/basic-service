package io.github.loncra.basic.service.ai.server.resolver;

import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;

/**
 * agent 会话解析器
 *
 * @author maurice.chen
 */
public interface AgentConversationResolver extends AgentExecuteChannelResolver {

    void preCreateConversation(
            AgentConversationEntity entity,
            SourceOfTruthMetadata execution
    );

    default void preUpdateConversation(
            AgentConversationEntity entity,
            SourceOfTruthMetadata execution
    ) {

    }

    default void postUpdateConversation(
            AgentConversationEntity entity,
            SourceOfTruthMetadata execution
    ) {

    }

    boolean isCreateDefaultIfNotExist(SourceOfTruthMetadata id);
}
