package io.github.loncra.basic.service.ai.api.domain.metadata.plugin;

import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

@Data
@EqualsAndHashCode(callSuper = true)
public class WorkspacePluginInstallMetadata extends UserPluginInstallMetadata {

    @Serial
    private static final long serialVersionUID = -2340479445052967336L;

    /**
     * 渠道信息
     */
    private ExecutionChannelEnum executeChannel;

    /**
     * 工作空间 id
     */
    private String workspaceId;
}
