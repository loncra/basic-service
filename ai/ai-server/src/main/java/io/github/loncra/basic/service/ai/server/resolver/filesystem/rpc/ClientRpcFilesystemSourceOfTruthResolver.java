package io.github.loncra.basic.service.ai.server.resolver.filesystem.rpc;

import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.config.SourceOfTruthConfig;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.BasicAgentExecutionMetadata;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFileSystemResolver;
import io.github.loncra.basic.service.message.api.service.SocketServiceClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;

@Component
@RequiredArgsConstructor
public class ClientRpcFilesystemSourceOfTruthResolver implements SourceOfTruthFileSystemResolver {

    private final SocketServiceClient socketServiceClient;

    private final SourceOfTruthConfig sourceOfTruthConfig;

    @Override
    public ExecutionChannelEnum getChannel() {
        return ExecutionChannelEnum.CLIENT;
    }

    @Override
    public AbstractFilesystem getSourceOfTruthFileSystem(BasicAgentExecutionMetadata execution, String relativePath) {
        String path = String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, sourceOfTruthConfig.getDataDir(), relativePath);
        return new ClientRpcSandboxFilesystem(socketServiceClient, execution.getDeviceIdentified(), new RpcFilesystemScope.Store(path));
    }
}
