package io.github.loncra.basic.service.ai.server.domain.metadata.clarify;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

@Data
@NoArgsConstructor
public class ClarifyEnterEventMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = -8060826570699976008L;
    private String mcpName;

    private String mcpTool;

    private Integer maxClarifyRounds;

    private Integer maxQuestionsPerAsk;
}
