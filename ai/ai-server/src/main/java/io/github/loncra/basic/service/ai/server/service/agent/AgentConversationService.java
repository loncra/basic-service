package io.github.loncra.basic.service.ai.server.service.agent;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.agentscope.harness.agent.workspace.WorkspaceConstants;
import io.github.loncra.basic.service.ai.api.domain.metadata.ModelSettingMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.config.ConversationConfig;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentConversationEntity;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentConversationResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentExecuteChannelResolver;
import io.github.loncra.basic.service.ai.server.resolver.AgentRuntimeResolver;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemFactory;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.basic.service.commons.service.SnowflakeIdGenerateService;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.enumerate.ValueEnum;
import io.github.loncra.framework.commons.enumerate.basic.ExecuteStatus;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import io.github.loncra.framework.commons.page.Page;
import io.github.loncra.framework.commons.page.PageRequest;
import io.github.loncra.framework.commons.tree.TreeUtils;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.MultiValueMap;

import java.util.Comparator;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class AgentConversationService extends AgentExecuteChannelService<AgentConversationResolver> {

    public static final String CONVERSATIONS_DIR = "conversations";

    private final ConversationConfig conversationConfig;

    //private final AgentSseStreamPublishResolver agentSseStreamPublishResolver;

    private final SourceOfTruthFilesystemFactory sourceOfTruthFilesystemFactory;

    private final SnowflakeIdGenerateService snowflakeIdGenerateService;

    @Getter
    private final AgentTranscriptMessageService agentTranscriptMessageService;

    public AgentConversationEntity save(
            AgentConversationEntity entity,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        Object channel = entity.getMetadata().get(AgentRuntimeResolver.WORKSPACE_KIND_METADATA_KEY);
        if (channel instanceof String value) {
            channel = ValueEnum.ofEnum(ExecutionChannelEnum.class, value);
        }

        if (OwnershipEnum.ENTERPRISE.equals(entity.getOwnership())) {
            SystemException.isTrue(
                    ExecutionChannelEnum.CLOUD.equals(channel),
                    "客户端通道的工作空间不能归属企业"
            );
            SystemException.isTrue(
                    PrincipalDetailsConstants.isEnterpriseOwner(token),
                    "仅企业管理员可以创建企业工作空间"
            );
        }

        SourceOfTruthMetadata execution = new SourceOfTruthMetadata();
        execution.setChannel(CastUtils.cast(channel));
        execution.setOwnership(entity.getOwnership());
        execution.setDeviceIdentified(deviceIdentified);
        execution.setToken(token);

        return save(entity, execution);
    }

    public AgentConversationEntity save(
            AgentConversationEntity entity,
            SourceOfTruthMetadata execution
    ) {
        AbstractFilesystem filesystem = sourceOfTruthFilesystemFactory.getPrincipalFilesystem(execution, CONVERSATIONS_DIR);

        AgentConversationResolver resolver = getChannelResolver(execution.getChannel());

        if (StringUtils.isEmpty(entity.getId())) {

            resolver.preCreateConversation(entity, execution);
            SourceOfTruthFilesystemFactory.writeObject(filesystem, entity.getId(), entity);
            postCreateConversation(entity, filesystem);
        } else {

            resolver.preUpdateConversation(entity, execution);
            SourceOfTruthFilesystemFactory.writeObject(filesystem, entity.getId(), entity);
            resolver.postUpdateConversation(entity, execution);
        }

        return entity;
    }

    protected void postCreateConversation(
            AgentConversationEntity entity,
            AbstractFilesystem filesystem
    ) {
        if (AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(entity.getType())) {
            return;
        }

        filesystem.write(RuntimeContext.empty(), WorkspaceConstants.AGENTS_MD, StringUtils.EMPTY);
        filesystem.write(RuntimeContext.empty(), WorkspaceConstants.MEMORY_MD, StringUtils.EMPTY);
        filesystem.write(RuntimeContext.empty(), WorkspaceConstants.TOOLS_JSON, StringUtils.EMPTY);
        filesystem.write(RuntimeContext.empty(), String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, WorkspaceConstants.KNOWLEDGE_DIR, WorkspaceConstants.KNOWLEDGE_MD), StringUtils.EMPTY);
    }

    private AgentConversationEntity buildBasicConversation(
            SourceOfTruthMetadata sourceOfTruthMetadata,
            @NotNull AgentConversationTypeEnum type
    ) {
        AgentConversationEntity entity = new AgentConversationEntity();

        entity.setId(snowflakeIdGenerateService.generateSnowflakeId());
        entity.setStatus(AgentChatStatusEnum.READY);
        entity.setPrincipal(sourceOfTruthMetadata.getToken().getName());
        entity.setTenantId(sourceOfTruthMetadata.getToken().getName());

        if (ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE.equals(sourceOfTruthMetadata.getToken().getType())) {
            entity.setTenantId(PrincipalDetailsConstants.getTenantId(sourceOfTruthMetadata.getToken()));
        }

        entity.setOwnership(sourceOfTruthMetadata.getOwnership());
        entity.setType(type);

        if (type.equals(AgentConversationTypeEnum.WORKSPACE_CONVERSATION)) {
            entity.setGenerateNameStatus(ExecuteStatus.Pending);
        } else {
            entity.setGenerateNameStatus(ExecuteStatus.Success);
        }

        entity.getMetadata().put(AgentRuntimeResolver.WORKSPACE_KIND_METADATA_KEY, sourceOfTruthMetadata.getChannel().getValue());

        return entity;
    }

    public AgentConversationEntity get(
            IdValueMetadata<String, BasicSourceOfTruthMetadata> idValueMetadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        SourceOfTruthMetadata execution = new SourceOfTruthMetadata();
        execution.setChannel(idValueMetadata.getValue().getChannel());
        execution.setOwnership(idValueMetadata.getValue().getOwnership());
        execution.setDeviceIdentified(deviceIdentified);
        execution.setToken(token);

        return get(idValueMetadata.getId(), execution);
    }

    public AgentConversationEntity get(String id, SourceOfTruthMetadata execution) {
        AbstractFilesystem filesystem = sourceOfTruthFilesystemFactory.getPrincipalFilesystem(execution, CONVERSATIONS_DIR);

        return SourceOfTruthFilesystemFactory.readObject(
                filesystem,
                id + SourceOfTruthFilesystemFactory.JSON_SUFFIX,
                AgentConversationEntity.class
        );
    }

    public List<AgentConversationEntity> doFind(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        return doFind(null, token, deviceIdentified);
    }

    public List<AgentConversationEntity> doFind(
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        return doFind(sourceOfTruthMetadata, token, deviceIdentified, null);
    }

    public List<AgentConversationEntity> doFind(
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            AuditAuthenticationToken token,
            String deviceIdentified,
            Consumer<IdValueMetadata<SourceOfTruthMetadata, List<AgentConversationEntity>>> consumer
    ) {
        List<AgentConversationEntity> result = new LinkedList<>();

        for (AgentExecuteChannelResolver channel : getChannelResolvers(token)) {
            for (OwnershipEnum ownership : channel.getOwnerships(token)) {

                SourceOfTruthMetadata execution = new SourceOfTruthMetadata();
                execution.setChannel(channel.getChannel());
                execution.setOwnership(ownership);

                if (Objects.nonNull(sourceOfTruthMetadata)&& !Objects.equals(sourceOfTruthMetadata,execution)) {
                    continue;
                }

                execution.setDeviceIdentified(deviceIdentified);
                execution.setToken(token);

                AbstractFilesystem filesystem = sourceOfTruthFilesystemFactory.getPrincipalFilesystem(execution);

                List<AgentConversationEntity> channelData = SourceOfTruthFilesystemFactory.listNames(filesystem, CONVERSATIONS_DIR).stream()
                        .filter(name -> name.endsWith(SourceOfTruthFilesystemFactory.JSON_SUFFIX))
                        .map(name -> name.substring(0, name.length() - SourceOfTruthFilesystemFactory.JSON_SUFFIX.length()))
                        .map(id -> get(IdValueMetadata.of(id, execution), token, deviceIdentified))
                        .filter(Objects::nonNull)
                        .collect(Collectors.toCollection(LinkedList::new));

                if (Objects.nonNull(consumer)) {
                    consumer.accept(IdValueMetadata.of(execution, channelData));
                }

                result.addAll(channelData);
            }

        }

        return result;
    }

    public List<AgentConversationEntity> find(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        return find(null, token, deviceIdentified);
    }

    public List<AgentConversationEntity> find(
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        Consumer<IdValueMetadata<SourceOfTruthMetadata, List<AgentConversationEntity>>> consumer = idValue -> {
            if (!getChannelResolver(idValue.getId().getChannel()).isCreateDefaultIfNotExist(idValue.getId())) {
                return;
            }
            if (idValue.getValue().stream().noneMatch(s -> AgentConversationTypeEnum.DEFAULT_WORKSPACE.equals(s.getType()))) {
                AgentConversationEntity entity = createDefaultIfNotExist(idValue.getId());
                idValue.getValue().add(entity);
            }

        };

        List<AgentConversationEntity> data = doFind(sourceOfTruthMetadata, token, deviceIdentified, consumer).stream()
                .sorted(Comparator.comparing(AgentConversationEntity::getId).reversed())
                .toList();
        return TreeUtils.buildGenericTree(data);

    }

    protected AgentConversationEntity createDefaultIfNotExist(
            SourceOfTruthMetadata execution
    ) {
        AgentConversationEntity entity = getDefaultWorkspace(execution);

        if (Objects.isNull(entity)) {
            entity = createWorkspace(
                    execution,
                    conversationConfig.getDefaultWorkspaceName(),
                    AgentConversationTypeEnum.DEFAULT_WORKSPACE
            );
        }

        return entity;
    }

    public AgentConversationEntity updateName(
            SourceOfTruthMetadata execute,
            String name,
            String id
    ) {
        AgentConversationEntity entity = get(IdValueMetadata.of(id, execute), execute.getToken(), execute.getDeviceIdentified());
        entity.setName(name);
        save(entity, execute.getToken(), execute.getDeviceIdentified());
        return entity;
    }

    public AgentConversationEntity createWorkspace(
            SourceOfTruthMetadata execution,
            String defaultWorkspaceName,
            AgentConversationTypeEnum type
    ) {

        AgentConversationEntity entity = buildBasicConversation(
                execution,
                type
        );
        entity.setId(null);
        entity.setName(defaultWorkspaceName);

        return save(entity, execution.getToken(), execution.getDeviceIdentified());
    }

    public AgentConversationEntity getDefaultWorkspace(
            SourceOfTruthMetadata execution
    ) {
        return doFind(execution, execution.getToken(), execution.getDeviceIdentified()).stream()
                .filter(s -> AgentConversationTypeEnum.DEFAULT_WORKSPACE.equals(s.getType()))
                .findFirst()
                .orElse(null);
    }

    public List<AgentConversationEntity> findWorkspaces(
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        return doFind(token,deviceIdentified).stream()
                .filter(s -> !AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(s.getType()))
                .toList();
    }

    public void delete(
            List<IdValueMetadata<String, BasicSourceOfTruthMetadata>> conversations,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        conversations.forEach(c -> delete(c, token, deviceIdentified));
    }

    public void delete(
            IdValueMetadata<String, BasicSourceOfTruthMetadata> metadata,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        SourceOfTruthMetadata execution = CastUtils.of(metadata.getValue(), SourceOfTruthMetadata.class);
        execution.setToken(token);
        execution.setDeviceIdentified(deviceIdentified);

        AgentConversationEntity conversation = get(IdValueMetadata.of(metadata.getId(), metadata.getValue()), token, deviceIdentified);
        PrincipalDetailsConstants.equals(conversation, token);

        AbstractFilesystem filesystem = sourceOfTruthFilesystemFactory.getPrincipalFilesystem(execution, CONVERSATIONS_DIR);
        SourceOfTruthFilesystemFactory.deleteFile(filesystem, conversation.getId() + SourceOfTruthFilesystemFactory.JSON_SUFFIX);
        if (!AgentConversationTypeEnum.WORKSPACE_CONVERSATION.equals(conversation.getType())) {
            agentTranscriptMessageService.deleteByConversation(conversation, execution);
            find(metadata.getValue(), token, deviceIdentified).stream()
                    .filter(item -> Strings.CS.equals(item.getParentId(), conversation.getId()))
                    .forEach(item -> delete(IdValueMetadata.of(item.getId(), metadata.getValue()), token, deviceIdentified));
        } /*else {
            agentSseStreamPublishResolver.remove(conversation.getId());
        }*/

    }


    public Page<AgentMessageEntity> histories(
            PageRequest request,
            MultiValueMap<String, Object> filter,
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            String conversationId,
            boolean totalPage,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {

        AgentConversationEntity conversation = Objects.requireNonNull(
                get(IdValueMetadata.of(conversationId, sourceOfTruthMetadata), token, deviceIdentified),
                "找不到 ID 为 [" + conversationId + "] 的会话内容"
        );
        PrincipalDetailsConstants.equals(conversation, token);

        return agentTranscriptMessageService.page(request, conversation, filter, totalPage, token, deviceIdentified);

    }

    public int positioningMessagePageNumber(
            BasicSourceOfTruthMetadata sourceOfTruthMetadata,
            String conversationId,
            String messageId,
            int pageSize,
            AuditAuthenticationToken token,
            String deviceIdentified
    ) {
        AgentConversationEntity conversation = Objects.requireNonNull(
                get(IdValueMetadata.of(conversationId, sourceOfTruthMetadata), token, deviceIdentified),
                "找不到 ID 为 [" + conversationId + "] 的会话内容"
        );
        PrincipalDetailsConstants.equals(conversation, token);
        return agentTranscriptMessageService.positioningMessagePageNumber(
                conversation,
                messageId,
                pageSize,
                token,
                deviceIdentified
        );
    }

    public AgentConversationEntity createConversation(
            ModelSettingMetadata modelMetadata,
            AgentChatTypeEnum type,
            SourceOfTruthMetadata execution,
            AgentConversationEntity workspace
    ) {
        return createConversation(null, modelMetadata, type, execution, workspace);
    }

    public AgentConversationEntity createConversation(
            String name,
            ModelSettingMetadata modelMetadata,
            AgentChatTypeEnum type,
            SourceOfTruthMetadata execution,
            AgentConversationEntity workspace
    ) {
        AgentConversationEntity entity = buildBasicConversation(execution,AgentConversationTypeEnum.WORKSPACE_CONVERSATION);
        entity.setParentId(workspace.getId());
        entity.setLastModel(modelMetadata);
        entity.setLastChatType(type);
        entity.setGenerateNameStatus(conversationConfig.isGenerateName() ? ExecuteStatus.Pending : ExecuteStatus.Success);
        entity.setName(StringUtils.defaultIfEmpty(name, conversationConfig.getNewConversation()));
        entity.setStatus(AgentChatStatusEnum.READY);

        //save(entity, execution.getToken(), execution.getDeviceIdentified());
        return entity;
    }
}
