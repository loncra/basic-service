package io.github.loncra.basic.service.ai.server.resolver.event;

import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.RequestStopEvent;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.CustomizeMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.framework.commons.CastUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class RequestStopEventResolver extends AbstractAgentEventResolver<CustomizeMetadata> {

    public static final String USER_ID_KEY = "userId";
    public static final String SESSION_ID_KEY = "sessionId";
    public static final String STOP_REASON_KEY = "stopReason";

    @Override
    protected List<CustomizeMetadata> createPublishPatchContent(
            AgentEvent event,
            AgentExecutionMetadata execution
    ) {
        RequestStopEvent requestStopEvent = CastUtils.cast(event);

        CustomizeMetadata metadata = new CustomizeMetadata();
        metadata.setEventType(AgentMessageContentTypeEnum.REQUEST_STOP);
        metadata.getMetadata().put(STOP_REASON_KEY, requestStopEvent.getGenerateReason());
        metadata.getMetadata().put(USER_ID_KEY, execution.getToken().getName());
        metadata.getMetadata().put(SESSION_ID_KEY, execution.getConversation().getId());

        return List.of(metadata);
    }

    @Override
    public boolean postPublish(
            CustomizeMetadata content,
            AgentExecutionMetadata execution
    ) {
        execution.getConversation().setStatus(AgentChatStatusEnum.REQUEST_STOP);
        //execution.getAssistantMessage().setStatus(ExecuteStatus.Success);
        //assistant.setStatus(AgentChatStatusEnum.REQUEST_STOP);
        //AgentExecutionMetadata execution = Objects.requireNonNull(context.get(AgentExecutionMetadata.class), "找不到执行元数据");

        //AgentRuntimeResolver agentRuntimeResolver = context.get(AgentRuntimeResolver.class);
        //agentRuntimeResolver.getAgentRecordStore(execution).saveAssistant(assistant);
        return true;
    }

    @Override
    public boolean isSupport(AgentEvent event) {
        return RequestStopEvent.class.isAssignableFrom(event.getClass());
    }
}
