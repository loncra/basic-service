package io.github.loncra.basic.service.ai.server.service.agent.clarify;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.agent.ThreadKey;
import io.agentscope.core.journal.*;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import io.agentscope.core.tool.ToolSuspendException;
import io.agentscope.core.util.JsonUtils;
import io.github.loncra.basic.service.ai.api.enumerate.AgentBlockStatusEnum;
import io.github.loncra.basic.service.ai.api.enumerate.ClarifyModeStatusEnum;
import io.github.loncra.basic.service.ai.server.config.AiAppConfig;
import io.github.loncra.basic.service.ai.server.config.ClarifyToolConfig;
import io.github.loncra.basic.service.ai.server.domain.ClarifyAskRecord;
import io.github.loncra.basic.service.ai.server.domain.ClarifyModeContextState;
import io.github.loncra.basic.service.ai.server.domain.body.agent.AgentQuestionnaireRequestBody;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.*;
import io.github.loncra.basic.service.ai.server.domain.metadata.content.ToolCallBlockContentMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageContentTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.QuestionnaireStatusEnum;
import io.github.loncra.basic.service.ai.server.service.hub.AiMcpPackageService;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.StringIdEntity;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.*;

@Component
@RequiredArgsConstructor
public class ClarifyModeManager {

    public static final String GROUP_NAME = "system_clarify";

    public static final String CLARIFY_MCP_NAME_KEY = "clarify_mcp_name";

    public static final String CLARIFY_TOOL_NAME_KEY = "clarify_tool_name";

    public static final String CLARIFY_ENTER = "clarify_enter";

    public static final String CLARIFY_ASK = "clarify_ask";

    public static final String CLARIFY_EXIT = "clarify_exit";

    private static final Duration JOURNAL_LEASE = Duration.ofMinutes(2);

    @Getter
    private final ClarifyToolConfig config;

    private final AiMcpPackageService aiMcpPackageService;

    private final AiAppConfig aiAppConfig;

    @PostConstruct
    public void registerJournalCodecs() {
        ClarifyJournalEvents.register();
    }

    public ClarifyModeContextState getOrCreateClarifyModeContextState(RuntimeContext ctx) {
        return replay(openJournal(ctx));
    }

    public ClarifyModeContextState enter(
            RuntimeContext ctx,
            String mcpName,
            String mcpTool,
            int maxClarifyRounds
    ) {
        ClarifyEnterEventMetadata payload = new ClarifyEnterEventMetadata();
        payload.setMcpName(mcpName);
        payload.setMcpTool(mcpTool);
        payload.setMaxClarifyRounds(maxClarifyRounds);
        payload.setMaxQuestionsPerAsk(config.getMaxQuestionsPerAsk());
        record(ctx, ClarifyJournalEvents.ENTER, payload);
        return getOrCreateClarifyModeContextState(ctx);
    }

    @Tool(
            name = CLARIFY_ENTER,
            description = "Enter CLARIFY mode before any gated MCP tool."
                    + "Gated tools are blocked until " + CLARIFY_EXIT + "."
                    + "After success: if info is missing, call " + CLARIFY_ASK + " with payload matching the QuestionnairePayload schema;"
                    + " if already clear, call " + CLARIFY_EXIT + " immediately and then the gated tool."
    )
    public String enterTool(
            @ToolParam(
                    name = CLARIFY_MCP_NAME_KEY,
                    description = "MCP name (MCP group id)"
            )
            String mcpName,
            @ToolParam(
                    name = CLARIFY_TOOL_NAME_KEY,
                    description = "MCP tool name (target gated tool)"
            )
            String mcpTool,
            RuntimeContext runtimeContext
    ) {
        SystemException.isTrue(Objects.nonNull(runtimeContext), "Error: runtime context unavailable.");
        if (StringUtils.isAnyBlank(mcpName, mcpTool)) {
            return "Error: " + CLARIFY_MCP_NAME_KEY + " and " + CLARIFY_TOOL_NAME_KEY + " are required.";
        }

        Optional<McpClarifyToolPolicyMetadata> optional =
                aiMcpPackageService.getMcpClientClarifyToolPolicyMetadata(mcpName, mcpTool);
        if (optional.isEmpty()) {
            return "Error: tool not found.";
        }

        McpClarifyToolPolicyMetadata metadata = optional.get();
        if (!metadata.getEnabled().toBoolean()) {
            return "Error: tool is not gated.";
        }

        ClarifyModeContextState contextState = enter(
                runtimeContext,
                mcpName,
                mcpTool,
                Objects.requireNonNullElse(metadata.getMaxClarifyRounds(), config.getMaxRounds())
        );
        return "Entered CLARIFY mode (" + contextState.getStatus().toString() + "). Gated MCP tools are still blocked."
                + " Next: if information is missing, call " + CLARIFY_ASK + " with a QuestionnairePayload"
                + " (id, revision, questions). One ask is one questionnaire and may contain 1 to "
                + contextState.getMaxQuestionsPerAsk() + " questions."
                + " If you already have enough information, call clarify_exit now (no question), then call the gated tool.";
    }

    /**
     * Exits plan mode (back to BUILD). Idempotent. Keeps {@code currentPlanFile} for reference.
     */
    public void exit(RuntimeContext ctx) {
        ClarifyModeContextState state = getOrCreateClarifyModeContextState(ctx);
        StringIdEntity payload = new StringIdEntity();
        payload.setId(state.getId());
        record(ctx, ClarifyJournalEvents.EXIT, payload);
    }

    @Tool(
            name = CLARIFY_EXIT,
            description = """
                    Leave CLARIFY mode when you have enough information (including when the request was already clear and no question was needed).
                    Gated MCP tools stay blocked until this succeeds. After success, call the gated tool in this turn.
                    """
    )
    public String exitTool(RuntimeContext runtimeContext) {
        SystemException.isTrue(Objects.nonNull(runtimeContext), "Error: runtime context unavailable.");
        ClarifyModeContextState ctx = getOrCreateClarifyModeContextState(runtimeContext);
        if (ClarifyModeStatusEnum.READY.equals(ctx.getStatus())) {
            return "Error: not in clarify mode. Call " + CLARIFY_ENTER + " first.";
        }
        exit(runtimeContext);
        return "Clarify mode finished (DONE). You may now call the gated MCP tool using the information collected." +
                "Do not ask more clarifying questions in this turn. On the user's next new request you must " + CLARIFY_ENTER + " again before gated tools.";
    }

    public void ask(RuntimeContext ctx, QuestionnairePayloadMetadata payload) {
        ClarifyModeContextState state = getOrCreateClarifyModeContextState(ctx);
        if (!ClarifyModeStatusEnum.PENDING.equals(state.getStatus())) {
            throw new IllegalStateException("Clarify ask requires PENDING status. Call clarify_enter first.");
        }
        int limit = state.getMaxClarifyRounds() > 0 ? state.getMaxClarifyRounds() : config.getMaxRounds();
        if (state.getQuestions().size() >= limit) {
            throw new IllegalStateException("Clarify ask limit reached (" + limit + "). Call clarify_exit or proceed with what you have.");
        }
        QuestionnairePayloadMetadata questionnaire = normalizePayload(payload, state.getMaxQuestionsPerAsk());
        ClarifyAskEventMetadata event = new ClarifyAskEventMetadata();
        event.setId(state.getId());
        event.setPayload(questionnaire);
        record(ctx, ClarifyJournalEvents.ASK, event);
    }

    @Tool(
            name = CLARIFY_ASK,
            description = """
                    Ask the user a questionnaire while in clarify mode.
                    Fill payload with the QuestionnairePayload schema: id, revision, questions.
                    Each question needs id, title, type=single|multiple, and options or allowCustom=true.
                    After this tool succeeds, wait. The user answers on the questionnaire card.
                    """
    )
    public String askTool(
            RuntimeContext runtimeContext,
            @ToolParam(
                    name = "payload",
                    description = "Questionnaire to show the user. Follow the nested QuestionnairePayload fields."
            )
            QuestionnairePayloadMetadata payload
    ) {
        SystemException.isTrue(Objects.nonNull(runtimeContext), "Error: runtime context unavailable.");
        try {
            ask(runtimeContext, payload);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return "Error: " + e.getMessage();
        }
        throw new ToolSuspendException("waiting for questionnaire");
    }

    public void answer(
            RuntimeContext ctx,
            String askId,
            QuestionnaireSubmissionMetadata submission
    ) {
        ClarifyModeContextState state = getOrCreateClarifyModeContextState(ctx);
        ClarifyAnswerEventMetadata payload = new ClarifyAnswerEventMetadata();
        payload.setId(state.getId());
        payload.setAskId(askId);
        payload.setSubmission(submission);
        record(ctx, ClarifyJournalEvents.ANSWER, payload);
    }

    public void skip(RuntimeContext ctx) {
        ClarifyModeContextState state = getOrCreateClarifyModeContextState(ctx);
        if (StringUtils.isBlank(state.getId())
                || ClarifyModeStatusEnum.DONE.equals(state.getStatus())
                || ClarifyModeStatusEnum.SKIP.equals(state.getStatus())
                || ClarifyModeStatusEnum.READY.equals(state.getStatus())) {
            return;
        }
        StringIdEntity payload = new StringIdEntity();
        payload.setId(state.getId());
        record(ctx, ClarifyJournalEvents.SKIP, payload);
    }

    public ClarifyAskRecord findUnanswered(ClarifyModeContextState state) {
        if (state.getQuestions() == null) {
            return null;
        }
        for (int i = state.getQuestions().size() - 1; i >= 0; i--) {
            ClarifyAskRecord record = state.getQuestions().get(i);
            if (record.getSubmission() == null) {
                return record;
            }
        }
        return null;
    }

    private QuestionnairePayloadMetadata normalizePayload(QuestionnairePayloadMetadata payload, int maxQuestionsPerAsk) {
        SystemException.isTrue(payload != null, "Error: payload is required.");
        if (StringUtils.isBlank(payload.getId())) {
            throw new IllegalArgumentException("payload.id is required.");
        }
        if (CollectionUtils.isEmpty(payload.getQuestions())) {
            throw new IllegalArgumentException("payload.questions must contain at least one question.");
        }
        int limit = maxQuestionsPerAsk > 0 ? maxQuestionsPerAsk : config.getMaxQuestionsPerAsk();
        if (payload.getQuestions().size() > limit) {
            throw new IllegalArgumentException("payload.questions exceeds maxQuestionsPerAsk (" + limit + ").");
        }
        for (QuestionnaireQuestionMetadata question : payload.getQuestions()) {
            if (question == null || StringUtils.isBlank(question.getId()) || StringUtils.isBlank(question.getTitle())) {
                throw new IllegalArgumentException("payload.questions id and title are required.");
            }
            if (StringUtils.isBlank(question.getType())) {
                throw new IllegalArgumentException("payload.questions type is required.");
            }
        }
        if (payload.getRevision() == null) {
            payload.setRevision(1);
        }
        payload.setAllowSkip(true);
        return payload;
    }

    private ClarifyModeContextState replay(ThreadJournal journal) {
        ClarifyModeContextState state = new ClarifyModeContextState();
        if (journal == null) {
            return state;
        }
        for (JournalEvent event : journal.scan(0, journal.head().seq())) {
            apply(state, event);
        }
        return state;
    }

    private void apply(ClarifyModeContextState state, JournalEvent event) {
        if (ClarifyJournalEvents.ENTER.equals(event.type())) {
            ClarifyEnterEventMetadata payload = CastUtils.convertValue(event.data(), ClarifyEnterEventMetadata.class);
            state.setStatus(ClarifyModeStatusEnum.PENDING);
            state.setId(event.eventId());
            state.setQuestions(new LinkedList<>());
            state.setMaxClarifyRounds(Objects.requireNonNullElse(payload.getMaxClarifyRounds(), config.getMaxRounds()));
            state.setMaxQuestionsPerAsk(Objects.requireNonNullElse(payload.getMaxQuestionsPerAsk(), config.getMaxQuestionsPerAsk()));
            return;
        }
        StringIdEntity identity = CastUtils.convertValue(event.data(), StringIdEntity.class);
        if (StringUtils.isBlank(state.getId())
                || identity == null
                || !state.getId().equals(identity.getId())) {
            return;
        }
        if (ClarifyJournalEvents.ASK.equals(event.type())) {
            ClarifyAskEventMetadata payload = CastUtils.convertValue(event.data(), ClarifyAskEventMetadata.class);
            ClarifyAskRecord record = new ClarifyAskRecord();
            record.setAskId(payload.getPayload().getId());
            record.setPayload(payload.getPayload());
            state.getQuestions().add(record);
            state.setStatus(ClarifyModeStatusEnum.RUNNING);
            return;
        }
        if (ClarifyJournalEvents.ANSWER.equals(event.type())) {
            ClarifyAnswerEventMetadata payload = CastUtils.convertValue(event.data(), ClarifyAnswerEventMetadata.class);
            for (ClarifyAskRecord record : state.getQuestions()) {
                if (payload.getAskId().equals(record.getAskId())) {
                    record.setSubmission(payload.getSubmission());
                }
            }
            state.setStatus(findUnanswered(state) == null ? ClarifyModeStatusEnum.PENDING : ClarifyModeStatusEnum.RUNNING);
            return;
        }
        if (ClarifyJournalEvents.SKIP.equals(event.type())) {
            state.setStatus(ClarifyModeStatusEnum.SKIP);
            return;
        }
        if (ClarifyJournalEvents.EXIT.equals(event.type())) {
            state.setStatus(ClarifyModeStatusEnum.DONE);
        }
    }

    private void record(RuntimeContext ctx, String type, Object payload) {
        InvocationRecorder recorder = InvocationRecorder.from(ctx);
        if (recorder != null) {
            recorder.recordNow(type, payload);
            return;
        }
        appendOutside(ctx, type, payload);
    }

    private void appendOutside(RuntimeContext ctx, String type, Object payload) {
        ThreadJournal journal = openJournal(ctx);
        SystemException.isTrue(journal != null, "Error: thread journal unavailable.");
        ThreadJournal.Writer writer = journal.acquire(ClarifyModeManager.class.getName(), JOURNAL_LEASE);
        try {
            ThreadJournal.Head head = journal.head();
            String json = JsonUtils.getJsonCodec().toJson(payload);
            JournalEvent event = new JournalEvent(
                    JournalEvent.SCHEMA_VERSION,
                    UUID.randomUUID().toString(),
                    head.seq() + 1,
                    System.currentTimeMillis(),
                    type,
                    ctx.getRunId(),
                    ctx.getTurnId(),
                    true,
                    json
            );
            JournalEventTypes.validate(event);
            journal.commit(writer, UUID.randomUUID().toString(), head.seq(), List.of(event));
        } finally {
            journal.release(writer);
        }
    }

    private ThreadJournal openJournal(RuntimeContext ctx) {
        ThreadJournalStore store = ctx.get(ThreadJournalStore.class);
        if (Objects.isNull(store)) {
            return null;
        }
        String sessionId = ctx.getSessionId();
        String userId = ctx.getUserId();
        String threadId = StringUtils.defaultIfBlank(ctx.getThreadId(), RuntimeContext.PRIMARY_THREAD_ID);
        return store.open(new ThreadKey(userId, aiAppConfig.getDefaultAgentName(), sessionId, threadId), ctx);
    }

    public IdValueMetadata<String, String> getGroup() {
        return config.getGroup();
    }

    public void questionnaire(
            AgentQuestionnaireRequestBody body,
            RuntimeContext context,
            AgentExecutionMetadata execution
    ) {
        ToolCallBlockContentMetadata toolCall = execution.getAssistantMessage()
                .obtainBlock(body.getToolCallId(), AgentMessageContentTypeEnum.TOOL_CALL);
        SystemException.isTrue(Objects.nonNull(toolCall) && ClarifyModeManager.CLARIFY_ASK.equals(toolCall.getName()), "当前工具不是澄清问卷");

        ClarifyModeContextState state = getOrCreateClarifyModeContextState(context);
        ClarifyAskRecord unanswered = findUnanswered(state);
        SystemException.isTrue(Objects.nonNull(unanswered), "当前没有等待作答的问卷");
        SystemException.isTrue(!AgentBlockStatusEnum.DONE.equals(toolCall.getStatus()), "当前问卷已结束");

        QuestionnaireSubmissionMetadata submission = completeSubmission(body, unanswered);
        answer(context, unanswered.getAskId(), submission);

        QuestionnaireReceiptMetadata receipt = new QuestionnaireReceiptMetadata();
        receipt.setStatus(body.isSkipped() ? QuestionnaireStatusEnum.CANCELLED : QuestionnaireStatusEnum.SUBMITTED);
        receipt.setPayload(unanswered.getPayload());
        receipt.setAnswers(submission.getAnswers());
        receipt.setSubmission(submission);

        String output = SystemException.convertSupplier(() -> CastUtils.getObjectMapper().writeValueAsString(receipt));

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

    }

    public QuestionnaireReceiptMetadata createCancelledReceipt() {
        QuestionnaireReceiptMetadata receipt = new QuestionnaireReceiptMetadata();
        receipt.setStatus(QuestionnaireStatusEnum.CANCELLED);
        receipt.setReason(config.getCancelledReason());
        return receipt;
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
}
