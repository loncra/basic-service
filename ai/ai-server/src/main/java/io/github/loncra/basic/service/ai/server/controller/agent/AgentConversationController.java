package io.github.loncra.basic.service.ai.server.controller.agent;

import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.service.agent.AgentConversationService;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.HttpRequestParameterMapUtils;
import io.github.loncra.framework.commons.RestResult;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import io.github.loncra.framework.commons.page.Page;
import io.github.loncra.framework.commons.page.PageRequest;
import io.github.loncra.framework.security.plugin.Plugin;
import io.github.loncra.framework.spring.security.core.audit.OperationDataTrace;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import io.github.loncra.framework.spring.web.device.DeviceUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("agent/conversation")
@Plugin(
        name = "智能体对话管理",
        id = "agent_conversation",
        parent = "agent",
        authority = "isFullyAuthenticated()",
        sources = {ResourceSourceEnum.CONSOLE_SOURCE_VALUE,ResourceSourceEnum.PERSONAL_SOURCE_VALUE, ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE}
)
public class AgentConversationController {

    private final AgentConversationService agentConversationService;

    @PutMapping("{name}")
    @OperationDataTrace("创建工作空间")
    public RestResult<Object> createWorkspace(
            @PathVariable
            String name,
            @RequestBody
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        SourceOfTruthMetadata execute = CastUtils.of(sourceOfTruthMetadata, SourceOfTruthMetadata.class);
        execute.setDeviceIdentified(deviceIdentified);
        execute.setToken(token);
        AgentConversationEntity entity = agentConversationService.createWorkspace(
                execute,
                name,
                AgentConversationTypeEnum.CUSTOMIZE_WORKSPACE
        );
        return RestResult.ofSuccess("保存成功", (Object)entity.getId());
    }

    @PutMapping("/update/name/{name}")
    @OperationDataTrace("更新对话名称")
    public RestResult<AgentConversationEntity> updateName(
            @PathVariable
            String name,
            @RequestBody
            IdValueMetadata<String, BasicSourceOfTruthMetadata> sourceOfTruthMetadata,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        SourceOfTruthMetadata execute = CastUtils.of(sourceOfTruthMetadata.getValue(), SourceOfTruthMetadata.class);
        execute.setDeviceIdentified(deviceIdentified);
        execute.setToken(token);
        AgentConversationEntity entity = agentConversationService.updateName(
                execute,
                name,
                sourceOfTruthMetadata.getId()
        );
        return RestResult.ofSuccess("修改成功", entity);
    }

    @PostMapping
    public List<AgentConversationEntity> find(
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        return agentConversationService.find(
                token,
                deviceIdentified
        );
    }

    @DeleteMapping
    public RestResult<Void> delete(
            @RequestBody
            List<IdValueMetadata<String, BasicSourceOfTruthMetadata>> conversations,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        agentConversationService.delete(
                conversations,
                token,
                deviceIdentified
        );
        return RestResult.of("删除" + conversations.size() + "条记录成功");
    }

    @PostMapping("message/history/{conversationId}")
    public Page<AgentMessageEntity> history(
            PageRequest pageRequest,
            HttpServletRequest request,
            @RequestBody
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            @RequestParam(required = false, defaultValue = "false")
            boolean totalPage,
            @PathVariable
            String conversationId,
            @CurrentSecurityContext
            SecurityContext securityContext
    ) {
        MultiValueMap<String, String> parameter = HttpRequestParameterMapUtils.castMapToMultiValueMap(request.getParameterMap());
        MultiValueMap<String, Object> filter = new LinkedMultiValueMap<>();
        parameter.forEach(filter::addAll);
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        return agentConversationService.histories(
                pageRequest,
                filter,
                sourceOfTruthMetadata,
                conversationId,
                totalPage,
                token,
                request.getHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
        );
    }

    @PostMapping("message/positioning/page/number/{conversationId}/{messageId}/{pageSize:\\d+}")
    public RestResult<Integer> positioningPageNumber(
            @PathVariable
            String conversationId,
            @PathVariable
            String messageId,
            @PathVariable
            int pageSize,
            @RequestBody
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        return RestResult.ofSuccess(
                agentConversationService.positioningMessagePageNumber(
                        sourceOfTruthMetadata,
                        conversationId,
                        messageId,
                        pageSize,
                        token,
                        deviceIdentified
                )
        );
    }
}
