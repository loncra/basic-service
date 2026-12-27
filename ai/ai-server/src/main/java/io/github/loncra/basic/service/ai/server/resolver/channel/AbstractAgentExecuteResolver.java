package io.github.loncra.basic.service.ai.server.resolver.channel;

import io.agentscope.core.journal.ThreadJournalStore;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.model.Model;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.agentscope.harness.agent.journal.WorkspaceThreadJournalStore;
import io.agentscope.harness.agent.skill.WorkspaceSkillRepository;
import io.agentscope.harness.agent.workspace.WorkspaceConstants;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.config.AiAppConfig;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentConversationResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentRuntimeResolver;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.FilesystemAgentStateStore;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemFactory;
import io.github.loncra.basic.service.ai.server.service.ModelSettingService;
import lombok.Setter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.AntPathMatcher;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

@Setter(onMethod_ = {@Autowired})
public abstract class AbstractAgentExecuteResolver implements AgentRuntimeResolver, AgentConversationResolver {

    protected ModelSettingService modelSettingService;

    protected AiAppConfig aiAppConfig;

    protected SourceOfTruthFilesystemFactory sourceOfTruthFileSystemFactory;

    protected List<MiddlewareBase> middlewares;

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
                .threadJournalStore(getThreadJournalStore(execution))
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

    @Override
    public ThreadJournalStore getThreadJournalStore(SourceOfTruthMetadata execution) {
        AbstractFilesystem abstractFilesystem = sourceOfTruthFileSystemFactory.getPrincipalFilesystem(execution);
        return new WorkspaceThreadJournalStore(abstractFilesystem);
    }

    @Override
    public AgentStateStore getAgentStateStore(SourceOfTruthMetadata execution) {
        AbstractFilesystem abstractFilesystem = sourceOfTruthFileSystemFactory.getPrincipalFilesystem(execution);
        return new FilesystemAgentStateStore(abstractFilesystem);
    }

    @Override
    public void postCreate(AgentConversationEntity entity, SourceOfTruthMetadata execution) {
        if (AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(entity.getType())) {
            return;
        }
        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getWorkspaceDataFilesystem(execution, entity.getId(), StringUtils.EMPTY);

        filesystem.write(execution.toRuntimeContext(), WorkspaceConstants.AGENTS_MD, StringUtils.EMPTY);
        filesystem.write(execution.toRuntimeContext(), WorkspaceConstants.MEMORY_MD, StringUtils.EMPTY);
        filesystem.write(execution.toRuntimeContext(), WorkspaceConstants.TOOLS_JSON, StringUtils.EMPTY);
        filesystem.write(execution.toRuntimeContext(), String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, WorkspaceConstants.KNOWLEDGE_DIR, WorkspaceConstants.KNOWLEDGE_MD), StringUtils.EMPTY);

    }

    @Override
    public void postDelete(
            AgentConversationEntity conversation,
            SourceOfTruthMetadata execution
    ) {
        getAgentStateStore(execution).delete(
                SourceOfTruthFilesystemFactory.segment(execution.getToken().getName()),
                conversation.getId()
        );
    }
}
