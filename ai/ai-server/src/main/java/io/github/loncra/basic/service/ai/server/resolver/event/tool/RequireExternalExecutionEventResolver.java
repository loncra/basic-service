package io.github.loncra.basic.service.ai.server.resolver.event.tool;

import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.RequireExternalExecutionEvent;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.message.ToolUseBlock;
import io.github.loncra.basic.service.ai.api.enumerate.AgentBlockStatusEnum;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.framework.commons.CastUtils;
import org.springframework.stereotype.Component;

import java.util.LinkedList;
import java.util.List;

@Component
public class RequireExternalExecutionEventResolver extends UpdateToolCallDataResolver {

    @Override
    protected List<ToolCallBlockContentMetadata> createPublishPatchContent(
            AgentEvent event,
            AgentExecutionMetadata execution
    ) {
        RequireExternalExecutionEvent externalEvent = CastUtils.cast(event);
        List<ToolCallBlockContentMetadata> result = new LinkedList<>();
        for (ToolUseBlock toolUseBlock : externalEvent.getToolCalls()) {
            ToolCallBlockContentMetadata metadata = new ToolCallBlockContentMetadata();
            metadata.setId(toolUseBlock.getId());
            metadata.setName(toolUseBlock.getName());
            metadata.setStatus(AgentBlockStatusEnum.PENDING);
            metadata.setResultState(ToolResultState.SUSPENDED);
            result.add(metadata);
        }
        return result;
    }

    @Override
    protected boolean postUpdate(
            ToolCallBlockContentMetadata content,
            AgentExecutionMetadata execution
    ) {
        execution.getConversation().setStatus(AgentChatStatusEnum.REQUEST_STOP);
        return false;
    }

    @Override
    public boolean isSupport(AgentEvent event) {
        return RequireExternalExecutionEvent.class.isAssignableFrom(event.getClass());
    }
}
