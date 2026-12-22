package io.github.loncra.basic.service.ai.server.resolver.filesystem;

import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;

public interface SourceOfTruthFilesystemResolver {

    ExecutionChannelEnum getChannel();

    AbstractFilesystem getSourceOfTruthFileSystem(SourceOfTruthMetadata execution, String relativePath);
}
