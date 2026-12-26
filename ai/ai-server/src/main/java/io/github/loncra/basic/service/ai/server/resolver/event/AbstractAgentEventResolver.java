package io.github.loncra.basic.service.ai.server.resolver.event;

import io.agentscope.core.event.AgentEvent;
import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractAssistantMessageContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.resolver.AgentEventResolver;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.LinkedList;
import java.util.List;

@Setter(onMethod_ = @Autowired)
public abstract class AbstractAgentEventResolver<T extends AbstractAssistantMessageContentMetadata> implements AgentEventResolver {

    @Override
    public List<AbstractAssistantMessageContentMetadata> process(
            AgentExecutionMetadata execution,
            AgentEvent event
    ) {
        List<T> contents = createPublishPatchContent(event, execution);
        for (T content : contents) {
            content.setEventSource(event);
            content.setAssistantMessageId(execution.getAssistantMessage().getId());
        }
        return new LinkedList<>(contents);
    }

    public boolean postPublish(
            T content,
            AgentExecutionMetadata execution
    ) {
        return false;
    }

    protected abstract List<T> createPublishPatchContent(
            AgentEvent event,
            AgentExecutionMetadata execution
    );

    /*protected void updateAssistantContent(AgentMessageEntity assistant, RuntimeContext context) {
        AgentExecutionMetadata execution = Objects.requireNonNull(
                Objects.isNull(context) ? null : context.get(AgentExecutionMetadata.class),
                "找不到执行元数据，无法持久化助手消息"
        );
        AgentRuntimeResolver agentRuntimeResolver = context.get(AgentRuntimeResolver.class);
        agentRuntimeResolver.getAgentRecordStore(execution).saveAssistant(assistant);
    }*/

}
