package io.github.loncra.basic.service.ai.server.domain.body.agent.chat;

import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.AgentChatMetadata;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class AgentChatRequestBody extends AgentChatMetadata {

    @Serial
    private static final long serialVersionUID = -4323774459567726959L;

    @NotNull
    private Long modelId;

    @Valid
    @NotNull
    private BasicSourceOfTruthMetadata sourceOfTruth;
}
