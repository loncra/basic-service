package io.github.loncra.basic.service.ai.server.resolver;

import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.framework.commons.enumerate.basic.ExecuteStatus;
import io.github.loncra.framework.commons.page.Page;
import io.github.loncra.framework.commons.page.PageRequest;
import io.github.loncra.framework.commons.page.TotalPage;
import org.springframework.util.MultiValueMap;

import java.util.Comparator;
import java.util.List;

public interface AgentConversationStore {

    void updateConversation(
            AgentConversationEntity conversation
    );

    void insertConversation(
            AgentConversationEntity conversation
    );

    AgentConversationEntity getConversation(
            String conversationId
    );

    void saveMessage(
            AgentMessageEntity message
    );

    AgentMessageEntity getMessage(
            String messageId
    );

    List<AgentMessageEntity> getConversationMessages(
            String conversationId
    );

    List<AgentMessageEntity> findRequestStopAssistantMessage(
            String conversationId
    );

    List<AgentConversationEntity> listConversations();

    void deleteConversationFiles(
            AgentConversationEntity conversation
    );

    int positioningMessagePageNumber(
            String conversationId,
            String messageId,
            int pageSize
    );

    void saveAssistant(
            AgentMessageEntity assistant
    );

    void saveConversationStatus(
            String conversationId,
            AgentChatStatusEnum status
    );

    default void updateConversationGenerateNameStatus(
            String id,
            ExecuteStatus status
    ) {
        AgentConversationEntity entity = getConversation(id);
        entity.setGenerateNameStatus(status);
        updateConversation(entity);
    }

    default void updateAssistantMetadata(
            AgentMessageEntity assistantEntity
    ) {
        saveMessage(assistantEntity);
    }

    default void updateGenerateName(
            AgentConversationEntity conversation
    ) {
        updateConversation(conversation);
    }

    default Page<AgentMessageEntity> histories(
            PageRequest request,
            MultiValueMap<String, Object> filter,
            String conversationId,
            boolean totalPage
    ) {

        List<AgentMessageEntity> messages = getConversationMessages(conversationId).stream()
                .sorted(Comparator.comparing(AgentMessageEntity::getId).reversed())
                .toList();
        List<AgentMessageEntity> elements = messages.subList(
                Math.min(request.getOffset(), messages.size()),
                Math.min(request.getOffset() + request.getSize(), messages.size())
        );
        return totalPage ? new TotalPage<>(request, elements, messages.size()) : new Page<>(request, elements);
    }
}
