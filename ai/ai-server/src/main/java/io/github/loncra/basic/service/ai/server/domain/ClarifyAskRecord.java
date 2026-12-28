package io.github.loncra.basic.service.ai.server.domain;

import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.QuestionnairePayloadMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.clarify.QuestionnaireSubmissionMetadata;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

@Data
@NoArgsConstructor
public class ClarifyAskRecord implements Serializable {

    @Serial
    private static final long serialVersionUID = 7010943725747488632L;
    private String askId;

    private QuestionnairePayloadMetadata payload;

    private QuestionnaireSubmissionMetadata submission;
}
