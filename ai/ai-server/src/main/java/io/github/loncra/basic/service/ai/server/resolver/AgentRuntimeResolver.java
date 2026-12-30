package io.github.loncra.basic.service.ai.server.resolver;

import io.agentscope.core.journal.ThreadJournalStore;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.server.domain.body.agent.chat.AgentChatRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;

public interface AgentRuntimeResolver extends AgentExecuteChannelResolver {

    String WORKSPACE_KIND_METADATA_KEY = "kind";

    String WORKSPACE_KEY_METADATA_KEY = "key";

    String WORKSPACE_ROOT_METADATA_KEY = "root";

    HarnessAgent createHarnessAgent(AgentExecutionMetadata execution);

    AgentStateStore getAgentStateStore(SourceOfTruthMetadata execution);

    ThreadJournalStore getThreadJournalStore(SourceOfTruthMetadata execution);

    AbstractFilesystem getWorkspaceFilesystem(
            SourceOfTruthMetadata execution,
            AgentConversationEntity workspace
    );

    default void preChat(
            AgentChatRequestBody body,
            SourceOfTruthMetadata execution
    ) {

    }
}
