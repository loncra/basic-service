package io.github.loncra.basic.service.ai.server.resolver.filesystem;

import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;

public interface SourceOfTruthFileSystemResolver {

    ExecutionChannelEnum getChannel();

    AbstractFilesystem getSourceOfTruthFileSystem(BasicAgentExecutionMetadata execution, String relativePath);
}
