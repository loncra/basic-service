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
import io.agentscope.harness.agent.workspace.WorkspaceConstants;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.config.DockerSandboxConfig;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatBasicResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentResumeRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecuteMessageMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.SandboxTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFileSystemFactory;
import io.github.loncra.basic.service.auth.api.enumerate.TerminalTypeEnum;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.ui.freemarker.FreeMarkerTemplateUtils;
import org.springframework.util.AntPathMatcher;

import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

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
    public AgentChatBasicResponseBody resume(
            AgentResumeRequestBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        AgentChatBasicResponseBody responseBody = super.resume(body, token, deviceIdentified);
        agentSseStreamPublishResolver.sendExecuteMessage(
                AgentExecuteMessageMetadata.of(getChannel(), responseBody.getAssistantMessageId(), deviceIdentified),
                false
        );
        return responseBody;
    }

    @Override
    protected HarnessAgent definitionHarnessAgent(
            HarnessAgent.Builder builder,
            AgentExecutionMetadata execution
    ) {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put(SourceOfTruthFileSystemFactory.WORKSPACE_DIR, execution.getWorkspace());
        variables.put(SandboxTypeEnum.class.getSimpleName(), aiAppConfig.getSandboxType());
        variables.put(Environment.class.getSimpleName(), environment);

        if (SandboxTypeEnum.DOCKER.equals(aiAppConfig.getSandboxType())) {
            //FIXME 以下流程有问题
            userLevelRouteMap(dir -> sourceOfTruthFileSystemFactory.getUserDataDirFilesystem(execution, dir))
                    .forEach(builder::filesystemRoute);

            variables.put(DockerSandboxConfig.class.getSimpleName(), aiAppConfig.getDocker().getImage());

        } else {
            AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getWorkspaceFilesystem(execution.getToken(), execution.getDeviceIdentified(), execution.getWorkspace());
            Map<String, AbstractFilesystem> routeMap = userLevelRouteMap(dir -> sourceOfTruthFileSystemFactory.getUserDataDirFilesystem(execution, dir));
            if (filesystem instanceof AbstractSandboxFilesystem sandbox) {
                RoutedSandboxFilesystem routedSandboxFilesystem = new RoutedSandboxFilesystem(sandbox,routeMap);
                builder.abstractFilesystem(routedSandboxFilesystem);
            } else {
                CompositeFilesystem compositeFilesystem = new CompositeFilesystem(filesystem,routeMap);
                builder.abstractFilesystem(compositeFilesystem);
            }
        }
        String workspace = sourceOfTruthFileSystemFactory.getWorkspaceDir(execution, execution.getWorkspace());
        return builder.environmentMemory(getEnvironmentMemory(execution.getWorkspace().getId(), variables))
                .workspace(workspace)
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
    protected void preCreateWorkspace(
            AgentConversationEntity workspace,
            BasicAgentExecutionMetadata execution
    ) {
        if (workspace.getMetadata().containsKey(WORKSPACE_ROOTS_METADATA_KEY)) {
            return;
        }
        String path = sourceOfTruthFileSystemFactory.getWorkspaceDir(execution, workspace);
        workspace.getMetadata().put(WORKSPACE_ROOTS_METADATA_KEY, List.of(path));

        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getSourceOfTruthFileSystem(execution, path);
        filesystem.write(execution.toRuntimeContext(this), WorkspaceConstants.AGENTS_MD, StringUtils.EMPTY);
        filesystem.write(execution.toRuntimeContext(this), WorkspaceConstants.TOOLS_JSON, StringUtils.EMPTY);
        filesystem.write(execution.toRuntimeContext(this), String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, WorkspaceConstants.KNOWLEDGE_DIR, WorkspaceConstants.KNOWLEDGE_MD), StringUtils.EMPTY);
    }

    @Override
    protected List<AgentSkillRepository> getAgentSkillRepositories(AgentExecutionMetadata execution) {
        List<AgentSkillRepository> result = new LinkedList<>();

        if (OwnershipEnum.ENTERPRISE.equals(execution.getWorkspace().getOwnership())) {
            AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getEnterpriseDataDriFilesystem(execution);
            result.add(new WorkspaceSkillRepository(filesystem, SourceOfTruthFileSystemFactory.SKILL_DIR));
        }

        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getUserDataDirFilesystem(execution);
        result.add(new WorkspaceSkillRepository(filesystem, SourceOfTruthFileSystemFactory.SKILL_DIR));

        AbstractFilesystem workspaceFilesystem = sourceOfTruthFileSystemFactory.getWorkspaceFilesystem(
                execution.getToken(),
                execution.getDeviceIdentified(),
                execution.getWorkspace()
        );
        WorkspaceSkillRepository skillRepository = new WorkspaceSkillRepository(workspaceFilesystem, SourceOfTruthFileSystemFactory.SKILL_DIR);
        skillRepository.setWriteable(true);
        result.add(skillRepository);

        return result;
    }

    @Override
    protected AbstractFilesystem openRecords(BasicAgentExecutionMetadata executionMetadata) {
        return sourceOfTruthFileSystemFactory.getUserDataDirFilesystem(executionMetadata);
    }

}
