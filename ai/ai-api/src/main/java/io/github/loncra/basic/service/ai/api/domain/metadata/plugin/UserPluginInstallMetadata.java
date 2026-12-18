package io.github.loncra.basic.service.ai.api.domain.metadata.plugin;

import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallStatusEnum;
import io.github.loncra.framework.commons.enumerate.basic.YesOrNo;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

@Data
@EqualsAndHashCode(callSuper = true)
public class UserPluginInstallMetadata extends PluginInstallMetadata {

    @Serial
    private static final long serialVersionUID = -3805048271992856091L;

    /***
     * 是否启用
     */
    private YesOrNo enabled;

    /**
     * 插件状态
     */
    private PluginInstallStatusEnum status;

    /**
     * 异常内容
     */
    private String exception;
}
