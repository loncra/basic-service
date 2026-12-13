package io.github.loncra.basic.service.ai.server.service.agent;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.AgentSkillRepositoryInfo;
import io.agentscope.core.skill.repository.RuntimeContextSkillRepository;
import io.agentscope.core.skill.util.SkillUtil;
import io.github.loncra.basic.service.ai.api.domain.body.UserPluginInstallResponseBody;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.BasicPluginWorkspaceMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UpdatePolicyUserPluginInstallSource;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.plugin.AiUserPluginInstallEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.plugin.WorkspacePluginInstallEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.resolver.AgentChannelResolver;
import io.github.loncra.basic.service.ai.server.resolver.context.ThreadLocalCaptureContextResolver;
import io.github.loncra.basic.service.ai.server.service.hub.AiSkillReleaseService;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Component;

import java.util.*;


@Data
@Slf4j
@Component
public class UserPluginRuntimeContextSkillRepository implements RuntimeContextSkillRepository {

    public static final String SOURCE = "hub";

    private boolean writeable = true;

    private final AiSkillReleaseService aiSkillReleaseService;

    private final PluginInstallManager pluginInstallManager;

    @Override
    public List<AgentSkill> getAllSkills(RuntimeContext context) {

        Object agentSkills = ThreadLocalCaptureContextResolver.getContext(AgentSkill.class);
        if (Objects.nonNull(agentSkills)) {
            return CastUtils.cast(agentSkills);
        }

        AgentExecutionMetadata executionMetadata = context.get(AgentExecutionMetadata.class);
        if (Objects.isNull(executionMetadata)) {
            return List.of();
        }

        List<PluginInstallMetadata> pluginInstalls = pluginInstallManager.findAiUserPluginInstalls(executionMetadata.getToken(), PluginTypeEnum.SKILL);

        AgentChannelResolver agentChannelResolver = context.get(AgentChannelResolver.class);
        AgentConversationEntity workspace = agentChannelResolver.getAgentRecordStore().getConversation(
                executionMetadata.getToken().getName(),
                executionMetadata.getConversation().getParentId(),
                executionMetadata.getDeviceIdentified()
        );

        WorkspacePluginInstallEntity workspacePluginInstall = pluginInstallManager.getWorkspacePluginInstall(workspace, PluginTypeEnum.SKILL);
        if(Objects.nonNull(workspacePluginInstall)){
            pluginInstalls.add(workspacePluginInstall);
        }

        List<UserPluginInstallResponseBody> results = pluginInstallManager.toResults(pluginInstalls);

        // 按 packageId 分组，同一插件只保留 order 最大的安装记录（工作空间 > 企业 > 用户）
        Map<Long, UserPluginInstallResponseBody> effective = new LinkedHashMap<>();
        for (UserPluginInstallResponseBody body : results) {
            if (Objects.isNull(body.getPluginPackage())) {
                continue;
            }
            Long packageId = body.getPluginPackage().getId();
            UserPluginInstallResponseBody current = effective.get(packageId);
            if (Objects.isNull(current) || body.getOrder() > current.getOrder()) {
                effective.put(packageId, body);
            }
        }

        List<AgentSkill> result = createAgentSkill(new LinkedList<>(effective.values()), workspace);
        ThreadLocalCaptureContextResolver.setContext(AgentSkill.class, result);

        return result;

    }

    private List<AgentSkill> createAgentSkill(List<UserPluginInstallResponseBody> pluginInstalls, AgentConversationEntity workspace) {
        List<AgentSkill> result = new ArrayList<>();
        for (UserPluginInstallResponseBody body : pluginInstalls) {
            IdValueMetadata<Long, String> loaded;
            if (body.getInstall() instanceof WorkspacePluginInstallEntity workspacePluginInstallEntity && Objects.nonNull(workspace)) {
                Optional<BasicPluginWorkspaceMetadata> optional = workspacePluginInstallEntity.getWorkspaces()
                        .stream()
                        .filter(s -> s.getId().equals(workspace.getId()))
                        .findFirst();
                if (optional.isEmpty()) {
                    continue;
                }

                UpdatePolicyUserPluginInstallSource source = CastUtils.convertValue(optional.get().getMetadata(), UpdatePolicyUserPluginInstallSource.class);
                loaded = aiSkillReleaseService.loadSkill(body.getPluginPackage().getId(), source.getReleaseVersion());
                if (log.isDebugEnabled()) {
                    String workspaceName = "[" + workspace.getOwnership().getName() + "]" +workspace.getName() + "(" + workspace.getOwnership().getName() + ")";
                    log.debug("加载工作空间 {} ID 为 {} 的 skill  {} 版本内容: {}", workspaceName, body.getPluginPackage().getId(), source.getReleaseVersion(), loaded.getValue());
                }
            } else if (body.getInstall() instanceof AiUserPluginInstallEntity aiUserPluginInstallEntity) {
                UpdatePolicyUserPluginInstallSource source = aiUserPluginInstallEntity.obtainMetadata();
                loaded = aiSkillReleaseService.loadSkill(body.getPluginPackage().getId(), source.getReleaseVersion());
                if (log.isDebugEnabled()) {
                    log.debug("加载 {} ID 为 {} 的 skill  {} 版本内容: {}", body.getInstall().getScope().getName(), body.getPluginPackage().getId(), source.getReleaseVersion(), loaded.getValue());
                }
            } else {
                continue;
            }
            Map<String, String> resources = new LinkedHashMap<>();
            loaded.getMetadata().forEach((key, value) -> resources.put(key, value.toString()));
            AgentSkill agentSkill = SkillUtil.createFrom(loaded.getValue(), resources, SOURCE);
            result.add(agentSkill);
        }

        return result;
    }

    @Override
    public AgentSkill getSkill(String name) {
        if (StringUtils.isBlank(name)){
            return null;
        }
        return getAllSkills().stream()
                .filter(s -> Strings.CS.equals(s.getName(), name))
                .findFirst()
                .orElse(null);
    }

    @Override
    public List<String> getAllSkillNames() {
        List<AgentSkill> skills = getAllSkills();
        List<String> names = new ArrayList<>(skills.size());
        for (AgentSkill skill : skills) {
            names.add(skill.getName());
        }
        return names;
    }

    @Override
    public List<AgentSkill> getAllSkills() {
        Object agentSkills = ThreadLocalCaptureContextResolver.getContext(AgentSkill.class);
        if (Objects.isNull(agentSkills)) {
            return List.of();
        }
        return CastUtils.cast(agentSkills);
    }

    @Override
    public boolean save(
            List<AgentSkill> skills,
            boolean force
    ) {
        return false;
    }

    @Override
    public boolean delete(String skillName) {
        return false;
    }

    @Override
    public boolean skillExists(String skillName) {
        return Objects.nonNull(getSkill(skillName));
    }

    @Override
    public AgentSkillRepositoryInfo getRepositoryInfo() {
        return new AgentSkillRepositoryInfo(
                getSource(),
                aiSkillReleaseService.getStorePath(),
                writeable
        );
    }

    @Override
    public String getSource() {
        return SOURCE;
    }
}
