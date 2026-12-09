package io.github.loncra.basic.service.ai.api.domain.metadata.plugin;

import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallStatusEnum;
import io.github.loncra.framework.commons.enumerate.basic.YesOrNo;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

@Data
@EqualsAndHashCode(callSuper = true)
public class BasicPluginWorkspaceMetadata extends IdValueMetadata<String, ExecutionChannelEnum>  {

    @Serial
    private static final long serialVersionUID = -8413221926462216690L;

    private PluginInstallStatusEnum status;

    /**
     * 异常内容
     */
    private String exception;

    /***
     * 是否启用
     */
    private YesOrNo enabled = YesOrNo.Yes;
}
