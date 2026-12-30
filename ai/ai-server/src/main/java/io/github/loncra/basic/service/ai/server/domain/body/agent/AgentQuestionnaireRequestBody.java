package io.github.loncra.basic.service.ai.server.domain.body.agent;

import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.QuestionnaireSubmissionMetadata;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class AgentQuestionnaireRequestBody implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    @Valid
    @NotNull
    private BasicSourceOfTruthMetadata sourceOfTruth;

    @NotBlank
    private String assistantMessageId;

    @NotBlank
    private String toolCallId;

    private boolean skipped;

    @Valid
    private QuestionnaireSubmissionMetadata submission;
}
