package io.github.loncra.basic.service.ai.server.domain.body;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.server.domain.entity.hub.WorkspacePluginInstallEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

@Data
@JsonIgnoreProperties("packageId")
@EqualsAndHashCode(callSuper = true)
public class UserPluginInstallResult extends WorkspacePluginInstallEntity {

    @Serial
    private static final long serialVersionUID = -6153209482751034827L;

    @JsonIgnoreProperties({"origin","status", "type", "category", "metadata"})
    private PluginPackageMetadata pluginPackage;
}
