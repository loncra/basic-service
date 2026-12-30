package io.github.loncra.basic.service.ai.server.controller.agent;

import io.agentscope.core.agent.RuntimeContext;
import io.github.loncra.basic.service.ai.server.domain.body.agent.AgentQuestionnaireRequestBody;
import io.github.loncra.basic.service.ai.server.domain.body.agent.chat.AgentChatBasicResponseBody;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecuteMessageMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.service.agent.AgentRuntimeService;
import io.github.loncra.basic.service.ai.server.service.agent.clarify.ClarifyModeManager;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.security.plugin.Plugin;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import io.github.loncra.framework.spring.web.device.DeviceUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.web.bind.annotation.*;

import java.util.Objects;

@RestController
@RequiredArgsConstructor
@RequestMapping("agent/clarify")
@Plugin(
        name = "智能体澄清管理",
        id = "agent_clarify",
        parent = "agent",
        authority = "isFullyAuthenticated()",
        sources = {ResourceSourceEnum.CONSOLE_SOURCE_VALUE,ResourceSourceEnum.PERSONAL_SOURCE_VALUE, ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE}
)
public class AgentClarifyController {

    private final AgentRuntimeService agentRuntimeService;

    private final ClarifyModeManager clarifyModeManager;

    @PostMapping
    public AgentChatBasicResponseBody questionnaire(
            @Valid
            @RequestBody
            AgentQuestionnaireRequestBody body,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        AgentExecuteMessageMetadata messageMetadata = CastUtils.of(body.getSourceOfTruth(), AgentExecuteMessageMetadata.class);
        messageMetadata.setAssistantMessageId(body.getAssistantMessageId());
        messageMetadata.setDeviceIdentified(deviceIdentified);

        AgentExecutionMetadata execution = Objects.requireNonNull(agentRuntimeService.getAgentExecutionMetadata(messageMetadata, token), "找不到 AgentExecutionMetadata 内容");
        RuntimeContext context = agentRuntimeService.getFullRuntimeContext(execution);

        clarifyModeManager.questionnaire(
                body,
                context,
                execution
        );

        return agentRuntimeService.createAgentBasicResponseBody(messageMetadata, execution);
    }
}
