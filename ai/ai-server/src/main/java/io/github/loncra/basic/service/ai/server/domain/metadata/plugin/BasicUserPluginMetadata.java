package io.github.loncra.basic.service.ai.server.domain.metadata.plugin;

import com.baomidou.mybatisplus.annotation.TableField;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.AbstractUserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallWorkspaceScopeEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.framework.commons.CacheProperties;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.id.BasicIdentification;
import io.github.loncra.framework.mybatis.handler.JacksonJsonTypeHandler;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;

import java.io.Serial;
import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Data
public class BasicUserPluginMetadata implements BasicIdentification<String> {

    @Serial
    private static final long serialVersionUID = -3805048271992856091L;

    private String id;

    @NotNull
    private PluginTypeEnum type;

    @NotNull
    private Long packageId;

    /**
     * 影响范围:10.所有工作空间, 20.指定工作空间
     */
    @NotNull
    private PluginInstallWorkspaceScopeEnum scope;

    /**
     * 所有权 10.个人,20.企业；全部范围时决定落 principal 行还是 tenant 行，
     * 指定工作空间时须与所选工作空间的归属一致，企业归属仅企业管理员可用
     */
    private OwnershipEnum ownership = OwnershipEnum.USER;

    /**
     * 扩展: OAuth 密文令牌、非密配置、operator_principal、伴生 hash 等
     */
    @TableField(typeHandler = JacksonJsonTypeHandler.class)
    private Map<String, Object> metadata = new LinkedHashMap<>();

    public String getUniqueIdentification() {
        return toUniqueIdentification(this);
    }

    public <T extends AbstractUserPluginInstallMetadata> T obtainMetadata() {
        if (Objects.isNull(type) || Objects.isNull(metadata) || metadata.isEmpty()) {
            return null;
        }
        return CastUtils.cast(CastUtils.convertValue(metadata, type.getTargetClass()));
    }

    public static String toUniqueIdentification(BasicUserPluginMetadata pluginMetadata) {
        return String.join(CacheProperties.DEFAULT_SEPARATOR,
                Objects.toString(pluginMetadata.getOwnership().getValue(), StringUtils.EMPTY),
                pluginMetadata.getType().getValue(),
                Objects.toString(pluginMetadata.getPackageId(), StringUtils.EMPTY)

        );
    }
}
