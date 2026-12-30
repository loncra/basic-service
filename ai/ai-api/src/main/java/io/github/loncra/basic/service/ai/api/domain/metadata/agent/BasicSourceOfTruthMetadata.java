package io.github.loncra.basic.service.ai.api.domain.metadata.agent;

import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Data
public class BasicSourceOfTruthMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = 2345856296937031969L;

    @NotNull
    private OwnershipEnum ownership;

    @NotNull
    private ExecutionChannelEnum channel;

    private Map<String, Object> metadata = new LinkedHashMap<>();

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        BasicSourceOfTruthMetadata that = (BasicSourceOfTruthMetadata) o;
        return ownership == that.ownership && channel == that.channel;
    }

    @Override
    public int hashCode() {
        return Objects.hash(ownership, channel);
    }
}
