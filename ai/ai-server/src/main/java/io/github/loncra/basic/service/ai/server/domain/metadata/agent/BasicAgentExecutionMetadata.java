package io.github.loncra.basic.service.ai.server.domain.metadata.agent;

import io.agentscope.core.agent.RuntimeContext;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentChannelResolver;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFileSystemFactory;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

@Data
@NoArgsConstructor
@AllArgsConstructor(staticName = "of")
public class BasicAgentExecutionMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = -5707797115218566303L;

    private String deviceIdentified;

    private ExecutionChannelEnum channel;

    private AuditAuthenticationToken token;

    public RuntimeContext toRuntimeContext(AgentChannelResolver agentChannelResolver) {
        RuntimeContext.Builder builder = RuntimeContext.builder()
                .userId(SourceOfTruthFileSystemFactory.segment(token.getName()))
                .put(BasicAgentExecutionMetadata.class, this);
        if (Objects.nonNull(agentChannelResolver)) {
            builder.put(AgentChannelResolver.class, agentChannelResolver);
        }
        return builder.build();
    }
}
