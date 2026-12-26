package io.github.loncra.basic.service.ai.server.service.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.api.domain.metadata.ModelSettingMetadata;
import io.github.loncra.basic.service.ai.server.config.AiAppConfig;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.AgentChatMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentMessageRoleEnum;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemFactory;
import io.github.loncra.basic.service.commons.service.SnowflakeIdGenerateService;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.enumerate.basic.ExecuteStatus;
import io.github.loncra.framework.commons.id.IdEntity;
import io.github.loncra.framework.commons.page.Page;
import io.github.loncra.framework.commons.page.PageRequest;
import io.github.loncra.framework.commons.page.TotalPage;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.MultiValueMap;

import java.util.Comparator;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
public class AgentTranscriptMessageService {

    public static final String MESSAGES_DIR = "messages";

    public static final String INDEXES_DIR = "message_indexes";

    private final SourceOfTruthFilesystemFactory sourceOfTruthFilesystemFactory;

    private final SnowflakeIdGenerateService snowflakeIdGenerateService;

    private final AiAppConfig aiAppConfig;

    public void deleteByConversation(AgentConversationEntity conversation, SourceOfTruthMetadata execution) {
        //AbstractFilesystem messageIndexFilesystem = sourceOfTruthFilesystemFactory.getPrincipalFilesystem(execution, INDEXES_DIR);
        List<String> indexes = readMessageIndex(conversation.getId(), execution);

        AbstractFilesystem messageFilesystem = sourceOfTruthFilesystemFactory.getPrincipalFilesystem(execution, MESSAGES_DIR);

        indexes.forEach(id -> SourceOfTruthFilesystemFactory.deleteFile(messageFilesystem, id + SourceOfTruthFilesystemFactory.JSON_SUFFIX));

        deleteMessageIndex(conversation.getId(), execution);
    }

    private void deleteMessageIndex(
            String conversationId,
            SourceOfTruthMetadata execution
    ) {
        AbstractFilesystem filesystem = sourceOfTruthFilesystemFactory.getPrincipalFilesystem(execution, INDEXES_DIR);
        SourceOfTruthFilesystemFactory.deleteFile(filesystem, conversationId + SourceOfTruthFilesystemFactory.JSON_SUFFIX);
    }

    public Page<AgentMessageEntity> page(
            PageRequest request,
            AgentConversationEntity conversation,
            MultiValueMap<String, Object> filter,
            boolean totalPage,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        SourceOfTruthMetadata execution = new SourceOfTruthMetadata();
        execution.setChannel(conversation.toIdNameValueMetadata().getValue());
        execution.setOwnership(conversation.getOwnership());
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);

        List<AgentMessageEntity> transcriptMessages = loadIndexedMessages(execution, conversation);
        return pageMessages(request, transcriptMessages, totalPage);
    }

    private List<AgentMessageEntity> loadIndexedMessages(
            SourceOfTruthMetadata execution,
            AgentConversationEntity conversation
    ) {
        List<AgentMessageEntity> messages = new LinkedList<>();
        for (String id : readMessageIndex(conversation.getId(), execution)) {
            AgentMessageEntity message = get(id, execution);
            if (Objects.nonNull(message)) {
                messages.add(message);
            }
        }
        return messages;
    }

    public int positioningMessagePageNumber(
            AgentConversationEntity conversation,
            String messageId,
            int pageSize,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        SourceOfTruthMetadata execution = new SourceOfTruthMetadata();
        execution.setChannel(conversation.toIdNameValueMetadata().getValue());
        execution.setOwnership(conversation.getOwnership());
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);
        List<AgentMessageEntity> messages = loadIndexedMessages(execution, conversation).stream()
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

    private Page<AgentMessageEntity> pageMessages(
            PageRequest request,
            List<AgentMessageEntity> messages,
            boolean totalPage
    ) {
        List<AgentMessageEntity> newestFirst = messages.reversed();
        List<AgentMessageEntity> elements = newestFirst.subList(
                Math.min(request.getOffset(), newestFirst.size()),
                Math.min(request.getOffset() + request.getSize(), newestFirst.size())
        );
        return totalPage ? new TotalPage<>(request, elements, newestFirst.size())
                : new Page<>(request, elements);
    }

    /*private List<AgentMessageEntity> loadTranscriptMessages(
            SourceOfTruthMetadata metadata,
            AgentConversationEntity conversation
    ) {
        List<Msg> transcript = readThreadMessages(metadata, conversation);
        return ThreadTranscriptMessageMapper.toMessages(conversation, transcript);
    }

    public List<Msg> readThreadMessages(
            SourceOfTruthMetadata execution,
            AgentConversationEntity conversation
    ) {
        String workspaceId = AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(conversation.getType())
                ? conversation.getParentId()
                : conversation.getId();
        AbstractFilesystem filesystem = sourceOfTruthFilesystemFactory.getWorkspaceDataFilesystem(
                execution,
                workspaceId,
                WorkspaceConstants.AGENTS_DIR
        );
        RuntimeContext context = RuntimeContext.builder(execution.toRuntimeContext())
                .sessionId(conversation.getId())
                .threadId(RuntimeContext.PRIMARY_THREAD_ID)
                .build();
        try {
            String threadId = StringUtils.defaultIfBlank(context.getThreadId(), RuntimeContext.PRIMARY_THREAD_ID);
            ThreadKey key = new ThreadKey(context.getUserId(), aiAppConfig.getDefaultAgentName(), context.getSessionId(), threadId);
            ThreadJournal journal = new WorkspaceThreadJournalStore(filesystem).open(key, context);
            return ThreadHistory.transcript(journal).messages();
        } catch (Exception e) {
            log.warn("读取 Thread transcript 失败, sessionId={}", context.getSessionId(), e);
            return List.of();
        }
    }*/

    public void save(
            SourceOfTruthMetadata execution,
            AgentMessageEntity message
    ) {
        AbstractFilesystem filesystem = sourceOfTruthFilesystemFactory.getPrincipalFilesystem(execution, MESSAGES_DIR);
        if (StringUtils.isEmpty(message.getId())) {
            message.setId(snowflakeIdGenerateService.generateSnowflakeId());
        }
        SourceOfTruthFilesystemFactory.writeObject(filesystem, message.getId() + SourceOfTruthFilesystemFactory.JSON_SUFFIX, message);
        List<String> messageIds = readMessageIndex(message.getConversationId(), execution);
        if (!messageIds.contains(message.getId())) {
            messageIds.add(message.getId());
            saveMessageIndex(messageIds, message.getConversationId(), execution);
        }
    }

    private void saveMessageIndex(
            List<String> messageIds,
            String conversationId,
            SourceOfTruthMetadata execution
    ) {
        AbstractFilesystem filesystem = sourceOfTruthFilesystemFactory.getPrincipalFilesystem(execution, INDEXES_DIR);
        SourceOfTruthFilesystemFactory.writeObject(filesystem, conversationId + SourceOfTruthFilesystemFactory.JSON_SUFFIX, messageIds);
    }

    private List<String> readMessageIndex(String conversationId, SourceOfTruthMetadata execution) {
        AbstractFilesystem filesystem = sourceOfTruthFilesystemFactory.getPrincipalFilesystem(execution, INDEXES_DIR);
        List<String> result = SourceOfTruthFilesystemFactory.readObject(
                filesystem,
                conversationId + SourceOfTruthFilesystemFactory.JSON_SUFFIX,
                new TypeReference<>() {
                }
        );
        if (Objects.isNull(result)) {
            return new LinkedList<>();
        }
        return result;
    }

    public AgentMessageEntity createUserMessage(
            AgentChatMetadata metadata,
            ExecuteStatus status,
            ModelSettingMetadata modelMetadata,
            AgentConversationEntity conversation
    ) {
        AgentMessageEntity userMessage = CastUtils.of(metadata, AgentMessageEntity.class);
        userMessage.setId(snowflakeIdGenerateService.generateSnowflakeId());
        userMessage.setStatus(status);
        userMessage.setModel(modelMetadata);
        userMessage.setRole(AgentMessageRoleEnum.USER);
        userMessage.setConversationId(conversation.getId());

        return userMessage;
    }

    public AgentMessageEntity createAssistantMessage(
            AgentMessageEntity userMessage
    ) {
        Objects.requireNonNull(userMessage.getId(), "用户消息的主键 ID 不能为空");
        AgentMessageEntity assistantMessage = CastUtils.of(userMessage, AgentMessageEntity.class, IdEntity.ID_FIELD_NAME);
        assistantMessage.setId(snowflakeIdGenerateService.generateSnowflakeId());
        assistantMessage.setRole(AgentMessageRoleEnum.ASSISTANT);
        assistantMessage.setParentId(userMessage.getId());
        assistantMessage.setContent(new LinkedList<>());
        assistantMessage.setConversationId(userMessage.getConversationId());

        return assistantMessage;
    }

    public AgentMessageEntity get(
            String id,
            SourceOfTruthMetadata execution
    ) {
        AbstractFilesystem filesystem = sourceOfTruthFilesystemFactory.getPrincipalFilesystem(execution, MESSAGES_DIR);
        return SourceOfTruthFilesystemFactory.readObject(filesystem, id + SourceOfTruthFilesystemFactory.JSON_SUFFIX, AgentMessageEntity.class);
    }

    public AgentMessageEntity getLastAssistant(
            String conversationId,
            SourceOfTruthMetadata metadata
    ) {
        List<String> messages = readMessageIndex(conversationId, metadata);
        if (CollectionUtils.isEmpty(messages)) {
            return null;
        }
        return get(messages.getLast(), metadata);
    }
}
