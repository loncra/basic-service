package io.github.loncra.basic.service.ai.server.controller.agent;


import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatBasicResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatRequestBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentResumeRequestBody;
import io.github.loncra.basic.service.ai.server.service.agent.AgentRuntimeService;
import io.github.loncra.basic.service.auth.api.enumerate.ResourceTypeEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.RestResult;
import io.github.loncra.framework.security.plugin.Plugin;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import io.github.loncra.framework.spring.web.device.DeviceUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

@RestController
@RequiredArgsConstructor
@RequestMapping("agent")
@Plugin(
        name = "智能体",
        id = "agent",
        authority = "isFullyAuthenticated()",
        type = ResourceTypeEnum.RESOURCE_TOOL_TYPE,
        sources = {ResourceSourceEnum.CONSOLE_SOURCE_VALUE,ResourceSourceEnum.PERSONAL_SOURCE_VALUE, ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE}
)
public class AgentRuntimeController {

    private final AgentRuntimeService agentRuntimeService;

    @PostMapping
    public AgentChatResponseBody chat(
            @Valid
            @RequestBody
            AgentChatRequestBody body,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ){

        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        return agentRuntimeService.chat(
                body,
                token,
                deviceIdentified
        );
    }

    @PutMapping
    public AgentChatBasicResponseBody resume(
            @Valid
            @RequestBody
            AgentResumeRequestBody body,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        return agentRuntimeService.resume(
                body,
                token,
                deviceIdentified
        );
    }

    /*@PostMapping("/questionnaire")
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
        return agentRuntimeService.questionnaire(
                body,
                token,
                deviceIdentified
        );
    }*/

    @DeleteMapping("/{conversationId}")
    public RestResult<String> interrupt(
            @PathVariable
            String conversationId,
            @RequestBody
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        String sessionId = agentRuntimeService.interrupt(
                conversationId,
                sourceOfTruthMetadata,
                token,
                deviceIdentified
        );
        return RestResult.of("中断 [" + sessionId + "] 会话成功");
    }

    @PostMapping(value = "/stream/{assistantMessageId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(
            @PathVariable
            String assistantMessageId,
            @RequestBody
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            @RequestParam(required = false, defaultValue = "true")
            boolean loadHistory,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        return agentRuntimeService.stream(
                assistantMessageId,
                sourceOfTruthMetadata,
                loadHistory,
                token,
                deviceIdentified
        );
    }
}
