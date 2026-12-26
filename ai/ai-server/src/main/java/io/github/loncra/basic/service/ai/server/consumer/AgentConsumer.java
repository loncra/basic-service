package io.github.loncra.basic.service.ai.server.consumer;

import com.rabbitmq.client.Channel;
import io.github.loncra.basic.service.ai.api.constants.AiConstants;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecuteMessageMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.service.agent.AgentRuntimeService;
import io.github.loncra.basic.service.commons.constants.SystemConstants;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
public class AgentConsumer {

    private final AgentRuntimeService agentRuntimeService;

    @RabbitListener(
            bindings = @QueueBinding(
                    value = @Queue(value = AiConstants.MQ_AGENT_EXECUTE_QUEUE, durable = "true"),
                    exchange = @Exchange(value = SystemConstants.SYS_AI_RABBITMQ_EXCHANGE),
                    key = AiConstants.MQ_AGENT_EXECUTE_QUEUE
            )
    )
    public void execute(
            String payload,
            Channel channel,
            @Header(AmqpHeaders.DELIVERY_TAG) long tag
    ) throws IOException {
        AgentExecuteMessageMetadata executeMessage;
        try {
            executeMessage = CastUtils.getObjectMapper().readValue(payload, AgentExecuteMessageMetadata.class);
        }
        catch (Exception e) {
            log.error("解析执行消息失败", e);
            channel.basicNack(tag, false, false);
            return;
        }

        SecurityContext securityContext = SecurityContextHolder.getContext();
        if (Objects.isNull(securityContext.getAuthentication()) || !AuditAuthenticationToken.class.isAssignableFrom(securityContext.getAuthentication().getClass())) {
            log.info("ID 为 [{}] 的助手消息在本次消费中无法获取认证信息跳过执行", executeMessage.getAssistantMessageId());
            channel.basicNack(tag, false, false);
            return;
        }

        AgentExecutionMetadata execution;
        try {
            AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
            execution = agentRuntimeService.getAgentExecutionMetadata(executeMessage, token);
        }
        catch (Exception e) {
            log.info("执行引用 [{}] 组装执行内容失败，跳过执行: {}", executeMessage.getAssistantMessageId(), e.getMessage());
            channel.basicAck(tag, false);
            return;
        }

        if (Objects.isNull(execution)) {
            log.info("执行引用 [{}] 组装执行内容为 null", executeMessage.getAssistantMessageId());
            channel.basicAck(tag, false);
            return;
        }

        try {
            agentRuntimeService.execute(execution);
            channel.basicAck(tag, false);
        } catch (Exception e) {
            log.error("执行 ID 为 [{}] 的对话消息失败，助手消息 ID 为 [{}]", execution.getConversation().getId(), execution.getAssistantMessage().getId(), e);
            channel.basicNack(tag, false, false);
        }
    }
}
