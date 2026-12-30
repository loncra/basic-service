package io.github.loncra.basic.service.ai.server.resolver.channel;

import cn.hutool.core.text.AntPathMatcher;
import freemarker.template.Configuration;
import freemarker.template.Template;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.agentscope.harness.agent.filesystem.CompositeFilesystem;
import io.agentscope.harness.agent.filesystem.RoutedSandboxFilesystem;
import io.agentscope.harness.agent.filesystem.sandbox.AbstractSandboxFilesystem;
import io.agentscope.harness.agent.skill.WorkspaceSkillRepository;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.config.DockerSandboxConfig;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.SandboxTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemFactory;
import io.github.loncra.basic.service.auth.api.enumerate.TerminalTypeEnum;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.ui.freemarker.FreeMarkerTemplateUtils;

import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

@Slf4j
@Component
@RequiredArgsConstructor
public class CloudAgentExecuteResolver extends AbstractAgentExecuteResolver {

    private final Environment environment;

    @Override
    public ExecutionChannelEnum getChannel() {
        return ExecutionChannelEnum.CLOUD;
    }

    @Override
    public List<TerminalTypeEnum> getSupportTerminalTypes() {
        return List.of(TerminalTypeEnum.BROWSER, TerminalTypeEnum.CLIENT);
    }

    @Override
    public List<OwnershipEnum> getOwnerships(AuditAuthenticationToken token) {
        List<OwnershipEnum> ownerships = new LinkedList<>();
        ownerships.add(OwnershipEnum.USER);
        if (ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE.equals(token.getType())) {
            ownerships.add(OwnershipEnum.ENTERPRISE);
        }

        return ownerships;
    }

    @Override
    protected HarnessAgent definitionHarnessAgent(
            HarnessAgent.Builder builder,
            AgentExecutionMetadata execution
    ) {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put(SourceOfTruthFilesystemFactory.WORKSPACE_DIR, execution.getWorkspace());
        variables.put(SandboxTypeEnum.class.getSimpleName(), aiAppConfig.getSandboxType());
        variables.put(Environment.class.getSimpleName(), environment);

        String workspacePath = execution.getWorkspace().getMetadata().get(WORKSPACE_ROOT_METADATA_KEY).toString();

        Function<String, AbstractFilesystem> storeBackend = dir -> sourceOfTruthFileSystemFactory.getWorkspaceDataFilesystem(
                execution,
                execution.getWorkspace().getId(),
                dir
        );
        Map<String, AbstractFilesystem> routeMap = userLevelRouteMap(storeBackend);

        if (SandboxTypeEnum.DOCKER.equals(aiAppConfig.getSandboxType())) {
            //FIXME 以下流程有问题
            /*userLevelRouteMap(dir -> sourceOfTruthFileSystemFactory.getPrincipalFilesystem(execution, dir))
                    .forEach(builder::filesystemRoute);*/

            variables.put(DockerSandboxConfig.class.getSimpleName(), aiAppConfig.getDocker().getImage());

            throw new UnsupportedOperationException("不支持 [" + aiAppConfig.getSandboxType() + "] 沙箱环境");

        } else {
            AbstractFilesystem filesystem = getWorkspaceFilesystem(execution, execution.getWorkspace());
            if (filesystem instanceof AbstractSandboxFilesystem sandbox) {
                RoutedSandboxFilesystem routedSandboxFilesystem = new RoutedSandboxFilesystem(sandbox,routeMap);
                builder.abstractFilesystem(routedSandboxFilesystem);
            } else {
                CompositeFilesystem compositeFilesystem = new CompositeFilesystem(filesystem,routeMap);
                builder.abstractFilesystem(compositeFilesystem);
            }
        }

        return builder.environmentMemory(getEnvironmentMemory(execution.getWorkspace().getId(), variables))
                .workspace(workspacePath)
                .build();
    }

    private String getEnvironmentMemory(String id, Map<String, Object> variables) {
        try {
            Template template = new Template(id, aiAppConfig.getEnvironmentMemoryPrompt().getCloud(), new Configuration(Configuration.DEFAULT_INCOMPATIBLE_IMPROVEMENTS));
            return FreeMarkerTemplateUtils.processTemplateIntoString(template, variables);
        } catch (Exception e) {
            log.warn("获取环境记忆出现错误", e);
            return null;
        }
    }

    private String getWorkspaceDir(
            AgentConversationEntity workspace
    ) {
        String baseStore;
        if (OwnershipEnum.USER.equals(workspace.getOwnership())) {
            baseStore = SourceOfTruthFilesystemFactory.segment(workspace.getPrincipal());
        } else if (OwnershipEnum.ENTERPRISE.equals(workspace.getOwnership())) {
            baseStore = SourceOfTruthFilesystemFactory.segment(workspace.getTenantId());
        } else {
            throw new SystemException("不支持 [" + workspace.getOwnership() + "] 的获取工作空间目录操作");
        }
        return String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, baseStore, SourceOfTruthFilesystemFactory.getWorkspaceDir(workspace.getId()));
    }

    @Override
    public AbstractFilesystem getWorkspaceFilesystem(
            SourceOfTruthMetadata execution,
            AgentConversationEntity workspace
    ) {
        String workspacePath = workspace.getMetadata().get(WORKSPACE_ROOT_METADATA_KEY).toString();
        return sourceOfTruthFileSystemFactory.getSourceOfTruthFileSystem(execution, workspacePath);
    }

    @Override
    public void preCreate(
            AgentConversationEntity workspace,
            SourceOfTruthMetadata execution
    ) {

        if (AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(workspace.getType())) {
            return;
        }
        String path = getWorkspaceDir(workspace);
        workspace.getMetadata().put(WORKSPACE_ROOT_METADATA_KEY, path);
    }

    @Override
    public boolean isCreateDefaultIfNotExist(SourceOfTruthMetadata sourceOfTruthMetadata) {
        return OwnershipEnum.USER.equals(sourceOfTruthMetadata.getOwnership());
    }

    @Override
    protected List<AgentSkillRepository> getAgentSkillRepositories(AgentExecutionMetadata execution) {
        List<AgentSkillRepository> result = new LinkedList<>();

        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getPrincipalFilesystem(execution);
        result.add(new WorkspaceSkillRepository(filesystem, PluginTypeEnum.SKILL.getValue()));

        if (OwnershipEnum.ENTERPRISE.equals(execution.getWorkspace().getOwnership())) {
            SourceOfTruthMetadata userSourceOfTruth = CastUtils.of(execution, SourceOfTruthMetadata.class);
            userSourceOfTruth.setOwnership(OwnershipEnum.USER);
            AbstractFilesystem userDataDirFilesystem = sourceOfTruthFileSystemFactory.getPrincipalFilesystem(userSourceOfTruth);
            result.add(new WorkspaceSkillRepository(userDataDirFilesystem, PluginTypeEnum.SKILL.getValue()));
        }

        return result;
    }

}
