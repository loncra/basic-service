package io.github.loncra.basic.service.ai.server.resolver.filesystem;

import com.fasterxml.jackson.core.type.TypeReference;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageRoleEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentConversationStore;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;

import java.util.Comparator;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;

public final class FilesystemAgentConversationStore implements AgentConversationStore {

    private final AbstractFilesystem filesystem;

    public FilesystemAgentConversationStore(AbstractFilesystem filesystem) {
        this.filesystem = filesystem;
    }

    @Override
    public void updateConversation(
            AgentConversationEntity conversation
    ) {
        SourceOfTruthFilesystemFactory.writeObject(
                filesystem,
                SourceOfTruthFilesystemFactory.getConversationFile(conversation.getId()),
                conversation
        );
    }

    @Override
    public void insertConversation(
            AgentConversationEntity conversation
    ) {
        updateConversation(conversation);
    }

    @Override
    public AgentConversationEntity getConversation(
            String conversationId
    ) {
        String path = SourceOfTruthFilesystemFactory.getConversationFile(conversationId);
        return SourceOfTruthFilesystemFactory.readObject(filesystem, path, AgentConversationEntity.class);

    }

    @Override
    public void saveMessage(
            AgentMessageEntity message
    ) {

        SourceOfTruthFilesystemFactory.writeObject(filesystem, SourceOfTruthFilesystemFactory.getMessageFile(message.getId()), message);
        List<String> messageIds = readMessageIds(message.getAgentConversationId());
        if (!messageIds.contains(message.getId())) {
            messageIds.add(message.getId());
            SourceOfTruthFilesystemFactory.writeObject(
                    filesystem,
                    SourceOfTruthFilesystemFactory.getMessageIndexFile(message.getAgentConversationId()),
                    messageIds
            );
        }
    }

    @Override
    public AgentMessageEntity getMessage(
            String messageId
    ) {
        String path = SourceOfTruthFilesystemFactory.getMessageFile(messageId);
        return SourceOfTruthFilesystemFactory.readObject(filesystem, path, AgentMessageEntity.class);
    }

    @Override
    public List<AgentMessageEntity> getConversationMessages(
            String conversationId
    ) {

        return readMessageIds( conversationId).stream()
                .map(this::getMessage)
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public List<AgentMessageEntity> findRequestStopAssistantMessage(
            String conversationId
    ) {
        return getConversationMessages(conversationId).stream()
                .filter(item -> AgentChatStatusEnum.REQUEST_STOP.equals(item.getStatus()))
                .filter(item -> AgentMessageRoleEnum.ASSISTANT.equals(item.getRole()))
                .toList();
    }

    @Override
    public List<AgentConversationEntity> listConversations(
    ) {
        return SourceOfTruthFilesystemFactory.listNames(filesystem, SourceOfTruthFilesystemFactory.CONVERSATIONS_DIR).stream()
                .filter(name -> name.endsWith(SourceOfTruthFilesystemFactory.JSON_SUFFIX))
                .map(name -> name.substring(0, name.length() - SourceOfTruthFilesystemFactory.JSON_SUFFIX.length()))
                .map(id -> SourceOfTruthFilesystemFactory.readObject(filesystem, SourceOfTruthFilesystemFactory.getConversationFile(id), AgentConversationEntity.class))
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public void deleteConversationFiles(
            AgentConversationEntity conversation
    ) {

        if (AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(conversation.getType())) {
            for (String messageId : readMessageIds(conversation.getId())) {
                SourceOfTruthFilesystemFactory.deleteFile(filesystem, SourceOfTruthFilesystemFactory.getMessageFile(messageId));
            }
            SourceOfTruthFilesystemFactory.deleteFile(filesystem, SourceOfTruthFilesystemFactory.getMessageIndexFile(conversation.getId()));
        } else {
            SourceOfTruthFilesystemFactory.deleteFile(filesystem, SourceOfTruthFilesystemFactory.getWorkspaceDataDir(conversation.getId()));
            IdValueMetadata<String, ExecutionChannelEnum> idValueMetadata = conversation.toIdNameValueMetadata();
            if (ExecutionChannelEnum.CLOUD.equals(idValueMetadata.getValue())) {
                SourceOfTruthFilesystemFactory.deleteFile(filesystem, SourceOfTruthFilesystemFactory.getWorkspaceDir(conversation.getId()));
            }
        }

        SourceOfTruthFilesystemFactory.deleteFile(filesystem, SourceOfTruthFilesystemFactory.getConversationFile(conversation.getId()));
    }

    @Override
    public int positioningMessagePageNumber(
            String conversationId,
            String messageId,
            int pageSize
    ) {
        List<AgentMessageEntity> messages = getConversationMessages(conversationId).stream()
                .sorted(Comparator.comparing(AgentMessageEntity::getId).reversed())
                .toList();
        int index = 0;
        for (AgentMessageEntity message : messages) {
            if (messageId.equals(message.getId())) {
                break;
            }
            index++;
        }
        return index >= messages.size() ? 1 : index / pageSize + 1;
    }

    @Override
    public void saveAssistant(
            AgentMessageEntity assistant
    ) {
        saveMessage(assistant);
    }

    @Override
    public void saveConversationStatus(
            String conversationId,
            AgentChatStatusEnum status
    ) {
        AgentConversationEntity conversation = getConversation(conversationId);
        if (Objects.isNull(conversation)) {
            return;
        }
        conversation.setStatus(status);
        updateConversation(conversation);
    }

    private List<String> readMessageIds(
            String conversationId
    ) {
        List<String> result = SourceOfTruthFilesystemFactory.readObject(filesystem, SourceOfTruthFilesystemFactory.getMessageIndexFile(conversationId), new TypeReference<>() {});
        if (Objects.isNull(result)) {
            return new LinkedList<>();
        }
        return result;
    }
}
