package io.github.loncra.basic.service.ai.server.resolver.channel;

import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.model.Model;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.agentscope.harness.agent.skill.WorkspaceSkillRepository;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.config.AiAppConfig;
import io.github.loncra.basic.service.ai.server.config.ConversationConfig;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentRuntimeResolver;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.FilesystemAgentStateStore;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemFactory;
import io.github.loncra.basic.service.ai.server.service.ModelSettingService;
import lombok.Setter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

@Setter(onMethod_ = {@Autowired})
public abstract class AbstractAgentRuntimeResolver implements AgentRuntimeResolver {

    protected ModelSettingService modelSettingService;

    protected AiAppConfig aiAppConfig;

    protected SourceOfTruthFilesystemFactory sourceOfTruthFileSystemFactory;

    protected List<MiddlewareBase> middlewares;

    @Deprecated
    protected ConversationConfig conversationConfig;

    @Override
    public HarnessAgent createHarnessAgent(AgentExecutionMetadata execution) {

        Model model = modelSettingService.getModel(
                execution.getAssistantMessage().getModel(),
                execution.getUserMessage().getMetadata()
        );

        AbstractFilesystem workspaceFilesystem = sourceOfTruthFileSystemFactory.getWorkspaceDataFilesystem(
                execution,
                execution.getWorkspace().getId(),
                StringUtils.EMPTY
        );
        WorkspaceSkillRepository skillRepository = new WorkspaceSkillRepository(workspaceFilesystem, PluginTypeEnum.SKILL.getValue());
        skillRepository.setWriteable(true);

        HarnessAgent.Builder builder = HarnessAgent.builder()
                .name(AiAppConfig.DEFAULT_AGENT_NAME)
                .sysPrompt(aiAppConfig.getSystemPrompt())
                .model(model)
                .disableWebTools()
                .enableMetaTool(true)
                .disableDefaultWorkspaceSkills()
                .stateStore(getAgentStateStore(execution))
                .compaction(aiAppConfig.toCompactionConfig())
                .skillRepositories(getAgentSkillRepositories(execution))
                .skillRepository(skillRepository)
                .middlewares(middlewares);
        AgentMessageEntity assistant = execution.getAssistantMessage();

        if (!AgentChatTypeEnum.ASK.equals(assistant.getType())) {
            builder.enablePlanMode();
        }

        return definitionHarnessAgent(builder, execution);
    }

    protected abstract List<AgentSkillRepository> getAgentSkillRepositories(AgentExecutionMetadata execution);

    protected abstract HarnessAgent definitionHarnessAgent(
            HarnessAgent.Builder builder,
            AgentExecutionMetadata execution
    );

    protected Map<String, AbstractFilesystem> userLevelRouteMap(Function<String, AbstractFilesystem> storeBackend) {
        Map<String, AbstractFilesystem> routes = new LinkedHashMap<>();
        for (SourceOfTruthFilesystemFactory.UserLevelRoute route : SourceOfTruthFilesystemFactory.USER_LEVEL_ROUTES) {
            routes.put(route.prefix(), storeBackend.apply(route.dir()));
        }
        return routes;
    }

    public AgentStateStore getAgentStateStore(SourceOfTruthMetadata execution) {
        AbstractFilesystem abstractFilesystem = sourceOfTruthFileSystemFactory.getPrincipalFilesystem(execution);
        return new FilesystemAgentStateStore(abstractFilesystem);
    }
}
