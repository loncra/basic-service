package io.github.loncra.basic.service.ai.server.resolver.event;

import io.agentscope.core.event.AgentEndEvent;
import io.agentscope.core.event.AgentEvent;
import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractAssistantMessageContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.AgentStatusContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.CustomizeMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentEventResolver;
import io.github.loncra.basic.service.ai.server.service.agent.AgentConversationService;
import io.github.loncra.basic.service.commons.constants.SystemConstants;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.enumerate.basic.ExecuteStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class AgentEndEventResolver implements AgentEventResolver {

    private final AgentConversationService agentConversationService;

    @Override
    public boolean isSupport(AgentEvent event) {
        return AgentEndEvent.class.isAssignableFrom(event.getClass());
    }

    @Override
    public List<AbstractAssistantMessageContentMetadata> process(
            AgentExecutionMetadata execution,
            AgentEvent event
    ) {
        List<AbstractAssistantMessageContentMetadata> result = new LinkedList<>();

        if (AgentChatStatusEnum.RUNNING.equals(execution.getConversation().getStatus())) {
            execution.getConversation().setStatus(AgentChatStatusEnum.COMPLETED);
        }

        execution.getAssistantMessage().setStatus(ExecuteStatus.Success);
        if (AgentChatStatusEnum.REQUEST_STOP.equals(execution.getConversation().getStatus())) {
            execution.getAssistantMessage().setStatus(ExecuteStatus.Processing);
        }

        agentConversationService.getAgentTranscriptMessageService().save(execution, execution.getAssistantMessage());
        agentConversationService.save(execution.getConversation(), execution);
        
        AgentEndEvent endEvent = CastUtils.cast(event);

        CustomizeMetadata customizeMetadata = new CustomizeMetadata();

        customizeMetadata.setId(endEvent.getReplyId());
        customizeMetadata.setEventType(AgentMessageContentTypeEnum.STREAM_STOP);
        customizeMetadata.setAssistantMessageId(execution.getAssistantMessage().getId());
        customizeMetadata.getMetadata().put(SystemConstants.STATUS_TABLE_FIELD_NAME, execution.getAssistantMessage().getStatus());

        result.add(customizeMetadata);

        AgentStatusContentMetadata contentMetadata = new AgentStatusContentMetadata();

        contentMetadata.setId(execution.getConversation().getId());
        contentMetadata.setStatus(execution.getConversation().getStatus());
        contentMetadata.setAssistantMessageId(execution.getAssistantMessage().getId());

        result.add(contentMetadata);

        return result;
    }
}
