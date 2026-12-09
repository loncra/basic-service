package io.github.loncra.basic.service.ai.api.domain.metadata.plugin;

import io.github.loncra.basic.service.commons.enumerate.UpdatePolicyEnum;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class UpdatePolicyUserPluginInstallSource extends AbstractUserPluginInstallSource {

    @Serial
    private static final long serialVersionUID = 2476945776271812908L;

    /**
     * 锁定的 semver
     */
    private String releaseVersion;
    /**
     * Release 内容指纹
     */
    private String contentHash;

    /**
     * 安装时从包上拷贝的更新策略
     */
    private UpdatePolicyEnum updatePolicy;
}
