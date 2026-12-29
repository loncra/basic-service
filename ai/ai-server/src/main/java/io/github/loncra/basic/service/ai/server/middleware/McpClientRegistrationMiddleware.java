package io.github.loncra.basic.service.ai.server.middleware;

import freemarker.template.Configuration;
import freemarker.template.Template;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.middleware.AgentInput;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import io.github.loncra.basic.service.ai.api.domain.body.PluginInstallWorkspaceBody;
import io.github.loncra.basic.service.ai.api.domain.body.UserPluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.body.WorkspacePluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.metadata.mcp.AbstractMcpClientTransportMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PackageTypeEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallStatusEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.config.SkillConfig;
import io.github.loncra.basic.service.ai.server.domain.NoCloseMcpClientWrapper;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.hub.AiMcpPackageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.McpSkillGenerateMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.McpClarifyToolPolicyMetadata;
import io.github.loncra.basic.service.ai.server.service.agent.UserPluginInstallManager;
import io.github.loncra.basic.service.ai.server.service.agent.clarify.ClarifyModeManager;
import io.github.loncra.basic.service.ai.server.service.hub.AiMcpPackageService;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import io.github.loncra.framework.commons.id.metadata.TypeIdNameMetadata;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Component;
import org.springframework.ui.freemarker.FreeMarkerTemplateUtils;
import reactor.core.publisher.Flux;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class McpClientRegistrationMiddleware implements MiddlewareBase {

    private final AiMcpPackageService aiMcpPackageService;

    private final UserPluginInstallManager userPluginInstallManager;

    private final ClarifyModeManager clarifyModeManager;

    private final SkillConfig skillConfig;

    @Override
    public Flux<AgentEvent> onAgent(
            Agent agent,
            RuntimeContext ctx,
            AgentInput input,
            Function<AgentInput, Flux<AgentEvent>> next
    ) {
        Toolkit toolkit = agent.getToolkit();
        for (McpClientWrapper wrapper : aiMcpPackageService.getMcpClientCache().values()) {
            if (log.isDebugEnabled()) {
                log.debug("加载 ID 为 {} 的系统默认 mcp 内容", wrapper.getName());
            }
            registerMcp(toolkit, wrapper);
        }
        AgentExecutionMetadata agentExecutionMetadata = ctx.get(AgentExecutionMetadata.class);
        AgentConversationEntity workspace = agentExecutionMetadata.getWorkspace();
        List<UserPluginInstallResponseBody> bodies = userPluginInstallManager.findRuntimeInstalls(
                agentExecutionMetadata,
                PluginTypeEnum.MCP
        );
        for (UserPluginInstallResponseBody body : bodies) {
            AiMcpPackageEntity mcpPackage = CastUtils.cast(body.getPluginPackage());
            if (Objects.nonNull(toolkit.getToolGroup(mcpPackage.getPackageKey()))) {
                continue;
            }
            NoCloseMcpClientWrapper noCloseMcpClientWrapper = getNoCloseMcpClientWrapper(body.getInstall(), workspace, mcpPackage);
            if (noCloseMcpClientWrapper == null) {
                continue;
            }

            registerMcp(toolkit, noCloseMcpClientWrapper);
        }
        return next.apply(input);
    }

    private NoCloseMcpClientWrapper getNoCloseMcpClientWrapper(
            PluginInstallMetadata install,
            AgentConversationEntity workspace,
            AiMcpPackageEntity mcpPackage
    ) {
        McpClientWrapper mcpClientWrapper;
        if (install instanceof WorkspacePluginInstallResponseBody workspacePluginInstallEntity && Objects.nonNull(workspace)) {
            Optional<PluginInstallWorkspaceBody> optional = workspacePluginInstallEntity.getWorkspaces()
                    .stream()
                    .filter(s -> s.getEnabled().toBoolean())
                    .filter(s -> PluginInstallStatusEnum.ACTIVATED.equals(s.getStatus()))
                    .filter(s -> s.getId().equals(workspace.getId()))
                    .findFirst();
            if (optional.isEmpty()) {
                return null;
            }
            mcpClientWrapper = getMcpClientWrapper(mcpPackage, optional.get().getMetadata());
            if (Objects.isNull(mcpClientWrapper)) {
                return null;
            }
            if (log.isDebugEnabled()) {
                log.debug("加载工作空间 {} ID 为 {} 的 mcp {} 内容", install.getScope().getName(), mcpPackage.getId(), mcpPackage.getPackageKey());
            }
        } else if (install instanceof UserPluginInstallMetadata userPluginInstallMetadata) {
            if (!userPluginInstallMetadata.getEnabled().toBoolean() || !PluginInstallStatusEnum.ACTIVATED.equals(userPluginInstallMetadata.getStatus())) {
                return null;
            }

            mcpClientWrapper = getMcpClientWrapper(mcpPackage, install.getMetadata());
            if (Objects.isNull(mcpClientWrapper)) {
                return null;
            }
            if (log.isDebugEnabled()) {
                log.debug("加载 {} ID 为 {} 的 mcp {} 内容", install.getScope().getName(), mcpPackage.getId(), mcpPackage.getPackageKey());
            }
        } else {
            return null;
        }
        mcpClientWrapper.initialize().block();
        return new NoCloseMcpClientWrapper(
                mcpClientWrapper,
                mcpPackage
        );
    }

    private @Nullable McpClientWrapper getMcpClientWrapper(
            AiMcpPackageEntity mcpPackage,
            Map<String, Object> sourceMap
    ) {
        AbstractMcpClientTransportMetadata metadata = mcpPackage.obtainMetadata()
                .obtainClientTransport(mcpPackage.obtainClientDefaultConfig(sourceMap));
        Optional<McpClientWrapper> mcpClientOptional = aiMcpPackageService.createMcpClientWrapper(mcpPackage.getPackageKey(), metadata);
        return mcpClientOptional.orElse(null);
    }

    private void registerMcp(
            Toolkit toolkit,
            McpClientWrapper mcpClientWrapper
    ) {
        if (alreadyRegistered(toolkit, mcpClientWrapper.getName())) {
            return;
        }

        if (mcpClientWrapper instanceof NoCloseMcpClientWrapper noClose
                && noClose.getMetadata().getDynamicActivation().toBoolean()) {
            toolkit.createToolGroup(
                    noClose.getName(),
                    getDescription(noClose),
                    false
            );
            McpClientWrapper delegate = noClose;
            if (PackageTypeEnum.HUB.equals(noClose.getMetadata().getType())) {
                delegate = noClose.getDelegate();
            }
            toolkit.registration()
                    .mcpClient(delegate)
                    .group(noClose.getName())
                    .apply();
            if (CollectionUtils.isNotEmpty(noClose.getMetadata().obtainMetadata().getClarifyPolicies()) && !alreadyRegistered(toolkit, ClarifyModeManager.GROUP_NAME)) {
                enableClarifyMode(toolkit);
            }
            return;
        }

        toolkit.registration()
                .mcpClient(mcpClientWrapper)
                .apply();
    }

    private void enableClarifyMode(Toolkit toolkit) {

        IdValueMetadata<String, String> group = clarifyModeManager.getGroup();
        if (Objects.nonNull(group)) {
            toolkit.createToolGroup(group.getId(), group.getValue(), false);
            toolkit.registration()
                    .tool(clarifyModeManager)
                    .group(group.getId())
                    .apply();
        } else {
            toolkit.registerTool(clarifyModeManager);
        }

    }

    private boolean alreadyRegistered(Toolkit toolkit, String mcpName) {
        if (Objects.nonNull(toolkit.getToolGroup(mcpName))) {
            return true;
        }
        return toolkit.getToolNames().stream()
                .anyMatch(name -> name.equals(mcpName) || name.startsWith(mcpName + "__") || name.startsWith("mcp__" + mcpName + "__"));
    }

    private String getDescription(NoCloseMcpClientWrapper wrapper) {
        try {

            Configuration configuration = new Configuration(Configuration.DEFAULT_INCOMPATIBLE_IMPROVEMENTS);

            McpSkillGenerateMetadata model = CastUtils.of(wrapper.getMetadata(), McpSkillGenerateMetadata.class);
            model.setId(wrapper.getName());
            model.setCreationTime(model.getCreationTime());
            if (CollectionUtils.isEmpty(wrapper.getLastTools())) {
                wrapper.listTools().block();
            }
            model.setTools(wrapper.getLastTools());
            if (Objects.nonNull(wrapper.getMetadata().obtainMetadata().getClarifyPolicies())) {
                List<McpClarifyToolPolicyMetadata> enabledPolicies = wrapper.getMetadata()
                        .obtainMetadata()
                        .getClarifyPolicies()
                        .stream()
                        .filter(s -> s.getEnabled().toBoolean())
                        .toList();

                if (CollectionUtils.isNotEmpty(enabledPolicies)) {
                    String toolNames = enabledPolicies.stream()
                            .map(McpClarifyToolPolicyMetadata::getToolName)
                            .collect(Collectors.joining(CastUtils.COMMA));
                    Template template = new Template(
                            ClarifyModeManager.class.getName(),
                            skillConfig.getClarification(),
                            configuration
                    );
                    Map<String, Object> var = Map.of(
                            TypeIdNameMetadata.NAME_FIELD_NAME, toolNames,
                            TypeIdNameMetadata.TYPE_FIELD_NAME ,clarifyModeManager.getGroup()
                    );
                    model.setClarification(FreeMarkerTemplateUtils.processTemplateIntoString(template, var));
                }
            }

            configuration.setSharedVariable(CastUtils.getObjectMapper().getClass().getSimpleName(), CastUtils.getObjectMapper());
            Template template = new Template(
                    wrapper.getName(),
                    skillConfig.getContentTemplate(),
                    configuration
            );

            return FreeMarkerTemplateUtils.processTemplateIntoString(template, model);
        } catch (Exception e) {
            log.warn("获取 mcp描述出错", e);
            return null;
        }
    }
}
