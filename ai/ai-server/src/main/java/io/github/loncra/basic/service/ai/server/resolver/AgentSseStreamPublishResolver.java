package io.github.loncra.basic.service.ai.server.resolver;

import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractAssistantMessageContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecuteMessageMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.CustomizeMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.publisher.SignalType;
import reactor.core.publisher.Sinks;

import java.util.List;

public interface AgentSseStreamPublishResolver {

    void publish(
            String conversationId,
            AbstractAssistantMessageContentMetadata content
    );

    void clean(
            String conversationId,
            String streamId
    );

    Flux<ServerSentEvent<String>> open(
            AgentConversationEntity conversation,
            AgentMessageEntity assistant,
            boolean loadHistory
    );

    default List<ServerSentEvent<String>> getAgentMessageServerSentEvent(AgentMessageEntity assistant) {
        return assistant.obtainMessageContents()
                .stream()
                .map(AbstractAssistantMessageContentMetadata::toServerSentEvent)
                .toList();
    }

    void remove(String conversationId);

    boolean isCompleted(String conversationId);

    void interrupt(AgentConversationEntity conversation);

    Object listenerInterrupt(
            Agent agent,
            RuntimeContext ctx,
            Sinks.Many<AgentEvent> stopEventSink
    );

    void cleanListener(
            SignalType signalType,
            RuntimeContext ctx,
            Object returnValue
    );

    boolean isStreamBeforeInterrupt(RuntimeContext ctx);

    void reset(String conversationId);

    default void publishStreamStart(
            String channelKey,
            String assistantMessageKey
    ) {
        reset(channelKey);
        CustomizeMetadata metadata = new CustomizeMetadata();
        metadata.setId(assistantMessageKey);
        metadata.setEventType(AgentMessageContentTypeEnum.STREAM_START);
        publish(channelKey, metadata);
    }

    void sendExecuteMessage(
            AgentExecuteMessageMetadata metadata,
            boolean transactionSynchronization
    );
}
