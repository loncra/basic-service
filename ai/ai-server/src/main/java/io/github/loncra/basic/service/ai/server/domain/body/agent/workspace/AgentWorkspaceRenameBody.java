package io.github.loncra.basic.service.ai.server.domain.body.agent.workspace;

import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class AgentWorkspaceRenameBody {

    @Valid
    @NotNull
    private IdValueMetadata<String, BasicSourceOfTruthMetadata> sourceOfTruth;

    private String path;

    private String name;
}
