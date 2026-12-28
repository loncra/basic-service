package io.github.loncra.basic.service.ai.server.domain.metadata.clarify;

import io.agentscope.core.tool.ToolParam;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

@Data
@NoArgsConstructor
public class QuestionnaireQuestionMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = 2938475610293847561L;

    @ToolParam(name = "id", description = "Stable question id. Answers and skipped ids use this value.")
    private String id;

    @ToolParam(name = "title", description = "Question text shown to the user.")
    private String title;

    @ToolParam(name = "description", description = "Optional extra explanation under the title.", required = false)
    private String description;

    @ToolParam(name = "type", description = "Question type: single or multiple.")
    private String type;

    @ToolParam(
            name = "required",
            description = "Whether the user must answer. Default true. Set false to allow skipping this question.",
            required = false
    )
    private Boolean required;

    @ToolParam(
            name = "options",
            description = "Choice list. Each item needs value and label. Leave empty only when allowCustom is true.",
            required = false
    )
    private List<QuestionnaireOptionMetadata> options;

    @ToolParam(name = "minSelections", description = "Minimum selections for multiple questions. Use 0 with required=false.", required = false)
    private Integer minSelections;

    @ToolParam(name = "maxSelections", description = "Maximum selections for multiple questions.", required = false)
    private Integer maxSelections;

    @ToolParam(name = "allowCustom", description = "If true, the user may type a custom answer.", required = false)
    private Boolean allowCustom;

    @ToolParam(name = "customLabel", description = "Label for the custom answer input.", required = false)
    private String customLabel;

    @ToolParam(name = "customPlaceholder", description = "Placeholder for the custom answer input.", required = false)
    private String customPlaceholder;

    @ToolParam(name = "customMaxLength", description = "Max length of the custom answer. Default 500.", required = false)
    private Integer customMaxLength;

    @ToolParam(name = "autoAdvance", description = "Single-choice only. Auto move to next question. Default true.", required = false)
    private Boolean autoAdvance;
}
