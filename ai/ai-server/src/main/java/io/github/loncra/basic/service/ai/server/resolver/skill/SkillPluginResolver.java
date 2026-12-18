package io.github.loncra.basic.service.ai.server.resolver.skill;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.util.SkillUtil;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.agentscope.harness.agent.skill.WorkspaceSkillRepository;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UpdatePolicyUserPluginInstallSource;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.resolver.AbstractPluginResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentChannelResolver;
import io.github.loncra.basic.service.ai.server.service.hub.AiSkillPackageService;
import io.github.loncra.basic.service.ai.server.service.hub.AiSkillReleaseService;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class SkillPluginResolver extends AbstractPluginResolver {

    private final AiSkillPackageService aiSkillPackageService;

    private final AiSkillReleaseService aiSkillReleaseService;

    @Override
    public PluginTypeEnum getType() {
        return PluginTypeEnum.SKILL;
    }

    @Override
    protected void doInstall(
            AbstractFilesystem filesystem,
            UserPluginInstallMetadata pluginInstall,
            BasicAgentExecutionMetadata execution
    ) {
        UpdatePolicyUserPluginInstallSource source = pluginInstall.obtainMetadata();
        IdValueMetadata<Long, String> loaded = aiSkillReleaseService.loadSkill(pluginInstall.getPackageId(), source.getReleaseVersion());

        Map<String, String> resources = new LinkedHashMap<>();

        loaded.getMetadata().forEach((key, value) -> resources.put(key, value.toString()));
        AgentSkill agentSkill = SkillUtil.createFrom(loaded.getValue(), resources, SOURCE_KEY);

        AgentChannelResolver channelResolver = agentManager.getChannelResolver(execution.getChannel());
        RuntimeContext runtimeContext = execution.toRuntimeContext(channelResolver);

        String path = String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, getType().getValue(),agentSkill.getName());
        filesystem.delete(runtimeContext, path);

        WorkspaceSkillRepository workspaceSkillRepository = new WorkspaceSkillRepository(
                filesystem,
                getType().getValue(),
                aiSkillReleaseService.getStorePath(),
                true
        );
        try (workspaceSkillRepository) {
            workspaceSkillRepository.save(List.of(agentSkill), false, runtimeContext);
        }
    }

    @Override
    protected PluginPackageMetadata doGetPluginPackage(Long packageId) {
        return aiSkillPackageService.get(packageId);
    }
}
