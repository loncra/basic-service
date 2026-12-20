package io.github.loncra.basic.service.ai.api.domain.metadata.plugin;

import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallWorkspaceScopeEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.framework.commons.CacheProperties;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

@Data
@NoArgsConstructor
public class PluginMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = -5193480888734430791L;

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

    public String toPluginKey() {
        return String.join(CacheProperties.DEFAULT_SEPARATOR, type.getValue(), packageId.toString());
    }
}
