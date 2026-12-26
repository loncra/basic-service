package io.github.loncra.basic.service.ai.server.domain.entity.agent;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.Version;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.github.loncra.basic.service.ai.api.domain.metadata.ModelSettingMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatStatusEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentChatTypeEnum;
import io.github.loncra.basic.service.ai.server.enumerate.agent.AgentConversationTypeEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentRuntimeResolver;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.framework.commons.enumerate.ValueEnum;
import io.github.loncra.framework.commons.enumerate.basic.ExecuteStatus;
import io.github.loncra.framework.commons.id.StringIdEntity;
import io.github.loncra.framework.commons.id.metadata.IdNameValueMetadata;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import io.github.loncra.framework.commons.tenant.TenantEntity;
import io.github.loncra.framework.commons.tree.Tree;
import io.github.loncra.framework.mybatis.handler.JacksonJsonTypeHandler;
import io.github.loncra.framework.mybatis.plus.baisc.VersionEntity;
import io.github.loncra.framework.security.audit.AuditPrincipal;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;

import java.io.Serial;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;


/**
 * <p>Table: tb_agent_conversation - agent 对话</p>
 *
 * @author maurice.chen
 *
 * @since 2026-07-15 09:32:24
 */
@Data
@NoArgsConstructor
//@Alias("agentConversation")
@EqualsAndHashCode(callSuper = true)
//@TableName(value = "tb_agent_conversation", autoResultMap = true)
public class AgentConversationEntity extends StringIdEntity implements TenantEntity<String>, AuditPrincipal, Tree<String, AgentConversationEntity>, VersionEntity<Integer, String> {

    @Serial
    private static final long serialVersionUID = -4801789299046545458L;

    /**
     * 名称
     */
    @NotNull
    private String name;

    @Version
    private Integer version = 1;

    /**
     * 状态
     */
    private AgentChatStatusEnum status;

    private String principal;

    private String tenantId;

    @NotNull
    private AgentConversationTypeEnum type;

    /**
     * 归属:10.个人,20.企业；CLIENT 通道恒为个人，企业归属仅企业管理员可创建
     */
    private OwnershipEnum ownership = OwnershipEnum.USER;

    private ExecuteStatus generateNameStatus;

    @TableField(typeHandler = JacksonJsonTypeHandler.class)
    private Map<String, Object> metadata = new LinkedHashMap<>();

    private String parentId;

    /**
     * 最后使用的模型内容
     */
    @TableField(typeHandler = JacksonJsonTypeHandler.class)
    private ModelSettingMetadata lastModel;

    /**
     * 最后一次对话类型
     */
    private AgentChatTypeEnum lastChatType;

    @TableField(exist = false)
    private List<Tree<String, AgentConversationEntity>> children = new LinkedList<>();

    @Override
    @JsonIgnore
    public String getParent() {
        return parentId;
    }

    public String getKey() {
        return getId();
    }

    public IdNameValueMetadata<String, ExecutionChannelEnum> toIdNameValueMetadata(){
        String kind = getMetadata()
                .getOrDefault(AgentRuntimeResolver.WORKSPACE_KIND_METADATA_KEY, StringUtils.EMPTY)
                .toString();
        ExecutionChannelEnum channel = ValueEnum.ofEnum(ExecutionChannelEnum.class, kind);

        IdNameValueMetadata<String, ExecutionChannelEnum> result = new IdNameValueMetadata<>(IdValueMetadata.of(getId(), channel), getName());
        result.setMetadata(getMetadata());

        return result;
    }
}
