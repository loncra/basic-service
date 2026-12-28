package io.github.loncra.basic.service.ai.server.service.agent;


import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEndEvent;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.ConfirmResult;
import io.agentscope.core.journal.ThreadJournalStore;
import io.agentscope.core.message.*;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.core.util.MessageUtils;
import io.agentscope.harness.agent.HarnessAgent;
import io.github.loncra.basic.service.ai.api.domain.metadata.ModelSettingMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.AgentBlockStatusEnum;
import io.github.loncra.basic.service.ai.server.config.AiAppConfig;
import io.github.loncra.basic.service.ai.server.config.StreamConfig;
import io.github.loncra.basic.service.ai.server.domain.ClarifyAskRecord;
import io.github.loncra.basic.service.ai.server.domain.ClarifyModeContextState;
import io.github.loncra.basic.service.ai.server.domain.body.*;
import io.github.loncra.basic.service.ai.server.domain.entity.ModelSettingEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractAssistantMessageContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecuteMessageMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.QuestionnaireReceiptMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.QuestionnaireResumeMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.QuestionnaireSubmissionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.AgentStatusContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.CustomizeMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.*;
import io.github.loncra.basic.service.ai.server.interceptor.AgentStreamEventInterceptor;
import io.github.loncra.basic.service.ai.server.resolver.AgentEventResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentRuntimeResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentSseStreamPublishResolver;
import io.github.loncra.basic.service.ai.server.resolver.event.AbstractAgentEventResolver;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.FilesystemAgentStateStore;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemFactory;
import io.github.loncra.basic.service.ai.server.service.ModelSettingService;
import io.github.loncra.basic.service.ai.server.tool.ClarifyModeManager;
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
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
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

    private final List<AgentStreamEventInterceptor> agentStreamEventInterceptors;

    private final StreamConfig streamConfig;

    private final AgentConversationService agentConversationService;

    private final ModelSettingService modelSettingService;

    private final ClarifyModeManager clarifyModeManager;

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
        QuestionnaireResumeMetadata questionnaireResult = execution.getAssistantMessage().obtainQuestionnaireResultMetadataThenRemove();
        List<ConfirmResult> resumeConfirmResults = execution.getAssistantMessage().obtainUserConfirmResultMetadataThenRemove();
        if (questionnaireResult != null && StringUtils.isNotBlank(questionnaireResult.getOutput())) {
            Msg msg = Msg.builderForRole(MsgRole.TOOL)
                    .content(createQuestionnaireToolResult(questionnaireResult))
                    .build();
            flux = Flux.using(
                    () -> resolver.createHarnessAgent(execution),
                    agent -> executeAgentStreamEvents(agent, List.of(msg), execution),
                    HarnessAgent::close
            );
        } else if (CollectionUtils.isNotEmpty(resumeConfirmResults)
                || AgentChatStatusEnum.REQUEST_STOP.equals(execution.getConversation().getStatus())) {
            List<ConfirmResult> confirmResults = CollectionUtils.isNotEmpty(resumeConfirmResults)
                    ? resumeConfirmResults
                    : execution.getAssistantMessage().obtainUserConfirmResultMetadataThenRemove();
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put(Msg.METADATA_CONFIRM_RESULTS, confirmResults);
            Msg msg = Msg.builderForRole(MsgRole.USER)
                    .metadata(metadata)
                    .build();
            flux = Flux.using(
                    () -> resolver.createHarnessAgent(execution),
                    agent -> executeAgentStreamEvents(agent, List.of(msg), execution),
                    HarnessAgent::close
            );
        } else {
            flux = closeWaitingExecution(execution, resolver)
                    .concatWith(ReactorContextUtils.deferContextual(Flux.using(
                            () -> resolver.createHarnessAgent(execution),
                            agent -> executeAgentStreamEvents(
                                    agent,
                                    List.of(createUserMentionMsg(execution)),
                                    execution
                            ),
                            HarnessAgent::close
                    )));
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
        List<ConfirmResult> confirmResults = createRejectConfirmResults(previousAssistant);
        ToolUseBlock pendingClarifyAsk = findPendingClarifyAsk(execution);
        if (CollectionUtils.isEmpty(confirmResults) && pendingClarifyAsk == null) {
            return Flux.empty();
        }

        return Flux.deferContextual(ctx -> closeWaitingStream(
                execution,
                resolver,
                previousAssistant,
                confirmResults,
                pendingClarifyAsk
        ));
    }

    private Flux<AbstractAssistantMessageContentMetadata> closeWaitingStream(
            AgentExecutionMetadata execution,
            AgentRuntimeResolver resolver,
            AgentMessageEntity previousAssistant,
            List<ConfirmResult> confirmResults,
            ToolUseBlock pendingClarifyAsk
    ) {
        AgentMessageEntity currentAssistant = execution.getAssistantMessage();
        if (previousAssistant != null) {
            execution.setAssistantMessage(previousAssistant);
        }

        Flux<AbstractAssistantMessageContentMetadata> flux = Flux.empty();
        if (CollectionUtils.isNotEmpty(confirmResults)) {
            flux = flux.concatWith(rejectWaitingConfirm(execution, resolver, confirmResults));
        }
        if (pendingClarifyAsk != null) {
            flux = flux.concatWith(cancelWaitingClarify(execution, resolver, pendingClarifyAsk));
        }
        return flux.concatWith(restoreWaitingExecution(execution, previousAssistant, currentAssistant));
    }

    private Flux<AbstractAssistantMessageContentMetadata> rejectWaitingConfirm(
            AgentExecutionMetadata execution,
            AgentRuntimeResolver resolver,
            List<ConfirmResult> confirmResults
    ) {
        execution.getConversation().setStatus(AgentChatStatusEnum.REJECT_ALL);
        agentConversationService.save(execution.getConversation(), execution);
        Msg confirmMsg = Msg.builder()
                .role(MsgRole.USER)
                .metadata(Map.of(Msg.METADATA_CONFIRM_RESULTS, confirmResults))
                .build();
        return executeMessages(resolver, List.of(confirmMsg), execution);
    }

    private Flux<AbstractAssistantMessageContentMetadata> cancelWaitingClarify(
            AgentExecutionMetadata execution,
            AgentRuntimeResolver resolver,
            ToolUseBlock pendingClarifyAsk
    ) {
        clarifyModeManager.skip(getFullRuntimeContext(execution));
        String text = SystemException.convertSupplier(() -> CastUtils.getObjectMapper().writeValueAsString(createCancelledReceipt()));
        Msg cancelMsg = Msg.builderForRole(MsgRole.TOOL)
                .content(ToolResultBlock.text(text)
                        .withIdAndName(pendingClarifyAsk.getId(), pendingClarifyAsk.getName())
                        .withState(ToolResultState.INTERRUPTED))
                .build();
        return executeMessages(resolver, List.of(cancelMsg), execution);
    }

    private Flux<AbstractAssistantMessageContentMetadata> restoreWaitingExecution(
            AgentExecutionMetadata execution,
            AgentMessageEntity previousAssistant,
            AgentMessageEntity currentAssistant
    ) {
        return Flux.defer(() -> {
            if (previousAssistant != null) {
                agentConversationService.getAgentTranscriptMessageService().save(execution, previousAssistant);
                execution.setAssistantMessage(currentAssistant);
            }
            execution.getConversation().setStatus(AgentChatStatusEnum.RUNNING);
            agentConversationService.save(execution.getConversation(), execution);
            return Flux.empty();
        });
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

    private QuestionnaireSubmissionMetadata completeSubmission(
            AgentQuestionnaireRequestBody body,
            ClarifyAskRecord unanswered
    ) {
        QuestionnaireSubmissionMetadata submission = body.getSubmission();
        if (!body.isSkipped()) {
            SystemException.isTrue(submission != null, "提交问卷时 submission 不能为空");
            return submission;
        }
        if (submission == null) {
            submission = new QuestionnaireSubmissionMetadata();
        }
        if (StringUtils.isBlank(submission.getQuestionSetId())) {
            submission.setQuestionSetId(unanswered.getAskId());
        }
        if (submission.getRevision() == null) {
            submission.setRevision(unanswered.getPayload() == null ? 1 : unanswered.getPayload().getRevision());
        }
        if (submission.getAnswers() == null) {
            submission.setAnswers(new LinkedHashMap<>());
        }
        if (submission.getSkipped() == null) {
            submission.setSkipped(new LinkedList<>());
        }
        return submission;
    }

    private QuestionnaireReceiptMetadata createCancelledReceipt() {
        QuestionnaireReceiptMetadata receipt = new QuestionnaireReceiptMetadata();
        receipt.setStatus(QuestionnaireStatusEnum.CANCELLED);
        receipt.setReason(clarifyModeManager.getConfig().getCancelledReason());
        return receipt;
    }

    private ToolUseBlock findPendingClarifyAsk(AgentExecutionMetadata execution) {
        AgentState state = getChannelResolver(execution.getChannel()).getAgentStateStore(execution)
                .get(
                        SourceOfTruthFilesystemFactory.segment(execution.getToken().getName()),
                        execution.getConversation().getId(),
                        FilesystemAgentStateStore.AGENT_STATE_KEY,
                        AgentState.class
                )
                .orElse(null);
        if (state == null) {
            return null;
        }
        return MessageUtils.extractPendingToolCalls(state.getContext(), AiAppConfig.DEFAULT_AGENT_NAME)
                .stream()
                .filter(s -> ClarifyModeManager.CLARIFY_ASK.equals(s.getName()))
                .findFirst()
                .orElse(null);
    }

    private ToolResultBlock createQuestionnaireToolResult(QuestionnaireResumeMetadata questionnaireResult) {
        return ToolResultBlock.text(questionnaireResult.getOutput())
                .withIdAndName(questionnaireResult.getToolCallId(), questionnaireResult.getName())
                .withState(Objects.requireNonNullElse(questionnaireResult.getResultState(), ToolResultState.SUCCESS));
    }

    private List<ConfirmResult> createRejectConfirmResults(
            AgentMessageEntity assistantMessage
    ) {
        if (assistantMessage == null) {
            return List.of();
        }
        return assistantMessage.obtainMessageContents()
                .stream()
                .filter(s -> AgentMessageContentTypeEnum.TOOL_CALL.getValue().equals(s.getType()))
                .map(ToolCallBlockContentMetadata.class::cast)
                .filter(s -> ToolCallState.ASKING.equals(s.getHitlStatus()) || ToolCallState.PENDING.equals(s.getHitlStatus()))
                .map(ToolCallBlockContentMetadata::toToolUseBlock)
                .map(s -> new ConfirmResult(false, s))
                .toList();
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

    private RuntimeContext getFullRuntimeContext(AgentExecutionMetadata execution) {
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
        return Flux.fromIterable(agentStreamEventInterceptors)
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

    public AgentChatBasicResponseBody questionnaire(
            AgentQuestionnaireRequestBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        AgentExecuteMessageMetadata messageMetadata = CastUtils.of(body.getSourceOfTruth(), AgentExecuteMessageMetadata.class);
        messageMetadata.setAssistantMessageId(body.getAssistantMessageId());
        messageMetadata.setDeviceIdentified(deviceIdentified);
        AgentExecutionMetadata execution = Objects.requireNonNull(getAgentExecutionMetadata(messageMetadata, token), "找不到 AgentExecutionMetadata 内容");

        ToolCallBlockContentMetadata toolCall = execution.getAssistantMessage()
                .obtainBlock(body.getToolCallId(), AgentMessageContentTypeEnum.TOOL_CALL);
        SystemException.isTrue(Objects.nonNull(toolCall) && ClarifyModeManager.CLARIFY_ASK.equals(toolCall.getName()), "当前工具不是澄清问卷");

        RuntimeContext context = getFullRuntimeContext(execution);
        ClarifyModeContextState state = clarifyModeManager.getOrCreateClarifyModeContextState(context);
        ClarifyAskRecord unanswered = clarifyModeManager.findUnanswered(state);
        SystemException.isTrue(Objects.nonNull(unanswered), "当前没有等待作答的问卷");
        SystemException.isTrue(!AgentBlockStatusEnum.DONE.equals(toolCall.getStatus()), "当前问卷已结束");

        QuestionnaireSubmissionMetadata submission = completeSubmission(body, unanswered);
        clarifyModeManager.answer(context, unanswered.getAskId(), submission);

        QuestionnaireReceiptMetadata receipt = new QuestionnaireReceiptMetadata();
        receipt.setStatus(body.isSkipped() ? QuestionnaireStatusEnum.CANCELLED : QuestionnaireStatusEnum.SUBMITTED);
        receipt.setPayload(unanswered.getPayload());
        receipt.setAnswers(submission.getAnswers());
        receipt.setSubmission(submission);

        String output = SystemException.convertSupplier(() -> CastUtils.getObjectMapper().writeValueAsString(createCancelledReceipt()));

        toolCall.setOutputText(output);
        toolCall.setStatus(AgentBlockStatusEnum.DONE);
        toolCall.setResultState(body.isSkipped() ? ToolResultState.INTERRUPTED : ToolResultState.SUCCESS);
        execution.getAssistantMessage().updateContent(toolCall);

        QuestionnaireResumeMetadata resume = new QuestionnaireResumeMetadata();
        resume.setToolCallId(toolCall.getId());
        resume.setName(toolCall.getName());
        resume.setOutput(output);
        resume.setResultState(toolCall.getResultState());
        execution.getAssistantMessage().saveQuestionnaireResultMetadata(resume);

        return createAgentBasicResponseBody(messageMetadata, execution);
    }

    @NonNull
    private AgentChatBasicResponseBody createAgentBasicResponseBody(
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
