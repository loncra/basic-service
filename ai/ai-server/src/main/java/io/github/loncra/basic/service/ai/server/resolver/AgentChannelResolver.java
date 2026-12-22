package io.github.loncra.basic.service.ai.server.resolver;

import io.agentscope.core.state.AgentStateStore;
import io.agentscope.harness.agent.HarnessAgent;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatBasicResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatRequestBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentChatResponseBody;
import io.github.loncra.basic.service.ai.server.domain.body.AgentResumeRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.auth.api.enumerate.TerminalTypeEnum;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;

import java.util.List;

public interface AgentChannelResolver {

    String WORKSPACE_KIND_METADATA_KEY = "kind";

    String WORKSPACE_KEY_METADATA_KEY = "key";

    String WORKSPACE_ROOT_METADATA_KEY = "root";

    ExecutionChannelEnum getChannel();

    List<TerminalTypeEnum> getSupportTerminalTypes();

    AgentChatResponseBody chat(
            AgentChatRequestBody body,
            AuditAuthenticationToken token,
            String deviceIdentified
    );

    AgentChatBasicResponseBody resume(
            AgentResumeRequestBody body,
            AgentExecutionMetadata execution
    );

    AgentConversationEntity saveConversation(
            AgentConversationEntity body,
            AuditAuthenticationToken token,
            String deviceIdentified/*,
            AgentConversationTypeEnum type,
            OwnershipEnum ownership*/
    );

    List<AgentConversationEntity> findConversations(
            AuditAuthenticationToken token,
            String deviceIdentified
    );

    default List<AgentConversationEntity> findWorkspaces(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        SourceOfTruthMetadata executionMetadata = new SourceOfTruthMetadata();
        executionMetadata.setDeviceIdentified(deviceIdentified);
        executionMetadata.setChannel(getChannel());
        executionMetadata.setToken(token);

        List<AgentConversationEntity> list = findConversations(token, deviceIdentified);

        return list.stream()
                .filter(s -> !AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(s.getType()))
                .toList();
    }

    HarnessAgent createHarnessAgent(AgentExecutionMetadata execution);

    AgentStateStore getAgentStateStore(SourceOfTruthMetadata execution);

    AgentRecordStore getAgentRecordStore(SourceOfTruthMetadata execution);
}
