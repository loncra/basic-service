package io.github.loncra.basic.service.ai.server.domain.metadata.clarify;

import io.github.loncra.framework.commons.id.StringIdEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class ClarifyAskEventMetadata extends StringIdEntity {

    @Serial
    private static final long serialVersionUID = 7608760416311730326L;
    private QuestionnairePayloadMetadata payload;
}
