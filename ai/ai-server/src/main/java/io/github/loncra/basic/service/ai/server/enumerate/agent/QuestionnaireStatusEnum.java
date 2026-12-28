package io.github.loncra.basic.service.ai.server.enumerate.agent;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import io.github.loncra.framework.commons.enumerate.NameValueEnum;
import io.github.loncra.framework.commons.enumerate.ValueEnum;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Map;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum QuestionnaireStatusEnum implements NameValueEnum<String> {

    PENDING("待作答", "pending"),

    SUBMITTING("提交中", "submitting"),

    SUBMITTED("已提交", "submitted"),

    EXPIRED("已过期", "expired"),

    ERROR("失败", "error"),

    CANCELLED("已取消", "cancelled"),
    ;

    private final String name;

    private final String value;

    @JsonValue
    public String toJson() {
        return value;
    }

    @JsonCreator
    public static QuestionnaireStatusEnum fromJson(Object raw) {
        String text = textOf(raw);
        QuestionnaireStatusEnum status = ValueEnum.ofEnum(QuestionnaireStatusEnum.class, text, true);
        if (status != null) {
            return status;
        }
        if (text != null) {
            for (QuestionnaireStatusEnum item : values()) {
                if (item.name().equalsIgnoreCase(text) || item.name.equals(text)) {
                    return item;
                }
            }
        }
        throw new IllegalArgumentException("Unknown questionnaire status: " + text);
    }

    static String textOf(Object raw) {
        if (raw instanceof Map<?, ?> map) {
            Object value = map.get(ValueEnum.FIELD_NAME);
            return value == null ? null : value.toString();
        }
        return raw == null ? null : raw.toString();
    }
}
