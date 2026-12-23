package io.github.loncra.basic.service.ai.server.resolver.channel;

import io.agentscope.core.event.ConfirmResult;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.ToolCallState;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.model.Model;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.agentscope.harness.agent.skill.WorkspaceSkillRepository;
import io.agentscope.harness.agent.workspace.WorkspaceConstants;
import io.github.loncra.basic.service.ai.api.domain.metadata.ModelSettingMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.config.AiAppConfig;
import io.github.loncra.basic.service.ai.server.config.ConversationConfig;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatBasicResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatRequestBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentResumeRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.ModelSettingEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecuteMessageMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageRoleEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentChannelResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentConversationStore;
import io.github.loncra.basic.service.ai.server.resolver.AgentSseStreamPublishResolver;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.FilesystemAgentConversationStore;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.FilesystemAgentStateStore;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemFactory;
import io.github.loncra.basic.service.ai.server.service.ModelSettingService;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.basic.service.commons.service.SnowflakeIdGenerateService;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.enumerate.basic.ExecuteStatus;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.IdEntity;
import io.github.loncra.framework.commons.tree.TreeUtils;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.Setter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.AntPathMatcher;

import java.util.*;
import java.util.function.Function;

@Setter(onMethod_ = {@Autowired})
public abstract class AbstractAgentChannelResolver implements AgentChannelResolver {

    protected ModelSettingService modelSettingService;

    protected AiAppConfig aiAppConfig;

    protected SourceOfTruthFilesystemFactory sourceOfTruthFileSystemFactory;

    protected List<MiddlewareBase> middlewares;

    protected AgentSseStreamPublishResolver agentSseStreamPublishResolver;

    protected SnowflakeIdGenerateService snowflakeIdGenerateService;

    protected ConversationConfig conversationConfig;

    protected ModelSettingMetadata resolveModelMetadata(Long modelId) {
        ModelSettingEntity model = Objects.requireNonNull(modelSettingService.get(modelId), "找不到 ID 为 [" + modelId + "] 的模型数据");
        return CastUtils.of(model, ModelSettingMetadata.class);
    }

    protected AgentMessageEntity buildUserMessage(
            AgentChatRequestBody body,
            ModelSettingMetadata modelMetadata,
            String conversationId,
            String principal
    ) {
        AgentMessageEntity userMessage = CastUtils.of(body, AgentMessageEntity.class);
        userMessage.setId(snowflakeIdGenerateService.generateSnowflakeId());
        userMessage.setModel(modelMetadata);
        userMessage.setRole(AgentMessageRoleEnum.USER);
        userMessage.setPrincipal(principal);
        userMessage.setStatus(AgentChatStatusEnum.READY);
        userMessage.setAgentConversationId(conversationId);
        return userMessage;
    }

    protected AgentMessageEntity buildAssistantMessage(
            AgentMessageEntity userMessage,
            String conversationId
    ) {
        AgentMessageEntity assistantMessage = CastUtils.of(userMessage, AgentMessageEntity.class, IdEntity.ID_FIELD_NAME);
        assistantMessage.setId(snowflakeIdGenerateService.generateSnowflakeId());
        assistantMessage.setRole(AgentMessageRoleEnum.ASSISTANT);
        assistantMessage.setParentId(userMessage.getId());
        assistantMessage.setContent(new LinkedList<>());
        assistantMessage.setAgentConversationId(conversationId);
        return assistantMessage;
    }

    protected AgentChatResponseBody buildResponseBody(
            AgentConversationEntity conversation,
            AgentMessageEntity userMessage,
            AgentMessageEntity assistantMessage
    ) {
        AgentChatResponseBody responseBody = new AgentChatResponseBody();
        responseBody.setConversation(conversation);
        responseBody.setUserMessageId(userMessage.getId());
        responseBody.setAssistantMessageId(assistantMessage.getId());
        return responseBody;
    }

    protected AgentConversationEntity buildBasicConversation(
            AuditAuthenticationToken token,
            OwnershipEnum ownership,
            AgentConversationTypeEnum type
    ) {
        AgentConversationEntity entity = new AgentConversationEntity();
        entity.setId(snowflakeIdGenerateService.generateSnowflakeId());
        entity.setStatus(AgentChatStatusEnum.READY);
        entity.setPrincipal(token.getName());
        entity.setTenantId(token.getName());
        if (ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE.equals(token.getType())) {
            entity.setTenantId(PrincipalDetailsConstants.getTenantId(token));
        }
        entity.setOwnership(ownership);
        entity.setType(type);
        if (type.equals(AgentConversationTypeEnum.WORKSPACE_CONVERSATION)) {
            entity.setGenerateNameStatus(ExecuteStatus.Pending);
        } else {
            entity.setGenerateNameStatus(ExecuteStatus.Success);
        }
        entity.getMetadata().put(AgentChannelResolver.WORKSPACE_KIND_METADATA_KEY, getChannel().getValue());
        return entity;
    }

    @Override
    public List<AgentConversationEntity> findConversations(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        List<AgentConversationEntity> data = doFindConversations(token, deviceIdentified).stream()
                .sorted(Comparator.comparing(AgentConversationEntity::getId).reversed())
                .toList();
        List<AgentConversationEntity> result = new LinkedList<>(data);
        if (data.stream().noneMatch(s -> AgentConversationTypeEnum.DEFAULT_WORKSPACE.equals(s.getType()))) {

            AgentConversationEntity entity = createDefaultIfNotExist(token, deviceIdentified);
            result.add(entity);
        }
        return TreeUtils.buildGenericTree(result);
    }

    @Override
    public List<AgentConversationEntity> findWorkspaces(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        List<AgentConversationEntity> data = doFindConversations(token, deviceIdentified).stream()
                .sorted(Comparator.comparing(AgentConversationEntity::getId).reversed())
                .toList();
        return data.stream()
                .filter(s -> !AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(s.getType())).toList();
    }

    protected abstract List<AgentConversationEntity> doFindConversations(
            AuditAuthenticationToken token,
            String deviceIdentified
    );

    protected AgentConversationEntity createDefaultIfNotExist(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        SourceOfTruthMetadata execution = new SourceOfTruthMetadata();
        execution.setOwnership(OwnershipEnum.USER);
        execution.setChannel(getChannel());
        execution.setDeviceIdentified(deviceIdentified);
        execution.setToken(token);

        AgentConversationEntity entity = getDefaultWorkspace(execution);

        if (Objects.isNull(entity)) {
            AgentConversationEntity body = buildBasicConversation(
                    token,
                    execution.getOwnership(),
                    AgentConversationTypeEnum.DEFAULT_WORKSPACE
            );
            body.setId(null);
            body.setName(conversationConfig.getDefaultWorkspaceName());
            body.getMetadata().putAll(body.getMetadata());

            entity = saveConversation(
                    body,
                    token,
                    deviceIdentified
            );
        }

        return entity;
    }

    public AgentConversationEntity getDefaultWorkspace(
            SourceOfTruthMetadata execution
    ) {
        return getAgentRecordStore(execution).listConversations().stream()
                .filter(item -> AgentConversationTypeEnum.DEFAULT_WORKSPACE.equals(item.getType()))
                .findFirst()
                .orElse(null);
    }

    @Override
    public AgentConversationEntity saveConversation(
            AgentConversationEntity body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        SourceOfTruthMetadata execution = new SourceOfTruthMetadata();
        execution.setChannel(getChannel());
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);
        execution.setOwnership(body.getOwnership());

        AgentConversationEntity entity;
        if (StringUtils.isEmpty(body.getId())) {
            entity = buildBasicConversation(token, body.getOwnership(), body.getType());
            entity.setName(body.getName());
            entity.getMetadata().putAll(body.getMetadata());

            preCreateConversation(entity, execution);
            getAgentRecordStore(execution).insertConversation(entity);
            postCreateConversation(entity, execution);
        } else {
            entity = getAgentRecordStore(execution).getConversation(body.getId());
            entity.setName(body.getName());
            entity.getMetadata().putAll(body.getMetadata());

            preUpdateConversation(entity, execution);
            getAgentRecordStore(execution).updateConversation(entity);
        }

        return entity;
    }

    protected void postCreateConversation(
            AgentConversationEntity entity,
            SourceOfTruthMetadata execution
    ) {
        if (AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(entity.getType())) {
            return;
        }

        AbstractFilesystem filesystem = sourceOfTruthFileSystemFactory.getWorkspaceDataFilesystem(
                execution,
                entity.getId(),
                StringUtils.EMPTY
        );
        filesystem.write(execution.toRuntimeContext(), WorkspaceConstants.AGENTS_MD, StringUtils.EMPTY);
        filesystem.write(execution.toRuntimeContext(), WorkspaceConstants.MEMORY_MD, StringUtils.EMPTY);
        filesystem.write(execution.toRuntimeContext(), WorkspaceConstants.TOOLS_JSON, StringUtils.EMPTY);
        filesystem.write(execution.toRuntimeContext(), String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, WorkspaceConstants.KNOWLEDGE_DIR, WorkspaceConstants.KNOWLEDGE_MD), StringUtils.EMPTY);
    }

    protected abstract void preCreateConversation(
            AgentConversationEntity workspace,
            SourceOfTruthMetadata execution
    );

    protected void preUpdateConversation(
            AgentConversationEntity workspace,
            SourceOfTruthMetadata execution
    ) {

    }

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

    @Override
    public AgentStateStore getAgentStateStore(SourceOfTruthMetadata execution) {
        return new FilesystemAgentStateStore(openRecords(execution));
    }

    protected List<ConfirmResult> getResumeConfirmResults(
            List<AgentResumeRequestBody.ConfirmResult> confirmResults,
            AgentExecutionMetadata execution
    ) {
        String userId = OwnershipEnum.ENTERPRISE.equals(execution.getOwnership()) ? PrincipalDetailsConstants.getTenantId(execution.getToken()) : execution.getToken().getName();
        AgentState state = getAgentStateStore(execution)
                .get(
                        SourceOfTruthFilesystemFactory.segment(userId),
                        execution.getConversation().getId(),
                        FilesystemAgentStateStore.AGENT_STATE_KEY,
                        AgentState.class
                )
                .orElseThrow(() -> new SystemException("找不到会话 [" + execution.getConversation().getId() + "] 的执行状态，无法恢复确认"));

        List<ToolUseBlock> askingToolCalls = findAskingToolCalls(state);
        SystemException.isTrue(!askingToolCalls.isEmpty(), "会话 [" + execution.getConversation().getId() + "] 没有等待确认的工具调用");

        List<ConfirmResult> results = new LinkedList<>();
        for (ToolUseBlock toolUseBlock : askingToolCalls) {
            Boolean confirm = confirmResults
                    .stream()
                    .filter(s -> s.getToolCallId().equals(toolUseBlock.getId()))
                    .findFirst()
                    .map(AgentResumeRequestBody.ConfirmResult::isConfirmed)
                .orElseThrow(() -> new SystemException("ID 为 [" + toolUseBlock.getId() + "] 的工具需要确认"));
            results.add(new ConfirmResult(confirm, toolUseBlock));
        }
        return results;
    }

    protected static void applyConfirmResults(
            AgentMessageEntity assistantMessage,
            List<ConfirmResult> confirmResults
    ) {
        for (ConfirmResult confirmResult : confirmResults) {
            assistantMessage.obtainMessageContents().stream()
                    .filter(s -> confirmResult.getToolCall().getId().equals(s.getId()))
                    .map(s -> CastUtils.cast(s, ToolCallBlockContentMetadata.class))
                    .findFirst()
                    .ifPresent(contentMetadata -> {
                        contentMetadata.setUserConfirmed(confirmResult.isConfirmed());
                        contentMetadata.setHitlStatus(confirmResult.isConfirmed() ? ToolCallState.ALLOWED : ToolCallState.FINISHED);
                        assistantMessage.updateContent(contentMetadata);
                    });
        }
    }

    private List<ToolUseBlock> findAskingToolCalls(AgentState state) {
        List<Msg> context = state.getContext();
        for (int i = context.size() - 1; i >= 0; i--) {
            Msg msg = context.get(i);
            if (!MsgRole.ASSISTANT.equals(msg.getRole())) {
                continue;
            }
            return msg.getContent().stream()
                    .filter(b -> b instanceof ToolUseBlock t && ToolCallState.ASKING.equals(t.getState()))
                    .map(ToolUseBlock.class::cast)
                    .toList();
        }
        return List.of();
    }

    @Override
    public AgentChatResponseBody chat(
            AgentChatRequestBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        SourceOfTruthMetadata execution = CastUtils.of(body.getSourceOfTruth(), SourceOfTruthMetadata.class);
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);

        AgentConversationStore agentConversationStore = getAgentRecordStore(execution);
        AgentConversationEntity conversation;

        if (Objects.isNull(body.getAgentConversationId())) {
            conversation = getDefaultWorkspace(execution);
            SystemException.isTrue(Objects.nonNull(conversation), "默认工作空间不存在，请先打开智能体页面完成初始化");
        } else {
            conversation = Objects.requireNonNull(
                    agentConversationStore.getConversation(body.getAgentConversationId()),
                "找不到 ID 为 [" + body.getAgentConversationId() + "] 的会话内容"
            );
        }

        ModelSettingMetadata modelMetadata = resolveModelMetadata(body.getModelId());

        if (conversation.getType() != AgentConversationTypeEnum.WORKSPACE_CONVERSATION) {
            String parentId = conversation.getId();
            conversation = buildBasicConversation(token, body.getSourceOfTruth().getOwnership(), AgentConversationTypeEnum.WORKSPACE_CONVERSATION);
            conversation.setParentId(parentId);
            conversation.setLastModel(modelMetadata);
            conversation.setLastChatType(body.getType());
            conversation.setGenerateNameStatus(conversationConfig.isGenerateName() ? ExecuteStatus.Pending : ExecuteStatus.Success);
            conversation.setName(StringUtils.defaultIfEmpty(conversation.getName(), conversationConfig.getNewConversation()));
            conversation.setStatus(AgentChatStatusEnum.READY);

            agentConversationStore.insertConversation(conversation);
        }

        AgentMessageEntity userMessage = buildUserMessage(body, modelMetadata, conversation.getId(), token.getName());

        AgentMessageEntity assistantMessage = buildAssistantMessage(userMessage, conversation.getId());
        agentConversationStore.saveMessage(userMessage);
        agentConversationStore.saveMessage(assistantMessage);

        AgentExecuteMessageMetadata messageMetadata = CastUtils.of(execution, AgentExecuteMessageMetadata.class);
        messageMetadata.setAssistantMessageId(assistantMessage.getId());

        agentSseStreamPublishResolver.sendExecuteMessage(messageMetadata,false);

        AgentChatResponseBody responseBody = buildResponseBody(conversation, userMessage, assistantMessage);

        agentSseStreamPublishResolver.publishStreamStart(conversation.getId(), assistantMessage.getId());

        return responseBody;
    }

    @Override
    public AgentChatBasicResponseBody resume(
            AgentResumeRequestBody body,
            AgentExecutionMetadata execution
    ) {

        List<ConfirmResult> confirmResults = getResumeConfirmResults(body.getConfirmResults(), execution);

        execution.getAssistantMessage().saveUserConfirmResultMetadata(confirmResults);
        applyConfirmResults(execution.getAssistantMessage(), confirmResults);
        getAgentRecordStore(execution).saveMessage(execution.getAssistantMessage());

        agentSseStreamPublishResolver.publishStreamStart(execution.getConversation().getId(), execution.getAssistantMessage().getId());

        AgentChatBasicResponseBody result = new AgentChatBasicResponseBody();
        result.setAssistantMessageId(execution.getAssistantMessage().getId());
        result.setUserMessageId(execution.getAssistantMessage().getParentId());

        AgentExecuteMessageMetadata messageMetadata = CastUtils.of(body.getSourceOfTruth(), AgentExecuteMessageMetadata.class);
        messageMetadata.setDeviceIdentified(execution.getDeviceIdentified());
        messageMetadata.setAssistantMessageId(body.getAssistantMessageId());
        agentSseStreamPublishResolver.sendExecuteMessage(
                messageMetadata,
                false
        );

        return result;
    }

    protected AbstractFilesystem openRecords(SourceOfTruthMetadata executionMetadata) {
        return sourceOfTruthFileSystemFactory.getPrincipalFilesystem(executionMetadata);
    }

    @Override
    public AgentConversationStore getAgentRecordStore(SourceOfTruthMetadata execution) {
        return new FilesystemAgentConversationStore(openRecords(execution));
    }
}
