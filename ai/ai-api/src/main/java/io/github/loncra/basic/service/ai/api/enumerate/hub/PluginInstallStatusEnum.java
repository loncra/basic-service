package io.github.loncra.basic.service.ai.api.enumerate.hub;

import io.github.loncra.framework.commons.enumerate.NameValueEnum;
import io.github.loncra.framework.commons.enumerate.basic.ExecuteStatus;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum PluginInstallStatusEnum implements NameValueEnum<Integer> {

    PENDING("待激活", ExecuteStatus.Pending.getValue()),

    ACTIVATED("已激活", ExecuteStatus.Success.getValue()),

    FAILURE("激活失败", ExecuteStatus.Failure.getValue()),
    ;

    private final String name;

    private final Integer value;
}
