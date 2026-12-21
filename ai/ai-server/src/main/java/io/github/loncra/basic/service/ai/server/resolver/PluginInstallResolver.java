package io.github.loncra.basic.service.ai.server.resolver;

import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;

public interface PluginInstallResolver {

    String SOURCE_KEY = "plugin";

    PluginTypeEnum getType();

    PluginPackageMetadata getPluginPackage(Long packageId);

    void install(
            UserPluginInstallMetadata data,
            AbstractFilesystem filesystem
    );
}
