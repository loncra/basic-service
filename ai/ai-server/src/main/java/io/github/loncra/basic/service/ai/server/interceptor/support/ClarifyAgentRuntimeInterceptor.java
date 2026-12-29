package io.github.loncra.basic.service.ai.server.interceptor.support;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.*;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.QuestionnaireResumeMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.basic.service.ai.server.interceptor.AgentRuntimeInterceptor;
import io.github.loncra.basic.service.ai.server.service.agent.clarify.ClarifyModeManager;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.SystemException;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Order(2)
@Component
@RequiredArgsConstructor
public class ClarifyAgentRuntimeInterceptor implements AgentRuntimeInterceptor {

    private final ClarifyModeManager clarifyModeManager;

    @Override
    public Msg preExecute(AgentExecutionMetadata execution) {
        QuestionnaireResumeMetadata questionnaireResult = execution.getAssistantMessage().obtainQuestionnaireResultMetadataThenRemove();
        if (questionnaireResult == null || StringUtils.isBlank(questionnaireResult.getOutput())) {
            return null;
        }
        return Msg.builderForRole(MsgRole.TOOL)
                .content(createQuestionnaireToolResult(questionnaireResult))
                .build();
    }

    private ToolResultBlock createQuestionnaireToolResult(QuestionnaireResumeMetadata questionnaireResult) {
        return ToolResultBlock.text(questionnaireResult.getOutput())
                .withIdAndName(questionnaireResult.getToolCallId(), questionnaireResult.getName())
                .withState(Objects.requireNonNullElse(questionnaireResult.getResultState(), ToolResultState.SUCCESS));
    }

    @Override
    public Msg rejectPreviousAssistant(
            AgentExecutionMetadata execution,
            RuntimeContext runtimeContext,
            AgentMessageEntity previousAssistant
    ) {
        ToolUseBlock pendingClarifyAsk = findPendingClarifyAsk(previousAssistant);
        if (Objects.isNull(pendingClarifyAsk)) {
            return null;
        }
        clarifyModeManager.skip(runtimeContext);
        String text = SystemException.convertSupplier(() -> CastUtils.getObjectMapper().writeValueAsString(clarifyModeManager.createCancelledReceipt()));

        return Msg.builderForRole(MsgRole.TOOL)
                .content(ToolResultBlock.text(text)
                        .withIdAndName(pendingClarifyAsk.getId(), pendingClarifyAsk.getName())
                        .withState(ToolResultState.INTERRUPTED))
                .build();
    }

    private ToolUseBlock findPendingClarifyAsk(AgentMessageEntity assistantMessage) {
        if (Objects.isNull(assistantMessage)) {
            return null;
        }
        return assistantMessage.obtainMessageContents()
                .stream()
                .filter(s -> AgentMessageContentTypeEnum.TOOL_CALL.getValue().equals(s.getType()))
                .map(ToolCallBlockContentMetadata.class::cast)
                .filter(s -> ClarifyModeManager.CLARIFY_ASK.equals(s.getName()))
                .filter(s -> ToolResultState.SUSPENDED.equals(s.getResultState()))
                .map(ToolCallBlockContentMetadata::toToolUseBlock)
                .findFirst()
                .orElse(null);
    }
}
