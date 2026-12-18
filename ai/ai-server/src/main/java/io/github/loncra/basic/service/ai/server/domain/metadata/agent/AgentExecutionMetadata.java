package io.github.loncra.basic.service.ai.server.domain.metadata.agent;

import io.agentscope.core.agent.RuntimeContext;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.resolver.AgentChannelResolver;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFileSystemFactory;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.util.Objects;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class AgentExecutionMetadata extends BasicAgentExecutionMetadata {

    @Serial
    private static final long serialVersionUID = 3052411398538532515L;

    private AgentConversationEntity conversation;

    private AgentConversationEntity workspace;

    private AgentMessageEntity userMessage;

    private AgentMessageEntity assistantMessage;

    public RuntimeContext toRuntimeContext(AgentChannelResolver agentChannelResolver) {
        RuntimeContext.Builder builder = RuntimeContext.builder()
                .userId(SourceOfTruthFileSystemFactory.segment(getToken().getName()))
                .sessionId(conversation.getId())
                .put(AgentExecutionMetadata.class, this);
        if (Objects.nonNull(agentChannelResolver)) {
            builder.put(AgentChannelResolver.class, agentChannelResolver);
        }
        return builder.build();
    }


}
