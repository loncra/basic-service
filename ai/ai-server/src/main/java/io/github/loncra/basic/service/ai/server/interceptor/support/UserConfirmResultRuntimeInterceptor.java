package io.github.loncra.basic.service.ai.server.interceptor.support;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.ConfirmResult;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.ToolCallState;
import io.agentscope.core.message.ToolUseBlock;
import io.github.loncra.basic.service.ai.api.enumerate.AgentBlockStatusEnum;
import io.github.loncra.basic.service.ai.server.domain.body.agent.AgentResumeRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.basic.service.ai.server.interceptor.AgentRuntimeInterceptor;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.SystemException;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.*;

@Order(1)
@Component
@RequiredArgsConstructor
public class UserConfirmResultRuntimeInterceptor implements AgentRuntimeInterceptor {

    @Override
    public Msg preExecute(AgentExecutionMetadata execution) {
        List<ConfirmResult> resumeConfirmResults = execution.getAssistantMessage().obtainUserConfirmResultMetadataThenRemove();
        if (CollectionUtils.isEmpty(resumeConfirmResults)) {
            return null;
        }
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put(Msg.METADATA_CONFIRM_RESULTS, resumeConfirmResults);
        return Msg.builderForRole(MsgRole.USER)
                .metadata(metadata)
                .build();
    }

    @Override
    public Msg rejectPreviousAssistant(
            AgentExecutionMetadata execution,
            RuntimeContext runtimeContext,
            AgentMessageEntity previousAssistant
    ) {
        List<ConfirmResult> confirmResults = createRejectConfirmResults(previousAssistant);
        if (CollectionUtils.isEmpty(confirmResults)) {
            return null;
        }
        execution.getConversation().setStatus(AgentChatStatusEnum.REJECT_ALL);
        return Msg.builder()
                .role(MsgRole.USER)
                .metadata(Map.of(Msg.METADATA_CONFIRM_RESULTS, confirmResults))
                .build();
    }

    private List<ConfirmResult> createRejectConfirmResults(
            AgentMessageEntity assistantMessage
    ) {
        return findAskingToolCalls(assistantMessage)
                .stream()
                .map(s -> new ConfirmResult(false, s))
                .toList();
    }

    public static void resume(
            AgentResumeRequestBody body,
            AgentExecutionMetadata execution
    ) {
        List<ConfirmResult> confirmResults = getResumeConfirmResults(body.getConfirmResults(), execution);

        execution.getAssistantMessage().saveUserConfirmResultMetadata(confirmResults);
        applyConfirmResults(execution.getAssistantMessage(), confirmResults);
    }

    public static List<ToolUseBlock> findAskingToolCalls(AgentMessageEntity assistantMessage) {
        if (Objects.isNull(assistantMessage)) {
            return List.of();
        }
        return assistantMessage.obtainMessageContents()
                .stream()
                .filter(s -> AgentMessageContentTypeEnum.TOOL_CALL.getValue().equals(s.getType()))
                .map(ToolCallBlockContentMetadata.class::cast)
                .filter(s -> AgentBlockStatusEnum.PENDING.equals(s.getStatus()))
                .filter(s -> ToolCallState.ASKING.equals(s.getHitlStatus()) || ToolCallState.PENDING.equals(s.getHitlStatus()))
                .map(ToolCallBlockContentMetadata::toToolUseBlock)
                .toList();
    }

    public static List<ConfirmResult> getResumeConfirmResults(
            List<AgentResumeRequestBody.ConfirmResult> confirmResults,
            AgentExecutionMetadata execution
    ) {
        List<ToolUseBlock> askingToolCalls = findAskingToolCalls(execution.getAssistantMessage());
        SystemException.isTrue(!askingToolCalls.isEmpty(), "会话 [" + execution.getConversation().getId() + "] 没有等待确认的工具调用");

        List<ConfirmResult> results = new LinkedList<>();
        for (ToolUseBlock toolUseBlock : askingToolCalls) {
            Boolean confirm = confirmResults
                    .stream()
                    .filter(s -> s.getToolCallId().equals(toolUseBlock.getId()))
                    .findFirst()
                    .map(AgentResumeRequestBody.ConfirmResult::isConfirmed)
                    .orElseThrow(() -> new SystemException("ID 为 [" + toolUseBlock.getId() + "] 的工具需要确认"));
            results.add(new ConfirmResult(confirm, toolUseBlock));
        }
        return results;
    }

    public static void applyConfirmResults(
            AgentMessageEntity assistantMessage,
            List<ConfirmResult> confirmResults
    ) {
        for (ConfirmResult confirmResult : confirmResults) {
            ToolCallBlockContentMetadata content = assistantMessage.obtainMessageContents().stream()
                    .filter(s -> confirmResult.getToolCall().getId().equals(s.getId()))
                    .map(s -> CastUtils.cast(s, ToolCallBlockContentMetadata.class))
                    .findFirst()
                    .orElseThrow(() -> new SystemException("找不到 ID 为 [" + confirmResult.getToolCall().getId() + "] 的工具待确认内容"));

            content.setUserConfirmed(confirmResult.isConfirmed());
            content.setHitlStatus(confirmResult.isConfirmed() ? ToolCallState.ALLOWED : ToolCallState.FINISHED);
            assistantMessage.updateContent(content);
        }
    }
}