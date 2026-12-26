package io.github.loncra.basic.service.ai.server.interceptor.support;

import io.agentscope.core.ReActAgent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.model.Model;
import io.github.loncra.basic.service.ai.server.config.ConversationConfig;
import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractAssistantMessageContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.AgentTokenUsageMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.CustomizeMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.basic.service.ai.server.interceptor.AgentStreamEventInterceptor;
import io.github.loncra.basic.service.ai.server.service.ModelSettingService;
import io.github.loncra.basic.service.ai.server.service.agent.AgentConversationService;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.enumerate.NameEnum;
import io.github.loncra.framework.commons.enumerate.basic.ExecuteStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.text.MessageFormat;
import java.util.List;
import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
public class GenerateConversationNameInterceptor implements AgentStreamEventInterceptor {

    private final ModelSettingService modelSettingService;

    private final ConversationConfig conversationConfig;

    private final AgentConversationService agentConversationService;

    @Override
    public List<AbstractAssistantMessageContentMetadata> postEventsStream(
            AgentExecutionMetadata execution
    ) {

        if (AgentChatStatusEnum.STOPPED.equals(execution.getConversation().getStatus())) {
            log.info("话题 {} 用户已手动停止, 跳过本次生成名称流程", execution.getConversation().getId());
            return List.of();
        }

        if (!ExecuteStatus.PENDING_STATUS.contains(execution.getConversation().getGenerateNameStatus())) {
            log.info("话题 {} 正在生成名称, 跳过本次生成名称流程", execution.getConversation().getId());
            return List.of();
        }
        execution.getConversation().setGenerateNameStatus(ExecuteStatus.Processing);
        agentConversationService.save(execution.getConversation(), execution);

        Model model = modelSettingService.getModel(execution.getAssistantMessage().getModel(), null);

        ReActAgent.Builder builder = ReActAgent.builder()
                .name(GenerateConversationNameInterceptor.class.getSimpleName())
                .model(model);
        try (ReActAgent agent = builder.build()) {

            String message = MessageFormat.format(
                    conversationConfig.getGeneratePrompt(),
                    execution.getUserMessage().obtainUserText(),
                    execution.getAssistantMessage().obtainAssistantAnswerText()
            );
            Msg msg = agent.call(message, execution.toRuntimeContext()).block(conversationConfig.getGenerateTimeout().toDuration());
            if (Objects.isNull(msg)) {
                return List.of();
            }

            AgentTokenUsageMetadata usage = CastUtils.of(msg.getChatUsage(), AgentTokenUsageMetadata.class);
            usage.setUsageType(AgentMessageContentTypeEnum.GENERATE_CONVERSATION_NAME);
            usage.setId(execution.getConversation().getId());
            usage.setAssistantMessageId(execution.getAssistantMessage().getId());

            execution.getAssistantMessage().saveAgentTokenUsageMetadata(usage);
            agentConversationService.getAgentTranscriptMessageService().save(execution, execution.getAssistantMessage());

            execution.getConversation().setName(StringUtils.defaultIfEmpty(msg.getTextContent(), execution.getConversation().getName()));
            execution.getConversation().setGenerateNameStatus(ExecuteStatus.Success);

            CustomizeMetadata content = new CustomizeMetadata();
            content.setEventType(AgentMessageContentTypeEnum.GENERATE_CONVERSATION_NAME);
            content.setId(execution.getConversation().getId());
            content.getMetadata().put(NameEnum.FIELD_NAME, execution.getConversation().getName());
            content.setAssistantMessageId(execution.getAssistantMessage().getId());

            return List.of(content, usage);
        } catch (Exception e) {
            log.error("会话 [{}] 生成名称失败", execution.getConversation().getId(), e);
            execution.getConversation().setGenerateNameStatus(ExecuteStatus.Failure);
            return List.of();
        } finally {
            agentConversationService.save(execution.getConversation(), execution);
        }
    }
}
