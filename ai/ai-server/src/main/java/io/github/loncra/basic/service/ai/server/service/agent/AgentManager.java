package io.github.loncra.basic.service.ai.server.service.agent;


import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEndEvent;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.ConfirmResult;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.ToolCallState;
import io.agentscope.harness.agent.HarnessAgent;
import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.config.StreamConfig;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatBasicResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatRequestBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentResumeRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractAssistantMessageContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecuteMessageMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentPluginInstructionContext;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.AgentStatusContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.CustomizeMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageRoleEnum;
import io.github.loncra.basic.service.ai.server.interceptor.AgentStreamEventInterceptor;
import io.github.loncra.basic.service.ai.server.resolver.AgentChannelResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentConversationStore;
import io.github.loncra.basic.service.ai.server.resolver.AgentEventResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentSseStreamPublishResolver;
import io.github.loncra.basic.service.ai.server.resolver.event.AbstractAgentEventResolver;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemFactory;
import io.github.loncra.basic.service.ai.server.utils.ReactorContextUtils;
import io.github.loncra.basic.service.auth.api.enumerate.TerminalTypeEnum;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.basic.service.commons.constants.SystemConstants;
import io.github.loncra.basic.service.commons.domain.metadata.chat.TextMessageMetadata;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.RestResult;
import io.github.loncra.framework.commons.TimeProperties;
import io.github.loncra.framework.commons.enumerate.NameEnum;
import io.github.loncra.framework.commons.enumerate.ValueEnum;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import io.github.loncra.framework.commons.page.Page;
import io.github.loncra.framework.commons.page.PageRequest;
import io.github.loncra.framework.idempotent.annotation.Concurrent;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.util.MultiValueMap;
import reactor.core.publisher.Flux;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentManager {


    public final static String CONCURRENT_PREFIX = "loncra:basic-service:ai:app:agent:chat:concurrent:";

    private final AgentSseStreamPublishResolver agentSseStreamPublishResolver;

    private final List<AgentEventResolver> agentEventResolvers;

    private final List<AgentStreamEventInterceptor> agentStreamEventInterceptors;

    private final StreamConfig streamConfig;

    private final List<AgentChannelResolver> channelResolvers;

    public AgentChannelResolver getChannelResolver(
            ExecutionChannelEnum channel
    ) {
        Objects.requireNonNull(channel, "执行通道不能为空");
        return channelResolvers.stream()
                .filter(s -> s.getChannel().equals(channel))
                .findFirst()
                .orElseThrow(() -> new SystemException("找不到通道 [" + channel + "] 的解析器"));
    }


    public List<AgentChannelResolver> getChannelResolvers(AuditAuthenticationToken token) {
        TerminalTypeEnum terminal = NameEnum.ofEnum(TerminalTypeEnum.class, PrincipalDetailsConstants.getTerminal(token));
        return channelResolvers.stream()
                .filter(s -> s.getSupportTerminalTypes().contains(terminal))
                .toList();
    }

    @Concurrent(
            value = CONCURRENT_PREFIX + "[#body.sourceOfTruth.channel]:[#body.agentConversationId]",
            condition = "[#body.agentConversationId != null]"
    )
    public AgentChatResponseBody chat(
            AgentChatRequestBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        return getChannelResolver(body.getSourceOfTruth().getChannel()).chat(
                body,
                token,
                deviceIdentified
        );
    }

    public Flux<ServerSentEvent<String>> stream(
            String assistantMessageId,
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            boolean loadHistory,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        SourceOfTruthMetadata metadata = CastUtils.of(sourceOfTruthMetadata, SourceOfTruthMetadata.class);

        metadata.setToken(token);
        metadata.setDeviceIdentified(deviceIdentified);

        AgentMessageEntity assistant = Objects.requireNonNull(
                getChannelResolver(metadata.getChannel()).getAgentRecordStore(metadata).getMessage(assistantMessageId),
                "执行 [" + assistantMessageId + "] 不存在或已结束"
        );
        SystemException.isTrue(AgentMessageRoleEnum.ASSISTANT.equals(assistant.getRole()), "ID 为 [" + assistantMessageId + "] 的消息记录非助手消息");
        PrincipalDetailsConstants.equals(assistant, token);
        if (AgentChatStatusEnum.COMPLETED.equals(assistant.getStatus())) {
            return Flux.fromIterable(agentSseStreamPublishResolver.getAgentMessageServerSentEvent(assistant));
        }
        return agentSseStreamPublishResolver.open(assistant, loadHistory);
    }

    public List<AgentConversationEntity> findConversations(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        return getChannelResolvers(token).stream()
                .flatMap(s -> s.findConversations(token, deviceIdentified).stream())
                .toList();
    }

    public List<AgentConversationEntity> findWorkspaces(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        return getChannelResolvers(token).stream()
                .flatMap(s -> s.findWorkspaces(token, deviceIdentified).stream())
                .toList();
    }

    public String saveConversation(
            AgentConversationEntity body,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        Object channel = body.getMetadata().get(AgentChannelResolver.WORKSPACE_KIND_METADATA_KEY);
        if (channel instanceof String value) {
            channel = ValueEnum.ofEnum(ExecutionChannelEnum.class, value);
        }

        if (OwnershipEnum.ENTERPRISE.equals(body.getOwnership())) {
            SystemException.isTrue(
                    ExecutionChannelEnum.CLOUD.equals(channel),
                    "客户端通道的工作空间不能归属企业"
            );
            SystemException.isTrue(
                    PrincipalDetailsConstants.isEnterpriseOwner(token),
                    "仅企业管理员可以创建企业工作空间"
            );
        }

        AgentConversationEntity entity = getChannelResolver(CastUtils.cast(channel)).saveConversation(
                body,
                token,
                deviceIdentified
        );

        return entity.getId();
    }

    public Page<AgentMessageEntity> histories(
            PageRequest request,
            MultiValueMap<String, Object> filter,
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            String conversationId,
            boolean totalPage,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        SourceOfTruthMetadata metadata = CastUtils.of(sourceOfTruthMetadata, SourceOfTruthMetadata.class);
        metadata.setToken(token);
        metadata.setDeviceIdentified(deviceIdentified);

        AgentConversationStore agentConversationStore = getChannelResolver(metadata.getChannel()).getAgentRecordStore(metadata);
        AgentConversationEntity conversation = Objects.requireNonNull(
                agentConversationStore.getConversation(conversationId),
                "找不到 ID 为 [" + conversationId + "] 的会话内容"
        );
        PrincipalDetailsConstants.equals(conversation, token);

        return agentConversationStore.histories(
                request,
                filter,
                conversationId,
                totalPage
        );

    }

    public int positioningMessagePageNumber(
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            String conversationId,
            String messageId,
            int pageSize,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        SourceOfTruthMetadata metadata = CastUtils.of(sourceOfTruthMetadata, SourceOfTruthMetadata.class);

        metadata.setToken(token);
        metadata.setDeviceIdentified(deviceIdentified);

        return getChannelResolver(metadata.getChannel()).getAgentRecordStore(metadata)
                .positioningMessagePageNumber(
                        conversationId,
                        messageId,
                        pageSize
                );
    }

    public void execute(AgentExecutionMetadata execution) {
        AgentMessageEntity assistant = execution.getAssistantMessage();
        AgentChannelResolver resolver = getChannelResolver(execution.getChannel());

        Flux<AbstractAssistantMessageContentMetadata> flux;
        if (AgentChatStatusEnum.REQUEST_STOP.equals(assistant.getStatus())) {
            List<ConfirmResult> confirmResults = assistant.obtainUserConfirmResultMetadataThenRemove();
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put(Msg.METADATA_CONFIRM_RESULTS, confirmResults);
            Msg msg = Msg.builderForRole(MsgRole.USER)
                    .metadata(metadata)
                    .build();
            resolver.getAgentRecordStore(execution).saveAssistant(assistant);
            flux = Flux.using(
                    () -> resolver.createHarnessAgent(execution),
                    agent -> executeAgentStreamEvents(agent, List.of(msg), execution),
                    HarnessAgent::close
            );
        } else {
            AgentMessageEntity userMessage = Objects.requireNonNull(
                    execution.getUserMessage(),
                    "找不到 ID 为 [" + assistant.getParentId() + "] 的用户消息记录"
            );
            List<AgentMessageEntity> assistantMessages = resolver.getAgentRecordStore(execution)
                    .findRequestStopAssistantMessage(
                            assistant.getAgentConversationId()
                    );
            if (CollectionUtils.isNotEmpty(assistantMessages)) {
                flux = Flux.empty();
                for (AgentMessageEntity rejectAssistantMessage : assistantMessages) {
                    List<ConfirmResult> confirmResults = createRejectConfirmResults(execution, rejectAssistantMessage);
                    if (CollectionUtils.isEmpty(confirmResults)) {
                        continue;
                    }
                    Msg confirmMsg = Msg.builder()
                            .role(MsgRole.USER)
                            .metadata(Map.of(Msg.METADATA_CONFIRM_RESULTS, confirmResults))
                            .build();
                    AgentExecutionMetadata rejectExecution = rejectExecution(execution, rejectAssistantMessage);
                    Flux<AbstractAssistantMessageContentMetadata> thenMany = Flux.using(
                            () -> resolver.createHarnessAgent(rejectExecution),
                            agent -> executeAgentStreamEvents(agent, List.of(confirmMsg), rejectExecution),
                            HarnessAgent::close
                    );
                    flux = flux.thenMany(ReactorContextUtils.deferContextual(thenMany));
                }
                Flux<AbstractAssistantMessageContentMetadata> thenMany = Flux.using(
                        () -> resolver.createHarnessAgent(execution),
                        agent -> executeAgentStreamEvents(
                                agent,
                                List.of(createUserMentionMsg(agent, execution, userMessage)),
                                execution
                        ),
                        HarnessAgent::close
                );
                flux = flux.thenMany(ReactorContextUtils.deferContextual(thenMany));
            } else {
                flux = Flux.using(
                        () -> resolver.createHarnessAgent(execution),
                        agent -> executeAgentStreamEvents(
                                agent,
                                List.of(createUserMentionMsg(agent, execution, userMessage)),
                                execution
                        ),
                        HarnessAgent::close
                );
            }
        }

        ReactorContextUtils.captureContext(flux, Map.of(AgentExecutionMetadata.class, execution))
                .subscribe(
                        s -> {},
                        error -> onError(error, execution)
                                .doOnNext(s -> publishStreamEvent(s, assistant, null))
                                .subscribe()
                );
    }

    private AgentExecutionMetadata rejectExecution(
            AgentExecutionMetadata execution,
            AgentMessageEntity rejectAssistantMessage
    ) {
        AgentExecutionMetadata rejectExecution = new AgentExecutionMetadata();
        rejectExecution.setChannel(execution.getChannel());
        rejectExecution.setDeviceIdentified(execution.getDeviceIdentified());
        //rejectExecution.setClientConversationId(execution.getClientConversationId());
        rejectExecution.setConversation(execution.getConversation());
        rejectExecution.setUserMessage(resolveUserMessage(execution, rejectAssistantMessage));
        rejectExecution.setAssistantMessage(rejectAssistantMessage);
        return rejectExecution;
    }

    private AgentMessageEntity resolveUserMessage(
            AgentExecutionMetadata execution,
            AgentMessageEntity assistantMessage
    ) {
        if (Objects.equals(execution.getAssistantMessage().getParentId(), assistantMessage.getParentId())) {
            return execution.getUserMessage();
        }
        return getChannelResolver(execution.getChannel())
                .getAgentRecordStore(execution)
                .getMessage(assistantMessage.getParentId());
    }

    private List<ConfirmResult> createRejectConfirmResults(
            AgentExecutionMetadata execution,
            AgentMessageEntity assistantMessage
    ) {
        List<ConfirmResult> confirmResults = assistantMessage.obtainMessageContents()
                .stream()
                .filter(s -> AgentMessageContentTypeEnum.TOOL_CALL.getValue().equals(s.getType()))
                .map(ToolCallBlockContentMetadata.class::cast)
                .filter(s -> ToolCallState.PENDING.equals(s.getHitlStatus()))
                .map(ToolCallBlockContentMetadata::toToolUseBlock)
                .map(s -> new ConfirmResult(false, s))
                .toList();

        assistantMessage.setStatus(AgentChatStatusEnum.REJECT_ALL);
        getChannelResolver(execution.getChannel()).getAgentRecordStore(execution)
                .saveAssistant(assistantMessage);

        return confirmResults;
    }

    private Flux<AbstractAssistantMessageContentMetadata> executeAgentStreamEvents(
            HarnessAgent agent,
            List<Msg> messages,
            AgentExecutionMetadata execution
    ) {
        AgentMessageEntity assistantMessage = execution.getAssistantMessage();
        ExecutionChannelEnum channel = execution.getChannel();
        AgentChannelResolver resolver = getChannelResolver(channel);
        if (!AgentChatStatusEnum.REJECT_ALL.equals(assistantMessage.getStatus())) {
            assistantMessage.setStatus(AgentChatStatusEnum.RUNNING);
            resolver.getAgentRecordStore(execution).saveAssistant(assistantMessage);
        }
        resolver.getAgentRecordStore(execution)
                .saveConversationStatus(execution.getConversation().getId(), AgentChatStatusEnum.RUNNING);

        RuntimeContext context = execution.toRuntimeContext();
        context.put(AgentChannelResolver.class, resolver);
        return agent.streamEvents(messages, context)
                .concatMap(e -> ReactorContextUtils.deferContextual(convertEventToMessageContent(e, context)))
                .filter(Objects::nonNull)
                .onErrorResume(t -> ReactorContextUtils.deferContextual(onError(t, context.get(AgentExecutionMetadata.class))))
                .doOnNext(s -> publishStreamEvent(s, context));

    }

    private Msg createUserMentionMsg(
            HarnessAgent agent,
            AgentExecutionMetadata execution,
            AgentMessageEntity userMessage
    ) {
        AgentMessageEntity assistant = execution.getAssistantMessage();
        AgentConversationEntity conversation = getChannelResolver(execution.getChannel()).getAgentRecordStore(execution)
                .getConversation(
                        assistant.getAgentConversationId()
                );
        AgentPluginInstructionContext context = new AgentPluginInstructionContext();
        context.setToolkit(agent.getToolkit());
        context.setAgent(agent);
        context.setUserMessage(userMessage);
        context.setWorkspaceId(resolveWorkspaceId(conversation));
        //applyPluginInstructions(context);
        String prompt = TextMessageMetadata.ofString(userMessage.getContent());
        if (CollectionUtils.isNotEmpty(context.getMentionSummaries())) {
            prompt = prompt + "\n\n" + String.join("\n", context.getMentionSummaries());
        }
        return Msg.builder()
                .role(MsgRole.USER)
                .textContent(prompt)
                .build();
    }

    private String resolveWorkspaceId(AgentConversationEntity conversation) {
        if (conversation == null) {
            return null;
        }
        if (AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(conversation.getType())) {
            return conversation.getParentId();
        }
        return conversation.getId();
    }

    private void publishStreamEvent(
            AbstractAssistantMessageContentMetadata message,
            RuntimeContext context
    ) {

        AgentMessageEntity assistant = context.get(AgentExecutionMetadata.class).getAssistantMessage();
        publishStreamEvent(message, assistant, context);
    }

    private void publishStreamEvent(
            AbstractAssistantMessageContentMetadata message,
            AgentMessageEntity assistant,
            RuntimeContext context
    ) {
        agentSseStreamPublishResolver.publish(assistant.getAgentConversationId(), message);

        if (Objects.nonNull(message.getEventSource())) {
            agentEventResolvers.stream()
                    .filter(s -> s.isSupport(message.getEventSource()))
                    .filter(s -> AbstractAgentEventResolver.class.isAssignableFrom(s.getClass()))
                    .map(s -> CastUtils.cast(s, AbstractAgentEventResolver.class))
                    .forEach(resolver -> resolverPostPublish(CastUtils.cast(resolver), message, assistant, context));
        }
    }

    private void resolverPostPublish(
            AbstractAgentEventResolver<AbstractAssistantMessageContentMetadata> resolver,
            AbstractAssistantMessageContentMetadata message,
            AgentMessageEntity assistant,
            RuntimeContext context
    ) {
        boolean cleanStream = resolver.postPublish(message, assistant, context);
        if (!cleanStream) {
            return;
        }
        TimeProperties timeProperties = streamConfig.getDelayedExecutorCleanTime();
        if (Objects.nonNull(timeProperties)) {
            Executor executor = CompletableFuture.delayedExecutor(
                    streamConfig.getDelayedExecutorCleanTime().getValue(),
                    streamConfig.getDelayedExecutorCleanTime().getUnit()
            );
            CompletableFuture.runAsync(() -> agentSseStreamPublishResolver.clean(assistant.getAgentConversationId(), message.getSseEventId()), executor);
        } else {
            agentSseStreamPublishResolver.clean(assistant.getAgentConversationId(), message.getSseEventId());
        }
    }

    private Flux<AbstractAssistantMessageContentMetadata> onCompleted(
            AgentExecutionMetadata execution
    ) {
        AgentMessageEntity assistant = execution.getAssistantMessage();
        AgentConversationEntity conversation = getChannelResolver(execution.getChannel()).getAgentRecordStore(execution)
                .getConversation(assistant.getAgentConversationId());
        if (Objects.isNull(conversation) || !AgentChatStatusEnum.STREAM_END_STATUS.contains(conversation.getStatus())) {
            log.warn("会话 [{}] 当前未处于完成状态略过推送 STREAM_END 事件", assistant.getId());
            return Flux.empty();
        }

        CustomizeMetadata content = new CustomizeMetadata();
        content.setEventType(AgentMessageContentTypeEnum.STREAM_END);
        content.setId(assistant.getAgentConversationId());
        content.setAssistantMessageId(assistant.getId());
        content.getMetadata().put(SystemConstants.STATUS_TABLE_FIELD_NAME, assistant.getStatus());

        if (log.isDebugEnabled()) {
            log.debug("助手消息 [{}] 执行完成, 推送 STREAM_END 事件", assistant.getId());
        }

        return Flux.just(content);
    }

    public Flux<AbstractAssistantMessageContentMetadata> onError(
            Throwable t,
            AgentExecutionMetadata execution
    ) {
        AgentMessageEntity assistant = execution.getAssistantMessage();
        log.error("助手消息 [{}] 执行失败", assistant.getId(), t);
        AgentChannelResolver resolver = getChannelResolver(execution.getChannel());

        CustomizeMetadata content = new CustomizeMetadata();
        content.setEventType(AgentMessageContentTypeEnum.ERROR);
        content.setId(assistant.getId());
        content.getMetadata().put(RestResult.DEFAULT_MESSAGE_NAME, t.getMessage());

        assistant.updateContent(content);
        assistant.setStatus(AgentChatStatusEnum.FAILED);

        resolver.getAgentRecordStore(execution).saveAssistant(assistant);

        AgentStatusContentMetadata agentEndContent = new AgentStatusContentMetadata();
        agentEndContent.setId(assistant.getAgentConversationId());
        agentEndContent.setStatus(AgentChatStatusEnum.FAILED);

        resolver.getAgentRecordStore(execution).saveConversationStatus(execution.getConversation().getId(), AgentChatStatusEnum.FAILED);
        return Flux.just(agentEndContent, content).concatWith(onCompleted(execution));
    }

    private Flux<AbstractAssistantMessageContentMetadata> postStreamEvent(
            AgentMessageEntity assistant,
            RuntimeContext context
    ) {
        return Flux.fromIterable(agentStreamEventInterceptors)
                .concatMap(interceptor -> Flux.fromIterable(interceptor.postEventsStream(assistant, context))
                .doOnError(e -> log.error("助手消息 [{}] 拦截器 [{}] 执行失败", assistant.getId(), interceptor.getClass().getSimpleName(), e))
                );
    }

    private Flux<AbstractAssistantMessageContentMetadata> convertEventToMessageContent(
            AgentEvent event,
            RuntimeContext context
    ) {

        AgentMessageEntity assistant = context.get(AgentExecutionMetadata.class).getAssistantMessage();
        if (log.isDebugEnabled()) {
            log.debug("助手消息 [{}] 收到事件 {}", assistant.getId(), CastUtils.convertValue(event, CastUtils.MAP_TYPE_REFERENCE));
        }

        List<AbstractAssistantMessageContentMetadata> contents = agentEventResolvers.stream()
                .filter(s -> s.isSupport(event))
                .flatMap(s -> s.process(assistant, event, context).stream())
                .toList();
        Flux<AbstractAssistantMessageContentMetadata> flux = Flux.fromIterable(contents);
        if (AgentEndEvent.class.isAssignableFrom(event.getClass())) {
            flux = flux.concatWith(ReactorContextUtils.deferContextual(postStreamEvent(assistant, context)))
                    .concatWith(ReactorContextUtils.deferContextual(onCompleted(context.get(AgentExecutionMetadata.class))));
        }
        return flux;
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
        return getChannelResolver(execution.getChannel()).resume(body, execution);
    }

    public void deleteConversation(
            List<IdValueMetadata<String, BasicSourceOfTruthMetadata>> conversations,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        conversations.forEach(c -> deleteConversation(c, token, deviceIdentified));
    }

    public void deleteConversation(
            IdValueMetadata<String, BasicSourceOfTruthMetadata> metadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        SourceOfTruthMetadata execution = CastUtils.of(metadata.getValue(), SourceOfTruthMetadata.class);

        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);

        AgentConversationStore agentConversationStore = getChannelResolver(execution.getChannel()).getAgentRecordStore(execution);

        AgentConversationEntity conversation = agentConversationStore.getConversation(metadata.getId());
        PrincipalDetailsConstants.equals(conversation, token);

        agentConversationStore.deleteConversationFiles(conversation);
        agentConversationStore.listConversations().stream()
                .filter(item -> Strings.CS.equals(item.getParentId(), conversation.getId()))
                .forEach(item -> deleteConversation(IdValueMetadata.of(item.getId(), metadata.getValue()), token, deviceIdentified));


        getChannelResolver(execution.getChannel()).getAgentStateStore(execution)
                .delete(SourceOfTruthFilesystemFactory.segment(conversation.getPrincipal()), conversation.getId());

        agentSseStreamPublishResolver.remove(conversation.getId());
    }

    public String interrupt(
            String assistantMessageId,
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        SourceOfTruthMetadata execution = CastUtils.of(sourceOfTruthMetadata, SourceOfTruthMetadata.class);
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);

        AgentChannelResolver resolver = getChannelResolver(execution.getChannel());

        AgentMessageEntity assistant = Objects.requireNonNull(
                resolver.getAgentRecordStore(execution).getMessage(assistantMessageId),
                "执行 [" + assistantMessageId + "] 不存在或已结束"
        );
        PrincipalDetailsConstants.equals(assistant, token);
        SystemException.isTrue(
                !AgentChatStatusEnum.COMPLETED_STATUS.contains(assistant.getStatus()),
                "当前助手消息已结束，无法停止"
        );

        agentSseStreamPublishResolver.interrupt(assistant);

        return assistant.getAgentConversationId();
    }

    public AgentExecutionMetadata getAgentExecutionMetadata(
            AgentExecuteMessageMetadata message,
            AuditAuthenticationToken token
    ) {
        AgentChannelResolver channelResolver = getChannelResolver(message.getChannel());

        SourceOfTruthMetadata execution = CastUtils.of(message, SourceOfTruthMetadata.class);
        execution.setToken(token);

        AgentConversationStore agentConversationStore = channelResolver.getAgentRecordStore(execution);

        AgentMessageEntity assistant = agentConversationStore.getMessage(message.getAssistantMessageId());
        if (Objects.isNull(assistant)) {
            return null;
        }

        AgentMessageEntity userMessage = Objects.requireNonNull(
                agentConversationStore.getMessage(assistant.getParentId()),
                "找不到 ID 为 [" + assistant.getParentId() + "] 的用户消息记录"
        );
        AgentConversationEntity conversation = Objects.requireNonNull(
                agentConversationStore.getConversation(assistant.getAgentConversationId()),
                "找不到 ID 为 [" + assistant.getAgentConversationId() + "] 的会话内容"
        );
        AgentConversationEntity workspace = Objects.requireNonNull(
                agentConversationStore.getConversation(conversation.getParentId()),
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
