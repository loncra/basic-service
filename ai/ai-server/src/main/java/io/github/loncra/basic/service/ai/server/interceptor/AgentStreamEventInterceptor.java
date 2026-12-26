package io.github.loncra.basic.service.ai.server.interceptor;

import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractAssistantMessageContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;

import java.util.List;

public interface AgentStreamEventInterceptor {

    List<AbstractAssistantMessageContentMetadata> postEventsStream(
            AgentExecutionMetadata execution
    );
}
