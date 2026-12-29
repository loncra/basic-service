package io.github.loncra.basic.service.ai.server.service.agent;

import io.agentscope.core.message.ToolCallState;
import io.agentscope.core.message.ToolResultState;
import io.github.loncra.basic.service.ai.api.enumerate.AgentBlockStatusEnum;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractAssistantMessageContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractBlockRunningContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.AnswerBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ThinkBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;

import java.time.Instant;
import java.util.LinkedList;
import java.util.List;

/**
 * 整轮结束或失败时，收口仍处于进行中的思考、回答和工具块。
 */
public final class AssistantInFlightBlockCloser {

    private AssistantInFlightBlockCloser() {
    }

    public static List<AbstractAssistantMessageContentMetadata> close(
            AgentMessageEntity assistant,
            AgentBlockStatusEnum status,
            ToolResultState toolResultState
    ) {
        Instant now = Instant.now();
        List<AbstractAssistantMessageContentMetadata> patches = new LinkedList<>();
        for (AbstractAssistantMessageContentMetadata content : assistant.obtainMessageContents()) {
            if (!(content instanceof AbstractBlockRunningContentMetadata running) || !shouldClose(content, running)) {
                continue;
            }

            running.setStatus(status);
            running.setEndTime(now);
            if (running instanceof ToolCallBlockContentMetadata tool) {
                tool.setResultState(toolResultState);
            }
            assistant.updateContent(running);
            patches.add(createPatch(assistant, running, status, toolResultState, now));
        }
        return patches;
    }

    private static boolean shouldClose(
            AbstractAssistantMessageContentMetadata content,
            AbstractBlockRunningContentMetadata running
    ) {
        if (!isInFlight(running.getStatus())) {
            return false;
        }
        if (AgentMessageContentTypeEnum.THINK.getValue().equals(content.getType())
                || AgentMessageContentTypeEnum.ANSWER.getValue().equals(content.getType())) {
            return true;
        }
        if (!(running instanceof ToolCallBlockContentMetadata tool)) {
            return false;
        }
        if (ToolResultState.SUSPENDED.equals(tool.getResultState())) {
            return false;
        }
        return !ToolCallState.ASKING.equals(tool.getHitlStatus())
                && !ToolCallState.PENDING.equals(tool.getHitlStatus());
    }

    private static boolean isInFlight(AgentBlockStatusEnum status) {
        return AgentBlockStatusEnum.READY.equals(status)
                || AgentBlockStatusEnum.PENDING.equals(status)
                || AgentBlockStatusEnum.RUNNING.equals(status);
    }

    private static AbstractAssistantMessageContentMetadata createPatch(
            AgentMessageEntity assistant,
            AbstractBlockRunningContentMetadata running,
            AgentBlockStatusEnum status,
            ToolResultState toolResultState,
            Instant endTime
    ) {
        AbstractBlockRunningContentMetadata patch;
        if (running instanceof ToolCallBlockContentMetadata) {
            ToolCallBlockContentMetadata toolPatch = new ToolCallBlockContentMetadata();
            toolPatch.setResultState(toolResultState);
            patch = toolPatch;
        } else if (running instanceof AnswerBlockContentMetadata) {
            patch = new AnswerBlockContentMetadata();
        } else {
            patch = new ThinkBlockContentMetadata();
        }
        patch.setId(running.getId());
        patch.setStatus(status);
        patch.setEndTime(endTime);
        patch.setAssistantMessageId(assistant.getId());
        return patch;
    }
}
