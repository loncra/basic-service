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
import io.github.loncra.basic.service.ai.server.resolver.PluginInstallResolver;
import io.github.loncra.basic.service.ai.server.service.hub.AiSkillPackageService;
import io.github.loncra.basic.service.ai.server.service.hub.AiSkillReleaseService;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class SkillPluginInstallResolver implements PluginInstallResolver {

    private final AiSkillPackageService aiSkillPackageService;

    private final AiSkillReleaseService aiSkillReleaseService;

    @Override
    public PluginTypeEnum getType() {
        return PluginTypeEnum.SKILL;
    }

    @Override
    public PluginPackageMetadata getPluginPackage(Long packageId) {
        return aiSkillPackageService.get(packageId);
    }

    @Override
    public void install(
            UserPluginInstallMetadata userInstall,
            AbstractFilesystem filesystem
    ) {
        AgentSkill agentSkill = loadAgentSkill(userInstall);
        saveAgentSkill(filesystem, agentSkill);
    }

    private AgentSkill loadAgentSkill(UserPluginInstallMetadata pluginInstall) {
        UpdatePolicyUserPluginInstallSource source = pluginInstall.obtainMetadata();
        IdValueMetadata<Long, String> loaded = aiSkillReleaseService.loadSkill(pluginInstall.getPackageId(), source.getReleaseVersion());

        Map<String, String> resources = new LinkedHashMap<>();

        loaded.getMetadata().forEach((key, value) -> resources.put(key, value.toString()));
        return SkillUtil.createFrom(loaded.getValue(), resources, SOURCE_KEY);
    }

    private void saveAgentSkill(
            AbstractFilesystem filesystem,
            AgentSkill agentSkill
    ) {

        filesystem.delete(RuntimeContext.empty(), agentSkill.getName());

        WorkspaceSkillRepository workspaceSkillRepository = new WorkspaceSkillRepository(
                filesystem,
                StringUtils.EMPTY,
                SOURCE_KEY,
                true
        );
        try (workspaceSkillRepository) {
            workspaceSkillRepository.save(List.of(agentSkill), false, RuntimeContext.empty());
        }
    }

}
