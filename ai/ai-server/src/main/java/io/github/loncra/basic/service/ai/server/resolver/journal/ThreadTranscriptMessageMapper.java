package io.github.loncra.basic.service.ai.server.resolver.journal;

import io.agentscope.core.message.*;
import io.agentscope.core.model.ChatUsage;
import io.github.loncra.basic.service.ai.api.enumerate.AgentBlockStatusEnum;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.AgentChatMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.AnswerBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ThinkBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageRoleEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.DateUtils;
import io.github.loncra.framework.commons.enumerate.ValueEnum;
import io.github.loncra.framework.commons.enumerate.basic.ExecuteStatus;
import org.apache.commons.lang3.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.*;
import java.util.stream.Collectors;

@Deprecated
public final class ThreadTranscriptMessageMapper {

    private static final DateTimeFormatter TIMESTAMP_FORMATTER = new DateTimeFormatterBuilder()
            .appendPattern(DateUtils.DEFAULT_DATE_TIME_FORMATTER_PATTERN)
            .optionalStart()
            .appendFraction(ChronoField.MILLI_OF_SECOND, 1, 3, true)
            .optionalEnd()
            .toFormatter();

    private ThreadTranscriptMessageMapper() {
    }

    public static List<AgentMessageEntity> toMessages(
            AgentConversationEntity conversation,
            List<Msg> transcript
    ) {
        List<AgentMessageEntity> result = new ArrayList<>();
        if (conversation == null || transcript == null || transcript.isEmpty()) {
            return result;
        }

        AgentMessageEntity currentUser = null;
        AgentMessageEntity currentAssistant = null;

        for (Msg msg : transcript) {
            if (msg == null || msg.getRole() == null) {
                continue;
            }
            if (MsgRole.USER.equals(msg.getRole())) {
                flushAssistant(result, currentAssistant);
                currentAssistant = null;
                currentUser = toUserMessage(conversation, msg);
                result.add(currentUser);
                continue;
            }
            if (MsgRole.ASSISTANT.equals(msg.getRole()) || MsgRole.TOOL.equals(msg.getRole())) {
                if (currentAssistant == null) {
                    currentAssistant = newAssistantMessage(conversation, currentUser);
                }
                if (MsgRole.ASSISTANT.equals(msg.getRole())) {
                    appendAssistantMessage(currentAssistant, msg);
                } else {
                    appendToolResults(currentAssistant, msg);
                }
            }
        }
        flushAssistant(result, currentAssistant);
        return result;
    }

    private static AgentMessageEntity toUserMessage(
            AgentConversationEntity conversation,
            Msg msg
    ) {
        AgentMessageEntity user = baseMessage(conversation, msg.getId(), AgentMessageRoleEnum.USER);
        user.setStatus(ExecuteStatus.Success);
        user.setCreationTime(parseTimestamp(msg.getTimestamp()));
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("type", "text");
        content.put("value", StringUtils.defaultString(msg.getTextContent()));
        user.getContent().add(content);
        return user;
    }

    private static AgentMessageEntity newAssistantMessage(
            AgentConversationEntity conversation,
            AgentMessageEntity currentUser
    ) {
        AgentMessageEntity assistant = baseMessage(conversation, null, AgentMessageRoleEnum.ASSISTANT);
        assistant.setStatus(ExecuteStatus.Success);
        if (currentUser != null) {
            assistant.setParentId(currentUser.getId());
        }
        return assistant;
    }

    private static AgentMessageEntity baseMessage(
            AgentConversationEntity conversation,
            String id,
            AgentMessageRoleEnum role
    ) {

        AgentMessageEntity message = new AgentMessageEntity();

        message.setId(id);
        message.setRole(role);
        message.setConversationId(conversation.getId());
        message.setType(conversation.getLastChatType());
        message.setModel(conversation.getLastModel());
        /*message.setPrincipal(conversation.getPrincipal());
        message.setTenantId(conversation.getTenantId());*/

        return message;
    }

    private static void appendAssistantMessage(
            AgentMessageEntity assistant,
            Msg msg
    ) {
        assistant.setId(msg.getId());
        assistant.setCreationTime(parseTimestamp(msg.getTimestamp()));
        String replyId = msg.getId();

        for (ContentBlock block : msg.getContent()) {
            if (block instanceof ThinkingBlock thinkingBlock) {
                ThinkBlockContentMetadata think = new ThinkBlockContentMetadata();
                think.setId(replyId);
                think.setAssistantMessageId(assistant.getId());
                think.setValue(thinkingBlock.getThinking());
                think.setStatus(AgentBlockStatusEnum.DONE);
                assistant.updateContent(think);
            } else if (block instanceof ToolUseBlock toolUseBlock) {
                ToolCallBlockContentMetadata tool = new ToolCallBlockContentMetadata();
                tool.setId(toolUseBlock.getId());
                tool.setAssistantMessageId(assistant.getId());
                tool.setGroupId(replyId);
                tool.setName(toolUseBlock.getName());
                tool.setValue(resolveToolInput(toolUseBlock));
                tool.setHitlStatus(toolUseBlock.getState());
                tool.setStatus(resolveToolStatus(toolUseBlock.getState(), null));
                assistant.updateContent(tool);
                if (ToolCallState.ASKING.equals(toolUseBlock.getState())) {
                    assistant.setStatus(ExecuteStatus.Processing);
                }
            } else if (block instanceof TextBlock textBlock) {
                AnswerBlockContentMetadata answer = new AnswerBlockContentMetadata();
                answer.setId(replyId);
                answer.setAssistantMessageId(assistant.getId());
                answer.setValue(textBlock.getText());
                answer.setStatus(AgentBlockStatusEnum.DONE);
                assistant.updateContent(answer);
            }
        }
        appendUsage(assistant, msg.getUsage() != null ? msg.getUsage() : msg.getChatUsage());
    }

    private static void appendToolResults(
            AgentMessageEntity assistant,
            Msg msg
    ) {
        for (ContentBlock block : msg.getContent()) {
            if (!(block instanceof ToolResultBlock toolResultBlock)) {
                continue;
            }
            Map<String, Object> tool = findToolBlockMap(assistant, toolResultBlock.getId());
            if (tool == null) {
                tool = new LinkedHashMap<>();
                tool.put("id", toolResultBlock.getId());
                tool.put("type", AgentMessageContentTypeEnum.TOOL_CALL.getValue());
                tool.put("name", toolResultBlock.getName());
                tool.put("groupId", assistant.getId());
                assistant.getContent().add(tool);
            }
            tool.put("assistantMessageId", assistant.getId());
            tool.put("outputText", joinText(toolResultBlock.getOutput()));
            if (toolResultBlock.getState() != null) {
                tool.put("resultState", toolResultBlock.getState().getValue());
            }
            tool.put("status", resolveToolStatus(readHitlStatus(tool.get("hitlStatus")), toolResultBlock.getState()).getValue());
        }
    }

    private static void flushAssistant(
            List<AgentMessageEntity> result,
            AgentMessageEntity assistant
    ) {
        if (assistant != null && StringUtils.isNotBlank(assistant.getId())) {
            normalizeContentEnums(assistant);
            result.add(assistant);
        }
    }

    private static void normalizeContentEnums(AgentMessageEntity assistant) {
        for (Map<String, Object> block : assistant.getContent()) {
            block.replaceAll((key, value) -> normalizeEnumValue(value));
        }
    }

    private static Object normalizeEnumValue(Object value) {
        if (value instanceof ValueEnum<?> valueEnum) {
            return valueEnum.getValue();
        }
        if (value instanceof ToolCallState toolCallState) {
            return toolCallState.getValue();
        }
        if (value instanceof ToolResultState toolResultState) {
            return toolResultState.getValue();
        }
        if (value instanceof String text) {
            AgentBlockStatusEnum blockStatus = matchEnumName(AgentBlockStatusEnum.values(), text);
            if (blockStatus != null) {
                return blockStatus.getValue();
            }
            ToolCallState toolCallState = matchJavaEnum(ToolCallState.values(), text);
            if (toolCallState != null) {
                return toolCallState.getValue();
            }
            ToolResultState toolResultState = matchJavaEnum(ToolResultState.values(), text);
            if (toolResultState != null) {
                return toolResultState.getValue();
            }
        }
        return value;
    }

    private static <E extends Enum<E> & ValueEnum<?>> E matchEnumName(E[] values, String text) {
        for (E value : values) {
            if (value.name().equals(text) || Objects.equals(String.valueOf(value.getValue()), text)) {
                return value;
            }
        }
        return null;
    }

    private static <E extends Enum<E>> E matchJavaEnum(E[] values, String text) {
        for (E value : values) {
            if (value.name().equals(text)) {
                return value;
            }
        }
        return null;
    }

    private static void appendUsage(
            AgentMessageEntity assistant,
            ChatUsage usage
    ) {
        if (usage == null) {
            return;
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> usages = assistant.getMetadata().get(AgentChatMetadata.TOKEN_USAGE_KEY) instanceof List<?> existing
                ? (List<Map<String, Object>>) existing
                : new ArrayList<>();
        Map<String, Object> current = usages.stream()
                .filter(item -> AgentMessageContentTypeEnum.MODEL_CALL_END.getValue().equals(Objects.toString(item.get("usageType"), null))
                        || AgentMessageContentTypeEnum.MODEL_CALL_END.equals(item.get("usageType")))
                .findFirst()
                .orElseGet(() -> {
                    Map<String, Object> created = new LinkedHashMap<>();
                    created.put("type", AgentMessageContentTypeEnum.TOKEN_USAGE.getValue());
                    created.put("usageType", AgentMessageContentTypeEnum.MODEL_CALL_END.getValue());
                    created.put("inputTokens", 0);
                    created.put("outputTokens", 0);
                    created.put("cachedTokens", 0);
                    usages.add(created);
                    return created;
                });
        current.put("inputTokens", asInt(current.get("inputTokens")) + usage.getInputTokens());
        current.put("outputTokens", asInt(current.get("outputTokens")) + usage.getOutputTokens());
        current.put("cachedTokens", asInt(current.get("cachedTokens")) + usage.getCachedTokens());
        assistant.getMetadata().put(AgentChatMetadata.TOKEN_USAGE_KEY, usages);
    }

    private static int asInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        return 0;
    }

    private static String resolveToolInput(ToolUseBlock toolUseBlock) {
        if (StringUtils.isNotBlank(toolUseBlock.getContent())) {
            return toolUseBlock.getContent();
        }
        if (toolUseBlock.getInput() == null || toolUseBlock.getInput().isEmpty()) {
            return "{}";
        }
        return writeJson(toolUseBlock.getInput());
    }

    private static String writeJson(Object value) {
        try {
            return CastUtils.getObjectMapper().writeValueAsString(value);
        } catch (Exception e) {
            return Objects.toString(value);
        }
    }

    private static String joinText(List<ContentBlock> output) {
        if (output == null || output.isEmpty()) {
            return StringUtils.EMPTY;
        }
        return output.stream()
                .map(block -> block instanceof TextBlock textBlock ? textBlock.getText() : Objects.toString(block, StringUtils.EMPTY))
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.joining());
    }

    private static Map<String, Object> findToolBlockMap(
            AgentMessageEntity assistant,
            String toolCallId
    ) {
        for (Map<String, Object> block : assistant.getContent()) {
            if (!Objects.equals(toolCallId, Objects.toString(block.get("id"), null))) {
                continue;
            }
            if (!AgentMessageContentTypeEnum.TOOL_CALL.getValue().equals(Objects.toString(block.get("type"), null))) {
                continue;
            }
            return block;
        }
        return null;
    }

    private static ToolCallState readHitlStatus(Object value) {
        if (value instanceof ToolCallState state) {
            return state;
        }
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value);
        for (ToolCallState state : ToolCallState.values()) {
            if (state.name().equalsIgnoreCase(text) || state.getValue().equalsIgnoreCase(text)) {
                return state;
            }
        }
        return null;
    }

    private static AgentBlockStatusEnum resolveToolStatus(
            ToolCallState hitlStatus,
            ToolResultState resultState
    ) {
        if (ToolResultState.SUCCESS.equals(resultState)) {
            return AgentBlockStatusEnum.DONE;
        }
        if (resultState != null) {
            return AgentBlockStatusEnum.FAILED;
        }
        if (ToolCallState.ASKING.equals(hitlStatus)) {
            return AgentBlockStatusEnum.PENDING;
        }
        return AgentBlockStatusEnum.DONE;
    }

    private static Instant parseTimestamp(String timestamp) {
        if (StringUtils.isBlank(timestamp)) {
            return null;
        }
        try {
            return LocalDateTime.parse(timestamp, TIMESTAMP_FORMATTER)
                    .atZone(ZoneId.systemDefault())
                    .toInstant();
        } catch (Exception ignored) {
            try {
                return Instant.parse(timestamp);
            } catch (Exception ignoredAgain) {
                return null;
            }
        }
    }
}
