package io.github.loncra.basic.service.ai.server.domain.metadata.clarify;

import io.agentscope.core.tool.ToolParam;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

@Data
@NoArgsConstructor
public class QuestionnairePayloadMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = 1827364509182736450L;

    @ToolParam(name = "id", description = "Stable questionnaire id. Reuse it only when revising the same questionnaire.")
    private String id;

    @ToolParam(name = "revision", description = "Questionnaire revision. Start at 1 and increment when content changes.")
    private Integer revision;

    @ToolParam(name = "title", description = "Optional questionnaire title.", required = false)
    private String title;

    @ToolParam(name = "description", description = "Optional questionnaire intro shown above the questions.", required = false)
    private String description;

    @ToolParam(name = "questions", description = "Questions in this questionnaire. At least 1, and no more than maxQuestionsPerAsk.")
    private List<QuestionnaireQuestionMetadata> questions;

    @ToolParam(name = "submitLabel", description = "Optional submit button text.", required = false)
    private String submitLabel;

    @ToolParam(
            name = "allowSkip",
            description = "Whether the user may skip the whole questionnaire. The backend always sets this to true.",
            required = false
    )
    private Boolean allowSkip;

    @ToolParam(name = "expiresAt", description = "Optional ISO-8601 expiry time.", required = false)
    private String expiresAt;
}
