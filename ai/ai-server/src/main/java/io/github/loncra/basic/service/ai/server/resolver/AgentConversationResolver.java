package io.github.loncra.basic.service.ai.server.resolver;

import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;

/**
 * agent 会话解析器
 *
 * @author maurice.chen
 */
public interface AgentConversationResolver extends AgentExecuteChannelResolver {

    default void preCreate(
            AgentConversationEntity entity,
            SourceOfTruthMetadata execution
    ) {

    }

    default void preUpdate(
            AgentConversationEntity entity
    ) {

    }

    default void postUpdate(
            AgentConversationEntity entity,
            SourceOfTruthMetadata execution
    ) {

    }

    boolean isCreateDefaultIfNotExist(SourceOfTruthMetadata id);

    void postCreate(AgentConversationEntity entity, SourceOfTruthMetadata execution);

    default void postDelete (
            AgentConversationEntity conversation,
            SourceOfTruthMetadata execution
    ) {

    }
}
