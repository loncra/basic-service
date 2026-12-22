package io.github.loncra.basic.service.ai.server.resolver.channel;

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
public class CloudAgentChannelResolver extends AbstractAgentChannelResolver {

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
            AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getSourceOfTruthFileSystem(execution, workspacePath);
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

    @Override
    protected List<AgentConversationEntity> doFindConversations(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {


        SourceOfTruthMetadata execution = new SourceOfTruthMetadata();
        execution.setChannel(getChannel());
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);
        execution.setOwnership(OwnershipEnum.USER);

        List<AgentConversationEntity> result = new LinkedList<>(getAgentRecordStore(execution).listConversations());

        if (ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE.equals(token.getType())) {
            execution.setOwnership(OwnershipEnum.ENTERPRISE);
            result.addAll(getAgentRecordStore(execution).listConversations());
        }

        return result;
    }

    @Override
    protected void preCreateConversation(
            AgentConversationEntity workspace,
            SourceOfTruthMetadata execution
    ) {

        if (AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(workspace.getType())) {
            return;
        }
        String path = sourceOfTruthFileSystemFactory.getWorkspaceDir(workspace);
        workspace.getMetadata().put(WORKSPACE_ROOT_METADATA_KEY, path);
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
