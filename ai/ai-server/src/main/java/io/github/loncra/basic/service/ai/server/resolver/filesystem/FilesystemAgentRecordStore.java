package io.github.loncra.basic.service.ai.server.resolver.filesystem;

import com.fasterxml.jackson.core.type.TypeReference;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageRoleEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentRecordStore;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

public final class FilesystemAgentRecordStore implements AgentRecordStore {

    private final Function<BasicAgentExecutionMetadata, AbstractFilesystem> records;

    public FilesystemAgentRecordStore(Function<BasicAgentExecutionMetadata, AbstractFilesystem> records) {
        this.records = records;
    }

    @Override
    public void updateConversation(
            AgentConversationEntity conversation,
            BasicAgentExecutionMetadata executionMetadata
    ) {
        SourceOfTruthFileSystemFactory.writeObject(
                records.apply(executionMetadata),
                SourceOfTruthFileSystemFactory.getConversationFile(conversation.getId()),
                conversation
        );
    }

    @Override
    public void insertConversation(
            AgentConversationEntity conversation,
            BasicAgentExecutionMetadata executionMetadata
    ) {
        updateConversation(conversation, executionMetadata);
    }

    @Override
    public AgentConversationEntity getConversation(
            BasicAgentExecutionMetadata executionMetadata,
            String conversationId
    ) {
        AbstractFilesystem filesystem = records.apply(executionMetadata);
        String path = SourceOfTruthFileSystemFactory.getConversationFile(conversationId);
        return SourceOfTruthFileSystemFactory.readObject(filesystem, path, AgentConversationEntity.class);

    }

    @Override
    public void saveMessage(
            AgentMessageEntity message,
            BasicAgentExecutionMetadata executionMetadata
    ) {

        AbstractFilesystem store = records.apply(executionMetadata);
        SourceOfTruthFileSystemFactory.writeObject(store, SourceOfTruthFileSystemFactory.getMessageFile(message.getId()), message);
        List<String> messageIds = readMessageIds(store, message.getAgentConversationId());
        if (!messageIds.contains(message.getId())) {
            messageIds.add(message.getId());
            SourceOfTruthFileSystemFactory.writeObject(
                    store,
                    SourceOfTruthFileSystemFactory.getMessageIndexFile(message.getAgentConversationId()),
                    messageIds
            );
        }
    }

    @Override
    public AgentMessageEntity getMessage(
            BasicAgentExecutionMetadata executionMetadata,
            String messageId
    ) {
        AbstractFilesystem filesystem = records.apply(executionMetadata);
        String path = SourceOfTruthFileSystemFactory.getMessageFile(messageId);
        return SourceOfTruthFileSystemFactory.readObject(filesystem, path, AgentMessageEntity.class);
    }

    @Override
    public List<AgentMessageEntity> getConversationMessages(
            BasicAgentExecutionMetadata executionMetadata,
            String conversationId
    ) {

        AbstractFilesystem filesystem = records.apply(executionMetadata);
        return readMessageIds(filesystem, conversationId).stream()
                .map(id -> getMessage(executionMetadata, id))
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public List<AgentMessageEntity> findRequestStopAssistantMessage(
            BasicAgentExecutionMetadata executionMetadata,
            String conversationId
    ) {
        return getConversationMessages(executionMetadata, conversationId).stream()
                .filter(item -> AgentChatStatusEnum.REQUEST_STOP.equals(item.getStatus()))
                .filter(item -> AgentMessageRoleEnum.ASSISTANT.equals(item.getRole()))
                .toList();
    }

    @Override
    public List<AgentConversationEntity> listConversations(
            BasicAgentExecutionMetadata executionMetadata
    ) {
        AbstractFilesystem store = records.apply(executionMetadata);
        return SourceOfTruthFileSystemFactory.listNames(store, SourceOfTruthFileSystemFactory.CONVERSATIONS_DIR).stream()
                .filter(name -> name.endsWith(SourceOfTruthFileSystemFactory.JSON_SUFFIX))
                .map(name -> name.substring(0, name.length() - SourceOfTruthFileSystemFactory.JSON_SUFFIX.length()))
                .map(id -> SourceOfTruthFileSystemFactory.readObject(store, SourceOfTruthFileSystemFactory.getConversationFile(id), AgentConversationEntity.class))
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public void deleteConversationFiles(
            AgentConversationEntity conversation,
            BasicAgentExecutionMetadata executionMetadata
    ) {

        AbstractFilesystem store = records.apply(executionMetadata);
        for (String messageId : readMessageIds(store, conversation.getId())) {
            SourceOfTruthFileSystemFactory.deleteFile(store, SourceOfTruthFileSystemFactory.getMessageFile(messageId));
        }
        SourceOfTruthFileSystemFactory.deleteFile(store, SourceOfTruthFileSystemFactory.getMessageIndexFile(conversation.getId()));
        SourceOfTruthFileSystemFactory.deleteFile(store, SourceOfTruthFileSystemFactory.getConversationFile(conversation.getId()));
    }

    @Override
    public int positioningMessagePageNumber(
            BasicAgentExecutionMetadata executionMetadata,
            String conversationId,
            String messageId,
            int pageSize
    ) {
        List<AgentMessageEntity> messages = getConversationMessages(executionMetadata, conversationId).stream()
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
            AgentExecutionMetadata execution,
            AgentMessageEntity assistant
    ) {
        saveMessage(assistant, execution);
    }

    @Override
    public void saveConversationStatus(
            AgentExecutionMetadata execution,
            AgentChatStatusEnum status
    ) {
        AgentConversationEntity conversation = execution.getConversation();
        if (Objects.isNull(conversation)) {
            return;
        }
        conversation.setStatus(status);
        updateConversation(conversation, execution);
    }

    private List<String> readMessageIds(
            AbstractFilesystem store,
            String conversationId
    ) {
        /*String json = FilesystemOptions.readText(store, SourceOfTruthFileSystemFactory.getMessageIndexFile(conversationId));
        if (Objects.isNull(json) || json.isBlank()) {
            return new LinkedList<>();
        }
        List<?> raw = SystemException.convertSupplier(() -> CastUtils.getObjectMapper().readValue(json, List.class));
        return raw.stream().map(String::valueOf).collect(Collectors.toCollection(LinkedList::new));*/
        return SourceOfTruthFileSystemFactory.readObject(store, SourceOfTruthFileSystemFactory.getMessageIndexFile(conversationId), new TypeReference<>() {});
    }
}
