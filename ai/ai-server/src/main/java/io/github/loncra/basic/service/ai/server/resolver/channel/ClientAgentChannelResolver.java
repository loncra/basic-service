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
import io.agentscope.harness.agent.skill.runtime.ShellPathPolicy;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatBasicResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatRequestBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentResumeRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecuteMessageMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFileSystemFactory;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.rpc.ClientRpcSandboxFilesystem;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.rpc.RpcFilesystemScope;
import io.github.loncra.basic.service.auth.api.enumerate.TerminalTypeEnum;
import io.github.loncra.basic.service.message.api.domian.metadata.SocketSessionMetadata;
import io.github.loncra.basic.service.message.api.service.SocketServiceClient;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import io.github.loncra.framework.spring.web.device.DeviceUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nl.basjes.parse.useragent.UserAgent;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Component;
import org.springframework.ui.freemarker.FreeMarkerTemplateUtils;

import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

@Slf4j
@Component
@RequiredArgsConstructor
public class ClientAgentChannelResolver extends AbstractAgentChannelResolver {

    private final SocketServiceClient socketServiceClient;

    @Override
    public ExecutionChannelEnum getChannel() {
        return ExecutionChannelEnum.CLIENT;
    }

    @Override
    public List<TerminalTypeEnum> getSupportTerminalTypes() {
        return List.of(TerminalTypeEnum.CLIENT);
    }

    public SocketSessionMetadata getSession(String principal, String deviceIdentified) {
        if (StringUtils.isBlank(principal) || StringUtils.isBlank(deviceIdentified)) {
            return null;
        }

        try {
            SocketSessionMetadata session = socketServiceClient.getSocketSession(deviceIdentified);
            if (Objects.isNull(session) || !session.isOnline()) {
                return null;
            }
            if (!Strings.CI.equals(session.getPrincipal(), principal)) {
                return null;
            }
            return session;
        }
        catch (Exception e) {
            log.warn("查询客户端会话失败, deviceIdentified={}", deviceIdentified, e);
            return null;
        }
    }

    @Override
    public AgentChatResponseBody chat(
            AgentChatRequestBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        SocketSessionMetadata session = getSession(token.getName(), deviceIdentified);
        SystemException.isTrue(Objects.nonNull(session), "客户端工作空间执行需要桌面客户端在线");
        String executeShell = Objects.toString(session.getMetadata().get(SocketSessionMetadata.EXECUTE_SHELL_METADATA_NAME), null);
        SystemException.isTrue(StringUtils.isNotBlank(executeShell), "客户端 [" + deviceIdentified + "] 未上报 executeShell，无法执行客户端任务");

        return super.chat(body, token, deviceIdentified);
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
    protected void preCreateWorkspace(
            AgentConversationEntity workspace,
            BasicAgentExecutionMetadata execution
    ) {
        if (!AgentConversationTypeEnum.DEFAULT_WORKSPACE.equals(workspace.getType())) {
            return ;
        }

        SocketSessionMetadata session = getSession(execution.getToken().getName(), execution.getDeviceIdentified());
        if (Objects.isNull(session)) {
            return;
        }
        String clientHome = Objects.toString(session.getMetadata().get(SocketSessionMetadata.CLIENT_HOME_METADATA_NAME), null);
        if (StringUtils.isBlank(clientHome)) {
            return;
        }
        workspace.getMetadata().put(WORKSPACE_ROOTS_METADATA_KEY, List.of(clientHome));
    }

    @Override
    protected List<AgentSkillRepository> getAgentSkillRepositories(AgentExecutionMetadata executionMetadata) {
        List<AgentSkillRepository> result = new LinkedList<>();

        BasicAgentExecutionMetadata basicAgentExecution = CastUtils.of(executionMetadata, BasicAgentExecutionMetadata.class);
        basicAgentExecution.setChannel(ExecutionChannelEnum.CLOUD);
        AbstractFilesystem cloudUserDataFilesystem = sourceOfTruthFileSystemFactory.getUserDataDirFilesystem(basicAgentExecution);
        result.add(new WorkspaceSkillRepository(cloudUserDataFilesystem, SourceOfTruthFileSystemFactory.SKILL_DIR));

        RpcFilesystemScope workspaceScope = resolveWorkspaceScope(executionMetadata);
        ClientRpcSandboxFilesystem workspacePipe = new ClientRpcSandboxFilesystem(
                socketServiceClient,
                executionMetadata.getDeviceIdentified(),
                workspaceScope
        );
        WorkspaceSkillRepository workspaceSkillRepository = new WorkspaceSkillRepository(workspacePipe, SourceOfTruthFileSystemFactory.SKILL_DIR);
        workspaceSkillRepository.setWriteable(true);
        result.add(workspaceSkillRepository);

        return result;
    }

    @Override
    protected HarnessAgent definitionHarnessAgent(
            HarnessAgent.Builder builder,
            AgentExecutionMetadata execution
    ) {
        AbstractFilesystem workspaceFilesystem = sourceOfTruthFileSystemFactory.getWorkspaceFilesystem(execution.getToken(), execution.getDeviceIdentified(), execution.getWorkspace());
        Function<String, AbstractFilesystem> storeBackend = dir -> sourceOfTruthFileSystemFactory.getUserDataDirFilesystem(execution,  dir);
        if (workspaceFilesystem instanceof AbstractSandboxFilesystem sandboxFilesystem) {
            builder.abstractFilesystem(new RoutedSandboxFilesystem(sandboxFilesystem, userLevelRouteMap(storeBackend)));
        } else {
            builder.abstractFilesystem(new CompositeFilesystem(workspaceFilesystem, userLevelRouteMap(storeBackend)));
        }
        return builder.environmentMemory(createEnvironmentMemory(execution)).build();
    }

    @Override
    protected AbstractFilesystem openRecords(BasicAgentExecutionMetadata executionMetadata) {
        return sourceOfTruthFileSystemFactory.getUserDataDirFilesystem(executionMetadata);
    }

    private RpcFilesystemScope resolveWorkspaceScope(
            AgentExecutionMetadata execution
    ) {
        String key = Objects.toString(execution.getWorkspace().getMetadata().get(WORKSPACE_KEY_METADATA_KEY), null);
        if (AgentConversationTypeEnum.CUSTOMIZE_WORKSPACE.equals(execution.getWorkspace().getType()) && StringUtils.isNotBlank(key)) {
            return new RpcFilesystemScope.CustomWorkspace(key);
        }
        return new RpcFilesystemScope.DefaultWorkspace();
    }

    private String getEnvironmentMemory(String id, Map<String, Object> variables) {
        try {
            Template template = new Template(
                    id,
                    aiAppConfig.getEnvironmentMemoryPrompt().getClient(),
                    new Configuration(Configuration.DEFAULT_INCOMPATIBLE_IMPROVEMENTS)
            );
            return FreeMarkerTemplateUtils.processTemplateIntoString(template, variables);
        } catch (Exception e) {
            log.warn("获取环境记忆出现错误", e);
            return null;
        }
    }

    private String createEnvironmentMemory(AgentExecutionMetadata execution) {
        SocketSessionMetadata session = getSession(execution.getToken().getName(), execution.getDeviceIdentified());
        if (Objects.isNull(session)) {
            return null;
        }

        String userAgentValue = Objects.toString(session.getMetadata().get(DeviceUtils.USER_AGENT_HEADER_NAME.toLowerCase()), null);
        if (StringUtils.isBlank(userAgentValue)) {
            return null;
        }

        UserAgent userAgent = DeviceUtils.getDevice(userAgentValue);
        String operatingSystemName = userAgent.get(UserAgent.OPERATING_SYSTEM_NAME).getValue();
        if (StringUtils.isBlank(operatingSystemName)) {
            return null;
        }

        String executeShell = Objects.toString(session.getMetadata().get(SocketSessionMetadata.EXECUTE_SHELL_METADATA_NAME), null);
        if (StringUtils.isBlank(executeShell)) {
            return null;
        }

        Map<String, Object> variables = Map.of(
                UserAgent.class.getSimpleName(),userAgent,
                SocketSessionMetadata.EXECUTE_SHELL_METADATA_NAME, executeShell,
                ShellPathPolicy.class.getSimpleName(), ShellPathPolicy.SANDBOX_WORKSPACE_PREFIX,
                SourceOfTruthFileSystemFactory.WORKSPACE_DIR, execution.getWorkspace()
        );

        return getEnvironmentMemory(executeShell, variables);
    }
}
