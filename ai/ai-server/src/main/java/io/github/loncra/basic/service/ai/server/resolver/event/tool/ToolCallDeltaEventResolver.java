package io.github.loncra.basic.service.ai.server.resolver.event.tool;

import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.ToolCallDeltaEvent;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.event.AbstractAgentEventResolver;
import io.github.loncra.framework.commons.CastUtils;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class ToolCallDeltaEventResolver extends AbstractAgentEventResolver<ToolCallBlockContentMetadata> {

    @Override
    public boolean isSupport(AgentEvent event) {
        return ToolCallDeltaEvent.class.isAssignableFrom(event.getClass());
    }

    @Override
    protected List<ToolCallBlockContentMetadata> createPublishPatchContent(
            AgentEvent event,
            AgentExecutionMetadata execution
    ) {
        ToolCallDeltaEvent delta = CastUtils.cast(event);
        ToolCallBlockContentMetadata toolCallBlock = new ToolCallBlockContentMetadata();
        toolCallBlock.setId(delta.getToolCallId());
        toolCallBlock.setName(delta.getToolCallName());
        toolCallBlock.setValue(delta.getDelta());
        return List.of(toolCallBlock);
    }

    @Override
    public boolean postPublish(
            ToolCallBlockContentMetadata content,
            AgentExecutionMetadata execution
    ) {
        ToolCallDeltaEvent event = CastUtils.cast(content.getEventSource());
        ToolCallBlockContentMetadata toolCallBlock = execution.getAssistantMessage()
                .obtainBlock(event.getToolCallId(), AgentMessageContentTypeEnum.TOOL_CALL);
        appendDelta(content, toolCallBlock);
        execution.getAssistantMessage()
                .updateContent(toolCallBlock);

        return false;
    }

    private static void appendDelta(
            ToolCallBlockContentMetadata content,
            ToolCallBlockContentMetadata toolCallBlock
    ) {
        String current = StringUtils.defaultIfEmpty(toolCallBlock.getValue(), StringUtils.EMPTY);
        String delta = StringUtils.defaultIfEmpty(content.getValue(), StringUtils.EMPTY);
        toolCallBlock.setValue(current + delta);
    }
}
