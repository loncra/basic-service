package io.github.loncra.basic.service.ai.api.domain.metadata.hub.type;

import io.github.loncra.basic.service.ai.api.domain.metadata.plugin.AbstractUserPluginInstallSource;
import io.github.loncra.basic.service.commons.enumerate.ApiKeyModeEnum;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.util.LinkedList;
import java.util.List;

/**
 * MCP 安装 metadata：认证模式与凭据。
 *
 * @author maurice.chen
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class McpUserPluginInstallSource extends AbstractUserPluginInstallSource {

    @Serial
    private static final long serialVersionUID = 4829683157294850312L;

    /**
     * 认证模式取值，
     */
    private ApiKeyModeEnum authMode;

    private List<IdValueMetadata<String, Object>> config = new LinkedList<>();

    /**
     * 用户填写的 API Key，或 OAuth 完成后得到的凭据。本轮安装可空，后续写入。
     */
    //private String key;

    /*@Override
    public PluginTypeEnum getType() {
        return PluginTypeEnum.MCP;
    }*/
}
