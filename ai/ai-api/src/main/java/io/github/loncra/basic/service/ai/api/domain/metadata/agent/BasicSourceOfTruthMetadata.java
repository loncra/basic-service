package io.github.loncra.basic.service.ai.api.domain.metadata.agent;

import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class BasicSourceOfTruthMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = 2345856296937031969L;

    @NotNull
    private OwnershipEnum ownership;

    @NotNull
    private ExecutionChannelEnum channel;
}
