package io.github.loncra.basic.service.ai.server.domain.body;

import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.BasicPluginWorkspaceMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.PluginInstallMetadata;
import io.github.loncra.framework.commons.enumerate.basic.YesOrNo;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.util.LinkedList;
import java.util.List;

/**
 * 用户安装或卸载广场插件范围
 *
 * @author maurice.chen
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class UserPluginRequestBody extends PluginInstallMetadata implements Serializable {

    @Serial
    private static final long serialVersionUID = 6192837465019283746L;

    private YesOrNo enabled = YesOrNo.Yes;

    /**
     * 指定工作空间时必填；全部范围忽略。
     */
    private List<BasicPluginWorkspaceMetadata> workspaces = new LinkedList<>();
}
