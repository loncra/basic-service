package io.github.loncra.basic.service.ai.api.domain.body;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class UserPluginInstallResponseBody implements Serializable {

    @Serial
    private static final long serialVersionUID = -3740236743285087220L;

    private PluginInstallMetadata install;

    private int order;

    @JsonIgnoreProperties({"origin", "status", "type", "category"})
    private PluginPackageMetadata pluginPackage;
}
