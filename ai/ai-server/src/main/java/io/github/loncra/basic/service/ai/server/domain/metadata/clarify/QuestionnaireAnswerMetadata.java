package io.github.loncra.basic.service.ai.server.domain.metadata.clarify;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

@Data
@NoArgsConstructor
public class QuestionnaireAnswerMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = 4182736501928374651L;

    private List<String> selected;

    private String custom;
}
