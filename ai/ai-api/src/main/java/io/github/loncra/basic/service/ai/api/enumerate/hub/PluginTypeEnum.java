package io.github.loncra.basic.service.ai.api.enumerate.hub;

import io.github.loncra.basic.service.ai.api.domain.metadata.hub.type.McpUserPluginInstallSource;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.AbstractUserPluginInstallSource;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.UpdatePolicyUserPluginInstallSource;
import io.github.loncra.framework.commons.enumerate.NameValueEnum;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum PluginTypeEnum implements NameValueEnum<String> {

    SKILL("技能", "skill", UpdatePolicyUserPluginInstallSource.class),

    MCP("MCP", "mcp", McpUserPluginInstallSource.class),

    ;

    private final String name;

    private final String value;

    private final Class<? extends AbstractUserPluginInstallSource> targetClass;
}
