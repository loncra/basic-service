package io.github.loncra.basic.service.ai.server.service.agent.clarify;

import io.agentscope.core.journal.JournalEventCodecRegistry;
import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.ClarifyAnswerEventMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.ClarifyAskEventMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.ClarifyEnterEventMetadata;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.id.StringIdEntity;
import org.apache.commons.lang3.StringUtils;

import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

public final class ClarifyJournalEvents {

    public static final String ENTER = "loncra/clarify_enter";

    public static final String ASK = "loncra/clarify_ask";

    public static final String ANSWER = "loncra/clarify_answer";

    public static final String SKIP = "loncra/clarify_skip";

    public static final String EXIT = "loncra/clarify_exit";

    private ClarifyJournalEvents() {
    }

    public static void register() {
        JournalEventCodecRegistry registry = JournalEventCodecRegistry.defaultRegistry();
        registry.register(ENTER, codec(ClarifyJournalEvents::validateEnter));
        registry.register(ASK, codec(ClarifyJournalEvents::validateAsk));
        registry.register(ANSWER, codec(ClarifyJournalEvents::validateAnswer));
        registry.register(SKIP, codec(ClarifyJournalEvents::validateEnterEventId));
        registry.register(EXIT, codec(ClarifyJournalEvents::validateEnterEventId));
    }

    private static JournalEventCodecRegistry.Codec codec(Consumer<Map<String, Object>> validate) {
        return new JournalEventCodecRegistry.Codec(validate, (state, payload) -> {
        });
    }

    private static void validateEnter(Map<String, Object> payload) {
        ClarifyEnterEventMetadata event = CastUtils.convertValue(payload, ClarifyEnterEventMetadata.class);
        requireText(event.getMcpName(), "mcpName");
        requireText(event.getMcpTool(), "mcpTool");
        Objects.requireNonNull(event.getMaxClarifyRounds(), "maxClarifyRounds");
        Objects.requireNonNull(event.getMaxQuestionsPerAsk(), "maxQuestionsPerAsk");
    }

    private static void validateAsk(Map<String, Object> payload) {
        ClarifyAskEventMetadata event = CastUtils.convertValue(payload, ClarifyAskEventMetadata.class);
        requireText(event.getId(), "id");
        Objects.requireNonNull(event.getPayload(), "payload");
        requireText(event.getPayload().getId(), "payload.id");
    }

    private static void validateAnswer(Map<String, Object> payload) {
        ClarifyAnswerEventMetadata event = CastUtils.convertValue(payload, ClarifyAnswerEventMetadata.class);
        requireText(event.getId(), "id");
        requireText(event.getAskId(), "askId");
        Objects.requireNonNull(event.getSubmission(), "submission");
    }

    private static void validateEnterEventId(Map<String, Object> payload) {
        StringIdEntity event = CastUtils.convertValue(payload, StringIdEntity.class);
        requireText(event.getId(), "id");
    }

    private static void requireText(String value, String key) {
        if (StringUtils.isBlank(value)) {
            throw new IllegalArgumentException(key + " is required");
        }
    }
}
