package io.github.loncra.basic.service.ai.server.domain.metadata.plugin;

import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallStatusEnum;
import io.github.loncra.framework.commons.id.BasicIdentification;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.time.Instant;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class UserPluginInstallMetadata extends BasicUserPluginMetadata {

    @Serial
    private static final long serialVersionUID = 3755805938721417416L;

    private Instant creationTime = Instant.now();

    /**
     * 状态:10.待授权,20.已激活,30.已禁用
     */
    private PluginInstallStatusEnum status;

    private String exception;

}
