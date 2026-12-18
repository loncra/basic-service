package io.github.loncra.basic.service.ai.api.domain.metadata.plugin;

import com.baomidou.mybatisplus.annotation.TableField;
import io.github.loncra.framework.commons.CacheProperties;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.id.BasicIdentification;
import io.github.loncra.framework.mybatis.handler.JacksonJsonTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;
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
@EqualsAndHashCode(callSuper = true)
public class PluginInstallMetadata extends PluginMetadata implements BasicIdentification<String> {

    @Serial
    private static final long serialVersionUID = -4310456152926143578L;

    private String id;

    private Instant creationTime = Instant.now();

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
