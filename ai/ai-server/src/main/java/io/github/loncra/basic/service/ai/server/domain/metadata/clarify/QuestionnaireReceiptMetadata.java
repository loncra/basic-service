package io.github.loncra.basic.service.ai.server.domain.metadata.clarify;

import io.github.loncra.basic.service.ai.server.enumerate.agent.QuestionnaireStatusEnum;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.Map;

@Data
@NoArgsConstructor
public class QuestionnaireReceiptMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = 6304958723140596873L;

    private QuestionnaireStatusEnum status;

    private QuestionnairePayloadMetadata payload;

    private Map<String, QuestionnaireAnswerMetadata> answers;

    private QuestionnaireSubmissionMetadata submission;

    private String reason;
}
