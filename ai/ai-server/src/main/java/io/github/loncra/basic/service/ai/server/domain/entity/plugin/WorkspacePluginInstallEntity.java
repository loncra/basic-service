package io.github.loncra.basic.service.ai.server.domain.entity.plugin;

import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.BasicPluginWorkspaceMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.util.LinkedList;
import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class WorkspacePluginInstallEntity extends PluginInstallMetadata {

    @Serial
    private static final long serialVersionUID = -3565291054323770844L;

    /**
     * 工作空间集合
     */
    private List<BasicPluginWorkspaceMetadata> workspaces = new LinkedList<>();
}
