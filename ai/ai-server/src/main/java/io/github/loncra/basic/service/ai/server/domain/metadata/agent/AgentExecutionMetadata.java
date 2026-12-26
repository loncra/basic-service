package io.github.loncra.basic.service.ai.server.domain.metadata.agent;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.state.AgentStateStore;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class AgentExecutionMetadata extends SourceOfTruthMetadata {

    public static final String CONVERSATION_KEY = "conversation";

    public static final String WORKSPACE_KEY = "workspace";

    public static final String USER_MESSAGE_KEY = "userMessage";

    public static final String ASSISTANT_MESSAGE_KEY = "assistantMessage";

    @Serial
    private static final long serialVersionUID = 3052411398538532515L;

    private AgentConversationEntity conversation;

    private AgentConversationEntity workspace;

    private AgentMessageEntity userMessage;

    private AgentMessageEntity assistantMessage;

    private AgentStateStore agentStateStore;

    public RuntimeContext toRuntimeContext() {
        return obtainRuntimeContextBuilder()
                .sessionId(conversation.getId())
                .put(AgentExecutionMetadata.class, this)
                .build();
    }


}
