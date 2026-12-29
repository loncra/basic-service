package io.github.loncra.basic.service.ai.server.interceptor.support;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.ConfirmResult;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.ToolCallState;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.basic.service.ai.server.interceptor.AgentRuntimeInterceptor;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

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
        if (Objects.isNull(assistantMessage)) {
            return List.of();
        }
        return assistantMessage.obtainMessageContents()
                .stream()
                .filter(s -> AgentMessageContentTypeEnum.TOOL_CALL.getValue().equals(s.getType()))
                .map(ToolCallBlockContentMetadata.class::cast)
                .filter(s -> ToolCallState.ASKING.equals(s.getHitlStatus()) || ToolCallState.PENDING.equals(s.getHitlStatus()))
                .map(ToolCallBlockContentMetadata::toToolUseBlock)
                .map(s -> new ConfirmResult(false, s))
                .toList();
    }
}