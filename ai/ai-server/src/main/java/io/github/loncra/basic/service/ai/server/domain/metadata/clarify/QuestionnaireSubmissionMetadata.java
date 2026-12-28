package io.github.loncra.basic.service.ai.server.domain.metadata.clarify;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
public class QuestionnaireSubmissionMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = 5293847612039485762L;

    private String questionSetId;

    private Integer revision;

    private Map<String, QuestionnaireAnswerMetadata> answers = new LinkedHashMap<>();

    private List<String> skipped = new LinkedList<>();

    private String submissionId;

    private String submittedAt;
}
