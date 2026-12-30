package io.github.loncra.basic.service.ai.server.domain.body.agent.workspace;

import lombok.Data;

@Data
public class AgentWorkspaceNodeBody {
    private String path;
    private String name;
    private boolean dir;
    private Long size;
}
