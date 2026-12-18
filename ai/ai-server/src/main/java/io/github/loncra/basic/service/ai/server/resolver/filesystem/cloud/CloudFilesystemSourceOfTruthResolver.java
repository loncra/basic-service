package io.github.loncra.basic.service.ai.server.resolver.filesystem.cloud;

import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.config.SourceOfTruthConfig;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFileSystemResolver;
import io.github.loncra.framework.commons.exception.SystemException;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class CloudFilesystemSourceOfTruthResolver implements SourceOfTruthFileSystemResolver {

    @Getter
    private final SourceOfTruthConfig sourceOfTruthConfig;

    private final List<CloudSourceOfTruthFileSystemResolver> resolvers;

    @Override
    public ExecutionChannelEnum getChannel() {
        return ExecutionChannelEnum.CLOUD;
    }

    public AbstractFilesystem getSourceOfTruthFileSystem(String relativePath) {
        return resolvers.stream()
                .filter(s -> s.getType().equals(sourceOfTruthConfig.getType()))
                .findFirst()
                .orElseThrow(() -> new SystemException("找不到类型为 [" + sourceOfTruthConfig.getType() + "] 的构造器"))
                .getSourceOfTruthFileSystem(sourceOfTruthConfig, relativePath);
    }

    @Override
    public AbstractFilesystem getSourceOfTruthFileSystem(BasicAgentExecutionMetadata execution, String relativePath) {
        return getSourceOfTruthFileSystem(relativePath);
    }
}
