package io.github.loncra.basic.service.ai.server.service.agent;


import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEndEvent;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.ConfirmResult;
import io.agentscope.core.journal.ThreadJournalStore;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.ToolCallState;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.harness.agent.HarnessAgent;
import io.github.loncra.basic.service.ai.api.domain.metadata.ModelSettingMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.config.StreamConfig;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatBasicResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatRequestBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentResumeRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.ModelSettingEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractAssistantMessageContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecuteMessageMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.AgentStatusContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.CustomizeMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageRoleEnum;
import io.github.loncra.basic.service.ai.server.interceptor.AgentRuntimeInterceptor;
import io.github.loncra.basic.service.ai.server.resolver.AgentEventResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentRuntimeResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentSseStreamPublishResolver;
import io.github.loncra.basic.service.ai.server.resolver.event.AbstractAgentEventResolver;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.FilesystemAgentStateStore;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemFactory;
import io.github.loncra.basic.service.ai.server.service.ModelSettingService;
import io.github.loncra.basic.service.ai.server.utils.ReactorContextUtils;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.basic.service.commons.constants.SystemConstants;
import io.github.loncra.basic.service.commons.domain.metadata.chat.TextMessageMetadata;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.RestResult;
import io.github.loncra.framework.commons.TimeProperties;
import io.github.loncra.framework.commons.enumerate.basic.ExecuteStatus;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import io.github.loncra.framework.idempotent.annotation.Concurrent;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Slf4j
@Component
@RequiredArgsConstructor
public class AgentRuntimeService extends AgentExecuteChannelService<AgentRuntimeResolver>{

    public final static String CONCURRENT_PREFIX = "loncra:basic-service:ai:app:agent:runtime:concurrent:";

    private final AgentSseStreamPublishResolver agentSseStreamPublishResolver;

    private final List<AgentEventResolver> agentEventResolvers;

    private final List<AgentRuntimeInterceptor> agentRuntimeInterceptors;

    private final StreamConfig streamConfig;

    private final AgentConversationService agentConversationService;

    private final ModelSettingService modelSettingService;

    private ModelSettingMetadata resolveModelMetadata(Long modelId) {
        ModelSettingEntity model = Objects.requireNonNull(modelSettingService.get(modelId), "找不到 ID 为 [" + modelId + "] 的模型数据");
        return CastUtils.of(model, ModelSettingMetadata.class);
    }

    @Concurrent(
            value = CONCURRENT_PREFIX + "[#body.sourceOfTruth.channel]:[#body.conversationId]",
            condition = "[#body.conversationId != null]"
    )
    public AgentChatResponseBody chat(
            AgentChatRequestBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        SourceOfTruthMetadata execution = CastUtils.of(body.getSourceOfTruth(), SourceOfTruthMetadata.class);
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);

        getChannelResolver(execution.getChannel()).preChat(body, execution);

        AgentConversationEntity conversation;

        if (Objects.isNull(body.getConversationId())) {
            conversation = agentConversationService.getDefaultWorkspace(execution);
            SystemException.isTrue(Objects.nonNull(conversation), "默认工作空间不存在，请先打开智能体页面完成初始化");
        } else {
            conversation = Objects.requireNonNull(
                    agentConversationService.get(
                            IdValueMetadata.of(body.getConversationId(), execution),
                            execution.getToken(),
                            execution.getDeviceIdentified()
                    ),
                    "找不到 ID 为 [" + body.getConversationId() + "] 的会话内容"
            );
        }

        ModelSettingMetadata modelMetadata = resolveModelMetadata(body.getModelId());

        if (conversation.getType() != AgentConversationTypeEnum.WORKSPACE_CONVERSATION) {
            conversation = agentConversationService.createConversation(modelMetadata, body.getType(), execution, conversation);
        }

        ExecuteStatus status = ExecuteStatus.Pending;
        if (!AgentChatStatusEnum.RUNNING.equals(conversation.getStatus())
                && !AgentChatStatusEnum.REJECT_ALL.equals(conversation.getStatus())) {
            status = ExecuteStatus.Processing;
        }

        AgentMessageEntity userMessage = agentConversationService.getAgentTranscriptMessageService()
                .createUserMessage(body, status, modelMetadata, conversation);

        return doChat(userMessage, execution, conversation);
    }

    private @NonNull AgentChatResponseBody doChat(
            AgentMessageEntity userMessage,
            SourceOfTruthMetadata execution,
            AgentConversationEntity conversation
    ) {
        AgentMessageEntity assistantMessage = agentConversationService.getAgentTranscriptMessageService()
                .createAssistantMessage(userMessage);

        if (ExecuteStatus.Processing.equals(userMessage.getStatus())) {
            conversation.setStatus(AgentChatStatusEnum.RUNNING);
            userMessage.setStatus(ExecuteStatus.Success);
        }

        agentConversationService.save(conversation, execution);

        agentConversationService.getAgentTranscriptMessageService().save(execution, userMessage);
        agentConversationService.getAgentTranscriptMessageService().save(execution, assistantMessage);

        AgentExecuteMessageMetadata messageMetadata = CastUtils.of(execution, AgentExecuteMessageMetadata.class);
        messageMetadata.setAssistantMessageId(assistantMessage.getId());

        if (ExecuteStatus.Success.equals(userMessage.getStatus())) {
            agentSseStreamPublishResolver.publishStreamStart(conversation.getId(), assistantMessage.getId());
            agentSseStreamPublishResolver.sendExecuteMessage(messageMetadata, false);
        }

        AgentChatResponseBody responseBody = new AgentChatResponseBody();
        responseBody.setConversation(conversation);
        responseBody.setUserMessageId(userMessage.getId());
        responseBody.setAssistantMessageId(assistantMessage.getId());

        return responseBody;
    }

    public Flux<ServerSentEvent<String>> stream(
            String conversationId,
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            boolean loadHistory,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        SourceOfTruthMetadata metadata = CastUtils.of(sourceOfTruthMetadata, SourceOfTruthMetadata.class);
        metadata.setToken(token);
        metadata.setDeviceIdentified(deviceIdentified);

        AgentConversationEntity conversation = agentConversationService.get(conversationId, metadata);
        PrincipalDetailsConstants.equals(conversation, token);
        AgentMessageEntity assistant = agentConversationService.getAgentTranscriptMessageService()
                .getLastAssistant(conversation.getId(), metadata);
        if (Objects.isNull(assistant)) {
            return Flux.empty();
        }
        SystemException.isTrue(AgentMessageRoleEnum.ASSISTANT.equals(assistant.getRole()), "ID 为 [" + conversationId + "] 的消息记录非助手消息");

        if (AgentChatStatusEnum.COMPLETED.equals(conversation.getStatus())) {
            return Flux.fromIterable(agentSseStreamPublishResolver.getAgentMessageServerSentEvent(assistant));
        }
        return agentSseStreamPublishResolver.open(conversation, assistant, loadHistory);
    }

    public void execute(AgentExecutionMetadata execution) {
        AgentRuntimeResolver resolver = getChannelResolver(execution.getChannel());

        Flux<AbstractAssistantMessageContentMetadata> flux;
        Optional<Msg> resumeMsg = agentRuntimeInterceptors.stream()
                .map(s -> s.preExecute(execution))
                .filter(Objects::nonNull)
                .findFirst();
        if (resumeMsg.isPresent()) {
            execution.getConversation().setStatus(AgentChatStatusEnum.RUNNING);
            agentConversationService.save(execution.getConversation(), execution);
            flux = executeMessages(resolver, List.of(resumeMsg.get()), execution);
        } else {
            flux = closeWaitingExecution(execution, resolver)
                    .concatWith(ReactorContextUtils.deferContextual(executeNewUserMessage(resolver, execution)));
        }

        ReactorContextUtils.captureContext(flux, Map.of(AgentExecutionMetadata.class, execution))
                .subscribe(
                        s -> {},
                        error -> onError(error, execution)
                                .doOnNext(s -> publishStreamEvent(s, execution))
                                .subscribe()
                );
    }

    private Flux<AbstractAssistantMessageContentMetadata> closeWaitingExecution(
            AgentExecutionMetadata execution,
            AgentRuntimeResolver resolver
    ) {
        AgentMessageEntity previousAssistant = agentConversationService.getAgentTranscriptMessageService()
                .getPreviousAssistant(
                        execution.getConversation().getId(),
                        execution.getAssistantMessage().getId(),
                        execution
                );
        if (Objects.isNull(previousAssistant)) {
            return Flux.empty();
        }

        RuntimeContext context = getFullRuntimeContext(execution);
        List<Msg> closeMessages = agentRuntimeInterceptors.stream()
                .map(s -> s.rejectPreviousAssistant(execution, context, previousAssistant))
                .filter(Objects::nonNull)
                .toList();
        if (closeMessages.isEmpty()) {
            return Flux.empty();
        }

        AgentMessageEntity currentAssistant = execution.getAssistantMessage();
        execution.setAssistantMessage(previousAssistant);
        execution.setCloseWaiting(true);

        Flux<AbstractAssistantMessageContentMetadata> flux = Flux.empty();
        for (Msg closeMessage : closeMessages) {
            flux = flux.concatWith(executeMessages(resolver, List.of(closeMessage), execution));
        }
        return flux.doOnComplete(() -> restoreWaitingExecution(execution, previousAssistant, currentAssistant));
    }

    private void restoreWaitingExecution(
            AgentExecutionMetadata execution,
            AgentMessageEntity previousAssistant,
            AgentMessageEntity currentAssistant
    ) {
        agentConversationService.getAgentTranscriptMessageService().save(execution, previousAssistant);
        execution.setAssistantMessage(currentAssistant);
        execution.setCloseWaiting(false);
        execution.getConversation().setStatus(AgentChatStatusEnum.RUNNING);
        agentConversationService.save(execution.getConversation(), execution);
    }

    private Flux<AbstractAssistantMessageContentMetadata> executeNewUserMessage(
            AgentRuntimeResolver resolver,
            AgentExecutionMetadata execution
    ) {
        execution.getConversation().setStatus(AgentChatStatusEnum.RUNNING);
        agentConversationService.save(execution.getConversation(), execution);
        return executeMessages(resolver, List.of(createUserMentionMsg(execution)), execution);
    }

    private Flux<AbstractAssistantMessageContentMetadata> executeMessages(
            AgentRuntimeResolver resolver,
            List<Msg> messages,
            AgentExecutionMetadata execution
    ) {
        return Flux.using(
                () -> resolver.createHarnessAgent(execution),
                agent -> executeAgentStreamEvents(agent, messages, execution),
                HarnessAgent::close
        );
    }

    private Flux<AbstractAssistantMessageContentMetadata> executeAgentStreamEvents(
            HarnessAgent agent,
            List<Msg> messages,
            AgentExecutionMetadata execution
    ) {

        RuntimeContext context = getFullRuntimeContext(execution);
        return agent.streamEvents(messages, context)
                .concatMap(e -> ReactorContextUtils.deferContextual(convertEventToMessageContent(e, context)))
                .filter(Objects::nonNull)
                .onErrorResume(t -> ReactorContextUtils.deferContextual(onError(t, execution)))
                .doOnNext(s -> publishStreamEvent(s, execution));

    }

    public RuntimeContext getFullRuntimeContext(AgentExecutionMetadata execution) {
        RuntimeContext context = execution.toRuntimeContext();
        context.put(AgentStateStore.class, getChannelResolver(execution.getChannel()).getAgentStateStore(execution));
        context.put(ThreadJournalStore.class, getChannelResolver(execution.getChannel()).getThreadJournalStore(execution));
        return context;
    }

    private Msg createUserMentionMsg(
            AgentExecutionMetadata execution
    ) {
        /*AgentMessageEntity assistant = execution.getAssistantMessage();
        AgentConversationEntity conversation = getChannelResolver(execution.getChannel()).getAgentRecordStore(execution)
                .get(
                        assistant.getAgentConversationId()
                );
        AgentPluginInstructionContext context = new AgentPluginInstructionContext();
        context.setToolkit(agent.getToolkit());
        context.setAgent(agent);
        context.setUserMessage(userMessage);
        context.setWorkspaceId(resolveWorkspaceId(conversation));*/
        //applyPluginInstructions(context);
        /*String prompt = TextMessageMetadata.ofString(userMessage.getContent());
        if (CollectionUtils.isNotEmpty(context.getMentionSummaries())) {
            prompt = prompt + "\n\n" + String.join("\n", context.getMentionSummaries());
        }*/
        return Msg.builder()
                .role(MsgRole.USER)
                .textContent(TextMessageMetadata.ofString(execution.getUserMessage().getContent()))
                .build();
    }

    private void publishStreamEvent(
            AbstractAssistantMessageContentMetadata message,
            AgentExecutionMetadata execution
    ) {
        agentSseStreamPublishResolver.publish(execution.getConversation().getId(), message);

        if (Objects.nonNull(message.getEventSource())) {
            agentEventResolvers.stream()
                    .filter(s -> s.isSupport(message.getEventSource()))
                    .filter(s -> AbstractAgentEventResolver.class.isAssignableFrom(s.getClass()))
                    .map(s -> CastUtils.cast(s, AbstractAgentEventResolver.class))
                    .forEach(resolver -> resolverPostPublish(CastUtils.cast(resolver), message, execution));
        }
    }

    private void resolverPostPublish(
            AbstractAgentEventResolver<AbstractAssistantMessageContentMetadata> resolver,
            AbstractAssistantMessageContentMetadata message,
            AgentExecutionMetadata execution
    ) {
        boolean cleanStream = resolver.postPublish(message, execution);
        if (!cleanStream) {
            return;
        }
        TimeProperties timeProperties = streamConfig.getDelayedExecutorCleanTime();
        if (Objects.nonNull(timeProperties)) {
            Executor executor = CompletableFuture.delayedExecutor(
                    streamConfig.getDelayedExecutorCleanTime().getValue(),
                    streamConfig.getDelayedExecutorCleanTime().getUnit()
            );
            CompletableFuture.runAsync(() -> agentSseStreamPublishResolver.clean(execution.getConversation().getId(), message.getSseEventId()), executor);
        } else {
            agentSseStreamPublishResolver.clean(execution.getConversation().getId(), message.getSseEventId());
        }
    }

    private Flux<AbstractAssistantMessageContentMetadata> onCompleted(
            AgentExecutionMetadata execution
    ) {

        if (execution.isCloseWaiting()) {
            return Flux.empty();
        }

        if (!AgentChatStatusEnum.STREAM_END_STATUS.contains(execution.getConversation().getStatus())) {
            log.warn("会话 [{}] 当前未处于完成状态略过推送 STREAM_END 事件", execution.getConversation().getId());
            return Flux.empty();
        }

        CustomizeMetadata content = new CustomizeMetadata();
        content.setEventType(AgentMessageContentTypeEnum.STREAM_END);
        content.setId(execution.getConversation().getId());
        content.setAssistantMessageId(execution.getAssistantMessage().getId());
        content.getMetadata().put(SystemConstants.STATUS_TABLE_FIELD_NAME, execution.getConversation().getStatus());

        if (log.isDebugEnabled()) {
            log.debug("助手消息 [{}] 执行完成, 推送 STREAM_END 事件", execution.getConversation().getId());
        }

        return Flux.just(content);
    }

    public Flux<AbstractAssistantMessageContentMetadata> onError(
            Throwable t,
            AgentExecutionMetadata execution
    ) {
        AgentMessageEntity assistant = execution.getAssistantMessage();
        log.error("助手消息 [{}] 执行失败", assistant.getId(), t);

        CustomizeMetadata content = new CustomizeMetadata();
        content.setEventType(AgentMessageContentTypeEnum.ERROR);
        content.setId(assistant.getId());
        content.getMetadata().put(RestResult.DEFAULT_MESSAGE_NAME, t.getMessage());

        assistant.updateContent(content);
        assistant.setStatus(ExecuteStatus.Failure);
        agentConversationService.getAgentTranscriptMessageService().save(execution, assistant);

        execution.getConversation().setStatus(AgentChatStatusEnum.FAILED);
        agentConversationService.save(execution.getConversation(), execution);

        AgentStatusContentMetadata agentEndContent = new AgentStatusContentMetadata();
        agentEndContent.setId(assistant.getConversationId());
        agentEndContent.setStatus(AgentChatStatusEnum.FAILED);

        return Flux.just(agentEndContent, content).concatWith(onCompleted(execution));
    }

    private Flux<AbstractAssistantMessageContentMetadata> postStreamEvent(
            AgentExecutionMetadata execution
    ) {
        return Flux.fromIterable(agentRuntimeInterceptors)
                .concatMap(interceptor -> Flux.fromIterable(interceptor.postEventsStream(execution))
                .doOnError(e -> log.error("助手消息 [{}] 拦截器 [{}] 执行失败", execution.getAssistantMessage().getId(), interceptor.getClass().getSimpleName(), e))
                );
    }

    private Flux<AbstractAssistantMessageContentMetadata> convertEventToMessageContent(
            AgentEvent event,
            RuntimeContext context
    ) {
        AgentExecutionMetadata execution = context.get(AgentExecutionMetadata.class);
        if (log.isDebugEnabled()) {
            log.debug("助手消息 [{}] 收到事件 {}", execution.getAssistantMessage().getId(), CastUtils.convertValue(event, CastUtils.MAP_TYPE_REFERENCE));
        }

        List<AbstractAssistantMessageContentMetadata> contents = agentEventResolvers.stream()
                .filter(s -> s.isSupport(event))
                .flatMap(s -> s.process(execution, event).stream())
                .toList();
        Flux<AbstractAssistantMessageContentMetadata> flux = Flux.fromIterable(contents);
        if (AgentEndEvent.class.isAssignableFrom(event.getClass())) {
            flux = flux.concatWith(ReactorContextUtils.deferContextual(executionPendingUserMessage(execution)))
                    .concatWith(ReactorContextUtils.deferContextual(postStreamEvent(execution)))
                    .concatWith(ReactorContextUtils.deferContextual(onCompleted(execution)));
        }
        return flux;
    }

    /**
     * 执行待处理的用户消息，排队，插话等
     *
     * @param execution
     *
     * @return
     */
    private Flux<AbstractAssistantMessageContentMetadata> executionPendingUserMessage(AgentExecutionMetadata execution) {
        return Flux.empty();
    }

    public AgentChatBasicResponseBody resume(
            AgentResumeRequestBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        AgentExecuteMessageMetadata messageMetadata = CastUtils.of(body.getSourceOfTruth(), AgentExecuteMessageMetadata.class);
        messageMetadata.setAssistantMessageId(body.getAssistantMessageId());
        messageMetadata.setDeviceIdentified(deviceIdentified);
        AgentExecutionMetadata execution = Objects.requireNonNull(getAgentExecutionMetadata(messageMetadata, token), "找不到 AgentExecutionMetadata 内容");

        List<ConfirmResult> confirmResults = getResumeConfirmResults(body.getConfirmResults(), execution);

        execution.getAssistantMessage().saveUserConfirmResultMetadata(confirmResults);
        applyConfirmResults(execution.getAssistantMessage(), confirmResults);
        return createAgentBasicResponseBody(messageMetadata, execution);
    }

    @NonNull
    public AgentChatBasicResponseBody createAgentBasicResponseBody(
            AgentExecuteMessageMetadata messageMetadata,
            AgentExecutionMetadata execution
    ) {
        agentConversationService.getAgentTranscriptMessageService().save(execution, execution.getAssistantMessage());

        execution.getConversation().setStatus(AgentChatStatusEnum.RUNNING);
        agentConversationService.save(execution.getConversation(), execution);

        agentSseStreamPublishResolver.publishStreamStart(execution.getConversation().getId(), execution.getAssistantMessage().getId());
        agentSseStreamPublishResolver.sendExecuteMessage(messageMetadata, false);

        AgentChatBasicResponseBody result = new AgentChatBasicResponseBody();
        result.setAssistantMessageId(execution.getAssistantMessage().getId());
        result.setUserMessageId(execution.getUserMessage().getId());
        result.setStatus(execution.getUserMessage().getStatus());
        return result;
    }

    private List<ConfirmResult> getResumeConfirmResults(
            List<AgentResumeRequestBody.ConfirmResult> confirmResults,
            AgentExecutionMetadata execution
    ) {
        AgentState state = getChannelResolver(execution.getChannel()).getAgentStateStore(execution)
                .get(
                        SourceOfTruthFilesystemFactory.segment(execution.getToken().getName()),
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

    private void applyConfirmResults(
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

    public String interrupt(
            String conversationId,
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        SourceOfTruthMetadata execution = CastUtils.of(sourceOfTruthMetadata, SourceOfTruthMetadata.class);
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);

        AgentConversationEntity conversation = Objects.requireNonNull(
                agentConversationService.get(conversationId, execution),
                "执行 [" + conversationId + "] 的对话不存在或已结束"
            );

        PrincipalDetailsConstants.equals(conversation, token);
        SystemException.isTrue(
                !AgentChatStatusEnum.COMPLETED_STATUS.contains(conversation.getStatus()),
                "当前助手消息已结束，无法停止"
        );

        agentSseStreamPublishResolver.interrupt(conversation);

        return conversation.getId();
    }

    public AgentExecutionMetadata getAgentExecutionMetadata(
            AgentExecuteMessageMetadata message,
            AuditAuthenticationToken token
    ) {

        SourceOfTruthMetadata execution = CastUtils.of(message, SourceOfTruthMetadata.class);
        execution.setToken(token);

        AgentMessageEntity assistant = agentConversationService.getAgentTranscriptMessageService()
                .get(message.getAssistantMessageId(), execution);
        if (Objects.isNull(assistant)) {
            return null;
        }

        AgentMessageEntity userMessage = Objects.requireNonNull(
                agentConversationService.getAgentTranscriptMessageService().get(assistant.getParentId(), execution),
                "找不到 ID 为 [" + assistant.getParentId() + "] 的用户消息记录"
        );
        AgentConversationEntity conversation = Objects.requireNonNull(
                agentConversationService.get(assistant.getConversationId(), execution),
                "找不到 ID 为 [" + assistant.getConversationId() + "] 的会话内容"
        );
        if (!AgentChatStatusEnum.EXECUTE_STATUS.contains(conversation.getStatus())) {
            return null;
        }

        AgentConversationEntity workspace = Objects.requireNonNull(
                agentConversationService.get(conversation.getParentId(), execution),
                "找不到 ID 为 [" + conversation.getParentId() + "] 的工作空间内容"
        );

        AgentExecutionMetadata agentExecution = CastUtils.of(execution, AgentExecutionMetadata.class);
        agentExecution.setConversation(conversation);
        agentExecution.setUserMessage(userMessage);
        agentExecution.setAssistantMessage(assistant);
        agentExecution.setWorkspace(workspace);

        return agentExecution;
    }
}
