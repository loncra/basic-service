package io.github.loncra.basic.service.ai.server.resolver.filesystem.rpc;

import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.config.SourceOfTruthConfig;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.SourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemResolver;
import io.github.loncra.basic.service.message.api.service.SocketServiceClient;
import io.github.loncra.basic.service.resource.api.service.AttachmentServiceClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;

@Component
@RequiredArgsConstructor
public class ClientRpcFilesystemSourceOfTruthResolver implements SourceOfTruthFilesystemResolver {

    private final SocketServiceClient socketServiceClient;

    private final AttachmentServiceClient attachmentServiceClient;

    private final SourceOfTruthConfig sourceOfTruthConfig;

    @Override
    public ExecutionChannelEnum getChannel() {
        return ExecutionChannelEnum.CLIENT;
    }

    @Override
    public AbstractFilesystem getSourceOfTruthFileSystem(SourceOfTruthMetadata execution, String relativePath) {
        String path = String.join(AntPathMatcher.DEFAULT_PATH_SEPARATOR, sourceOfTruthConfig.getDataDir(), relativePath);
        return new ClientRpcSandboxFilesystem(socketServiceClient, attachmentServiceClient, execution.getDeviceIdentified(), new RpcFilesystemScope.Store(path));
    }
}
