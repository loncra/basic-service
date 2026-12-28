package io.github.loncra.basic.service.ai.server.resolver.event.tool;

import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.ExternalExecutionResultEvent;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.github.loncra.basic.service.ai.api.enumerate.AgentBlockStatusEnum;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.framework.commons.CastUtils;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedList;
import java.util.List;

@Component
public class ExternalExecutionResultEventResolver extends UpdateToolCallDataResolver {

    @Override
    protected List<ToolCallBlockContentMetadata> createPublishPatchContent(
            AgentEvent event,
            AgentExecutionMetadata execution
    ) {
        ExternalExecutionResultEvent resultEvent = CastUtils.cast(event);
        List<ToolCallBlockContentMetadata> result = new LinkedList<>();
        for (ToolResultBlock toolResult : resultEvent.getToolResults()) {
            ToolCallBlockContentMetadata metadata = new ToolCallBlockContentMetadata();
            metadata.setId(toolResult.getId());
            metadata.setName(toolResult.getName());
            metadata.setOutputText(extractText(toolResult));
            metadata.setResultState(toolResult.getState());
            metadata.setStatus(AgentBlockStatusEnum.DONE);
            metadata.setEndTime(Instant.now());
            result.add(metadata);
        }
        return result;
    }

    @Override
    protected boolean postUpdate(
            ToolCallBlockContentMetadata content,
            AgentExecutionMetadata execution
    ) {
        return true;
    }

    @Override
    public boolean isSupport(AgentEvent event) {
        return ExternalExecutionResultEvent.class.isAssignableFrom(event.getClass());
    }

    private String extractText(ToolResultBlock toolResult) {
        if (toolResult.getOutput() == null) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (ContentBlock block : toolResult.getOutput()) {
            if (block instanceof TextBlock textBlock && textBlock.getText() != null) {
                text.append(textBlock.getText());
            }
        }
        return text.toString();
    }
}
