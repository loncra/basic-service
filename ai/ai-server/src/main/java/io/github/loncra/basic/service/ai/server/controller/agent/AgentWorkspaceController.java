package io.github.loncra.basic.service.ai.server.controller.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.domain.body.agent.workspace.AgentWorkspaceContentBody;
import io.github.loncra.basic.service.ai.server.domain.body.agent.workspace.AgentWorkspaceNodeBody;
import io.github.loncra.basic.service.ai.server.domain.body.agent.workspace.AgentWorkspacePathBody;
import io.github.loncra.basic.service.ai.server.domain.body.agent.workspace.AgentWorkspaceRenameBody;
import io.github.loncra.basic.service.ai.server.service.agent.AgentWorkspaceService;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.RestResult;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import io.github.loncra.framework.security.plugin.Plugin;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import io.github.loncra.framework.spring.web.device.DeviceUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("agent/workspace")
@PreAuthorize("isFullyAuthenticated()")
@Plugin(
        name = "智能体工作空间文件",
        id = "agent_workspace",
        parent = "agent",
        authority = "isFullyAuthenticated()",
        sources = {ResourceSourceEnum.CONSOLE_SOURCE_VALUE,ResourceSourceEnum.PERSONAL_SOURCE_VALUE, ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE}
)
public class AgentWorkspaceController {

    private final AgentWorkspaceService agentWorkspaceService;

    @PostMapping("/list")
    public List<AgentWorkspaceNodeBody> list(
            @Valid
            @RequestBody
            AgentWorkspacePathBody body,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        return agentWorkspaceService.list(body, token, deviceIdentified);
    }

    @PostMapping("/upload")
    public RestResult<Void> upload(
            @RequestParam
            String sourceOfTruth,
            @RequestParam(required = false)
            String path,
            @RequestParam("files")
            MultipartFile[] files,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        Map<String, Object> sourceOfTruthMap = SystemException.convertSupplier(
                () -> CastUtils.getObjectMapper().readValue(sourceOfTruth, CastUtils.MAP_TYPE_REFERENCE),
                ""
        );
        IdValueMetadata<String, BasicSourceOfTruthMetadata> identity = CastUtils.convertValue(
                sourceOfTruthMap,
                new TypeReference<>() {}
        );
        agentWorkspaceService.upload(identity, path, files, token, deviceIdentified);
        return RestResult.of("上传成功");
    }

    @PutMapping
    public RestResult<Void> rename(
            @Valid
            @RequestBody
            AgentWorkspaceRenameBody body,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        agentWorkspaceService.rename(body, token, deviceIdentified);
        return RestResult.of("重命名成功");
    }

    @DeleteMapping
    public RestResult<Void> delete(
            @Valid
            @RequestBody
            AgentWorkspacePathBody body,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        agentWorkspaceService.delete(body, token, deviceIdentified);
        return RestResult.of("删除成功");
    }

    @PostMapping("/download")
    public AgentWorkspaceContentBody download(
            @Valid
            @RequestBody
            AgentWorkspacePathBody body,
            @CurrentSecurityContext
            SecurityContext securityContext,
            @RequestHeader(DeviceUtils.REQUEST_DEVICE_IDENTIFIED_HEADER_NAME)
            String deviceIdentified
    ) {
        AuditAuthenticationToken token = CastUtils.cast(securityContext.getAuthentication());
        return agentWorkspaceService.download(body, token, deviceIdentified);
    }
}
