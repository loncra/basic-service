package io.github.loncra.basic.service.ai.server.domain.metadata.clarify;

import io.agentscope.core.message.ToolResultState;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

@Data
@NoArgsConstructor
public class QuestionnaireResumeMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = 7415069834251607984L;

    private String toolCallId;

    private String name;

    private String output;

    private ToolResultState resultState;
}
