package io.github.loncra.basic.service.ai.api.enumerate.hub;

import io.github.loncra.framework.commons.enumerate.NameValueEnum;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum PluginOrderEnum implements NameValueEnum<Integer> {
    USER("用户级别", 0),
    ENTERPRISE("企业级别", 1),
    WORKSPACE("工作空间级别", 2)
    ;

    private final String name;

    private final Integer value;
}
