package io.github.loncra.basic.service.ai.server.domain.metadata.plugin;

import com.baomidou.mybatisplus.annotation.TableField;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallStatusEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallWorkspaceScopeEnum;
import io.github.loncra.framework.mybatis.handler.JacksonJsonTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.util.Map;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class UserPluginInstallMetadata extends BasicUserPluginMetadata {

    @Serial
    private static final long serialVersionUID = 3755805938721417416L;

    /**
     * 影响范围:10.所有工作空间, 20.指定工作空间
     */
    private PluginInstallWorkspaceScopeEnum workspaceScope;

    /**
     * 状态:10.待授权,20.已激活,30.已禁用
     */
    private PluginInstallStatusEnum status;

    private String exception;

}
