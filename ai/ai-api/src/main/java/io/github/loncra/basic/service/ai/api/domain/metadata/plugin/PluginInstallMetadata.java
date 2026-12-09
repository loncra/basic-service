package io.github.loncra.basic.service.ai.api.domain.metadata.plugin;

import com.baomidou.mybatisplus.annotation.TableField;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallWorkspaceScopeEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.framework.commons.CacheProperties;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.id.BasicIdentification;
import io.github.loncra.framework.mybatis.handler.JacksonJsonTypeHandler;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.util.DigestUtils;

import java.io.Serial;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Data
@NoArgsConstructor
public class PluginInstallMetadata implements BasicIdentification<String> {

    @Serial
    private static final long serialVersionUID = -4310456152926143578L;

    private String id;

    private Instant creationTime = Instant.now();

    @NotNull
    private PluginTypeEnum type;

    @NotNull
    private Long packageId;

    /**
     * 影响范围:10.所有工作空间, 20.指定工作空间
     */
    @NotNull
    private PluginInstallWorkspaceScopeEnum scope;

    /**
     * 所有权 10.个人,20.企业；全部范围时决定落 principal 行还是 tenant 行，
     * 指定工作空间时须与所选工作空间的归属一致，企业归属仅企业管理员可用
     */
    private OwnershipEnum ownership = OwnershipEnum.USER;


    @TableField(typeHandler = JacksonJsonTypeHandler.class)
    private Map<String, Object> metadata = new LinkedHashMap<>();


    public String getUniqueIdentification() {
        return toUniqueIdentification(this);
    }

    public <T extends AbstractUserPluginInstallSource> T obtainMetadata() {
        if (Objects.isNull(getType()) || MapUtils.isEmpty(getMetadata())) {
            return null;
        }
        return CastUtils.cast(CastUtils.convertValue(getMetadata(), getType().getTargetClass()));
    }

    public static String toUniqueIdentification(PluginInstallMetadata pluginMetadata) {
        String separator = String.join(
                CacheProperties.DEFAULT_SEPARATOR,
                pluginMetadata.getOwnership().getValue().toString(),
                Objects.toString(pluginMetadata.getOwnership().getValue(), StringUtils.EMPTY),
                pluginMetadata.getType().getValue(),
                Objects.toString(pluginMetadata.getPackageId(), StringUtils.EMPTY)

        );
        return DigestUtils.md5DigestAsHex(separator.getBytes(StandardCharsets.UTF_8));
    }
}
