package io.github.loncra.basic.service.ai.server.resolver.event;

import io.agentscope.core.event.AgentEvent;
import io.github.loncra.basic.service.ai.server.domain.AssistantMessageStopEvent;
import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractAssistantMessageContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.CustomizeMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentEventResolver;
import io.github.loncra.basic.service.ai.server.service.agent.AgentConversationService;
import io.github.loncra.basic.service.commons.constants.SystemConstants;
import io.github.loncra.framework.commons.CastUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class AssistantMessageStopEventResolver implements AgentEventResolver {

    private final AgentConversationService agentConversationService;

    @Override
    public boolean isSupport(AgentEvent event) {
        return AssistantMessageStopEvent.class.isAssignableFrom(event.getClass());
    }

    @Override
    public List<AbstractAssistantMessageContentMetadata> process(
            AgentExecutionMetadata execution,
            AgentEvent event
    ) {
        //AgentRuntimeResolver agentRuntimeResolver = context.get(AgentRuntimeResolver.class);

        AssistantMessageStopEvent stopEvent = CastUtils.cast(event);
        //assistant.setStatus(AgentChatStatusEnum.STOPPED);
        execution.getConversation().setStatus(AgentChatStatusEnum.STOPPED);
        agentConversationService.save(execution.getConversation(), execution);
        //agentRuntimeResolver.getAgentRecordStore(execution).saveAssistant(assistant);
        agentConversationService.getAgentTranscriptMessageService().save(execution, execution.getAssistantMessage());

        CustomizeMetadata metadata = new CustomizeMetadata();
        metadata.setId(stopEvent.getId());
        metadata.setEventType(AgentMessageContentTypeEnum.STREAM_STOP);
        metadata.setAssistantMessageId(execution.getAssistantMessage().getId());
        metadata.getMetadata().put(SystemConstants.STATUS_TABLE_FIELD_NAME, execution.getConversation().getStatus());

        return List.of(metadata);
    }
}
