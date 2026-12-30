package io.github.loncra.basic.service.ai.server.domain.body.agent.workspace;

import lombok.Data;

@Data
public class AgentWorkspaceContentBody {
    private String path;
    private String content;
    private String encoding;
}
