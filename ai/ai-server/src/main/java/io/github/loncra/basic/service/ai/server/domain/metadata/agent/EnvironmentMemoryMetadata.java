package io.github.loncra.basic.service.ai.server.domain.metadata.agent;

import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor(staticName = "of")
public class EnvironmentMemoryMetadata implements Serializable {
    @Serial
    private static final long serialVersionUID = -2595588537803165058L;

    private ExecutionChannelEnum channel;

    private AgentConversationEntity workspace;
}
