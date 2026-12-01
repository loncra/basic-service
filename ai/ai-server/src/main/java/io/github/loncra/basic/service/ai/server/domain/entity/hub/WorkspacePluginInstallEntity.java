package io.github.loncra.basic.service.ai.server.domain.entity.hub;

import io.github.loncra.basic.service.ai.server.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.server.enumerate.agent.ExecutionChannelEnum;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.util.LinkedList;
import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class WorkspacePluginInstallEntity extends UserPluginInstallMetadata {

    @Serial
    private static final long serialVersionUID = -3565291054323770844L;

    /**
     * 工作空间集合
     */
    private List<IdValueMetadata<String, ExecutionChannelEnum>> workspaces = new LinkedList<>();
}
