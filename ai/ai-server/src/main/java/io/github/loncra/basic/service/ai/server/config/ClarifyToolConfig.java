package io.github.loncra.basic.service.ai.server.config;

import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@NoArgsConstructor
@EqualsAndHashCode
@ConfigurationProperties("loncra.basic-service.ai.app.clarify")
public class ClarifyToolConfig {

    private int maxRounds = 5;

    private IdValueMetadata<String, String> group = IdValueMetadata.of(
            "system_clarify",
            """
                  Clarify mode tools for gated MCP tools.
                  Call clarify_enter before using a gated MCP tool to start clarification: ask the user at most ONE plain-chat question with A/B/C options when information is missing, or clarify_exit immediately if it is already clear. "
                  Gated MCP tools stay blocked until clarify_exit succeeds.
                  """
    );
}
