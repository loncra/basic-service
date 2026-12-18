package io.github.loncra.basic.service.ai.api.domain.body;

import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.util.LinkedList;
import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class WorkspacePluginInstallResponseBody extends PluginInstallMetadata {

    @Serial
    private static final long serialVersionUID = -3565291054323770844L;

    /**
     * 工作空间集合
     */
    private List<PluginInstallWorkspaceBody> workspaces = new LinkedList<>();
}
