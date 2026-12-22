package io.github.loncra.basic.service.ai.server.domain.metadata.agent;

import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class AgentExecuteMessageMetadata extends BasicSourceOfTruthMetadata {

    @Serial
    private static final long serialVersionUID = 1L;

    private String assistantMessageId;

    private String deviceIdentified;
}
