package io.github.loncra.basic.service.ai.server.domain.entity.hub;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.PluginPackageMetadata;
import io.github.loncra.basic.service.ai.api.domain.metadata.hub.type.McpUserPluginInstallSource;
import io.github.loncra.basic.service.ai.server.domain.metadata.McpPackageMetadata;
import io.github.loncra.basic.service.commons.enumerate.ApiKeyModeEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.TimeProperties;
import io.github.loncra.framework.commons.enumerate.basic.YesOrNo;
import io.github.loncra.framework.mybatis.handler.JacksonJsonTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.ibatis.type.Alias;

import java.io.Serial;
import java.util.LinkedHashMap;
import java.util.Map;


/**
 * <p>Table: tb_ai_mcp_package - MCP 连接器目录</p>
 *
 * @author maurice.chen
 *
 * @since 2026-08-04 09:21:08
 */
@Data
@NoArgsConstructor
@Alias("aiMcpPackage")
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_ai_mcp_package", autoResultMap = true)
public class AiMcpPackageEntity extends PluginPackageMetadata {

    @Serial
    private static final long serialVersionUID = -2090744811869914214L;

    public static final String CLIENT_FIELD = "client";

    public static final String AUTH_CONFIG_KEY = "authConfig";

    public static final String POSITION_KEY = "position";

    public static final String CLARIFY_POLICIES_KEY = "clarifyPolicies";

    /**
     * 认证模式: 10. OAuth, 20. apiKey
     */
    private ApiKeyModeEnum authMode;

    @TableField(typeHandler = JacksonJsonTypeHandler.class)
    private TimeProperties initializeTimeout;

    /**
     * 是否动态激活：0.建连直接激活 tools; 1.伴生 Skill+按需激活
     */
    private YesOrNo dynamicActivation;

    public McpPackageMetadata obtainMetadata() {
        return CastUtils.convertValue(getMetadata(), McpPackageMetadata.class);
    }

    /**
     * 把安装凭据放到包 {@code authConfig.position} 对应的传输配置键下，
     * 供 {@code configDefaultValue} 写入 headers / queryParams / env / args。
     */
    public Map<String, Object> obtainClientDefaultConfig(Map<String, Object> installMetadata) {
        Map<String, Object> config = new LinkedHashMap<>();
        if (ApiKeyModeEnum.NONE.equals(authMode) || MapUtils.isEmpty(installMetadata) || MapUtils.isEmpty(getMetadata())) {
            return config;
        }

        McpUserPluginInstallSource source = CastUtils.convertValue(installMetadata, McpUserPluginInstallSource.class);
        if (source == null || CollectionUtils.isEmpty(source.getConfig())) {
            return config;
        }

        Object authConfig = getMetadata().get(AUTH_CONFIG_KEY);
        if (authConfig == null) {
            return config;
        }

        Map<String, Object> authMap = CastUtils.convertValue(authConfig, CastUtils.MAP_TYPE_REFERENCE);
        if (MapUtils.isEmpty(authMap) || authMap.get(POSITION_KEY) == null) {
            return config;
        }

        config.put(authMap.get(POSITION_KEY).toString(), source.getConfig());
        return config;
    }
}