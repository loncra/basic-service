package io.github.loncra.basic.service.ai.server.resolver;

import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.framework.commons.enumerate.basic.ExecuteStatus;
import io.github.loncra.framework.commons.page.Page;
import io.github.loncra.framework.commons.page.PageRequest;
import io.github.loncra.framework.commons.page.TotalPage;
import org.springframework.util.MultiValueMap;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public interface AgentRecordStore {

    void updateConversation(
            AgentConversationEntity conversation,
            BasicAgentExecutionMetadata executionMetadata
    );

    void insertConversation(
            AgentConversationEntity conversation,
            BasicAgentExecutionMetadata executionMetadata
    );

    AgentConversationEntity getConversation(
            BasicAgentExecutionMetadata executionMetadata,
            String conversationId
    );

    void saveMessage(
            AgentMessageEntity message,
            BasicAgentExecutionMetadata executionMetadata
    );

    AgentMessageEntity getMessage(
            BasicAgentExecutionMetadata executionMetadata,
            String messageId
    );

    List<AgentMessageEntity> getConversationMessages(
            BasicAgentExecutionMetadata executionMetadata,
            String conversationId
    );

    List<AgentMessageEntity> findRequestStopAssistantMessage(
            BasicAgentExecutionMetadata executionMetadata,
            String conversationId
    );

    List<AgentConversationEntity> listConversations(BasicAgentExecutionMetadata executionMetadata);

    void deleteConversationFiles(
            AgentConversationEntity conversation,
            BasicAgentExecutionMetadata executionMetadata
    );

    int positioningMessagePageNumber(
            BasicAgentExecutionMetadata executionMetadata,
            String conversationId,
            String messageId,
            int pageSize
    );

    void saveAssistant(
            AgentExecutionMetadata execution,
            AgentMessageEntity assistant
    );

    void saveConversationStatus(
            AgentExecutionMetadata execution,
            AgentChatStatusEnum status
    );

    default void updateConversationGenerateNameStatus(
            String id,
            ExecuteStatus status,
            AgentExecutionMetadata executionMetadata
    ) {
        AgentConversationEntity entity = getConversation(executionMetadata, id);
        entity.setGenerateNameStatus(status);
        updateConversation(entity, executionMetadata);
    }

    default void updateAssistantMetadata(
            AgentMessageEntity assistantEntity,
            AgentExecutionMetadata executionMetadata
    ) {
        saveMessage(assistantEntity, executionMetadata);
    }

    default void updateGenerateName(
            AgentConversationEntity conversation,
            AgentExecutionMetadata executionMetadata
    ) {
        updateConversation(conversation, executionMetadata);
    }

    default Page<AgentMessageEntity> histories(
            PageRequest request,
            MultiValueMap<String, Object> filter,
            String conversationId,
            BasicAgentExecutionMetadata executionMetadata,
            boolean totalPage
    ) {

        AgentConversationEntity conversation = Objects.requireNonNull(
                getConversation(executionMetadata, conversationId),
                "找不到 ID 为 [" + conversationId + "] 的会话内容"
        );
        PrincipalDetailsConstants.equals(conversation, executionMetadata.getToken());
        List<AgentMessageEntity> messages = getConversationMessages(executionMetadata, conversationId).stream()
                .sorted(Comparator.comparing(AgentMessageEntity::getId).reversed())
                .toList();
        List<AgentMessageEntity> elements = messages.subList(
                Math.min(request.getOffset(), messages.size()),
                Math.min(request.getOffset() + request.getSize(), messages.size())
        );
        return totalPage ? new TotalPage<>(request, elements, messages.size()) : new Page<>(request, elements);
    }
}
