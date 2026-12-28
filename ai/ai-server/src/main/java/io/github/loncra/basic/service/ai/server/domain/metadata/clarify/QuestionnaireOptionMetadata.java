package io.github.loncra.basic.service.ai.server.domain.metadata.clarify;

import io.agentscope.core.tool.ToolParam;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

@Data
@NoArgsConstructor
public class QuestionnaireOptionMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = 3049586721304958672L;

    @ToolParam(name = "value", description = "Stable option value submitted back in answers.selected.")
    private String value;

    @ToolParam(name = "label", description = "Option text shown to the user.")
    private String label;

    @ToolParam(name = "description", description = "Optional extra explanation for this option.", required = false)
    private String description;

    @ToolParam(name = "disabled", description = "If true, the option is visible but cannot be selected.", required = false)
    private Boolean disabled;
}
