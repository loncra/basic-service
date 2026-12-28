package io.github.loncra.basic.service.ai.server.enumerate.agent;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import io.github.loncra.framework.commons.enumerate.NameValueEnum;
import io.github.loncra.framework.commons.enumerate.ValueEnum;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum QuestionnaireQuestionTypeEnum implements NameValueEnum<String> {

    SINGLE("单选", "single"),

    MULTIPLE("多选", "multiple"),
    ;

    private final String name;

    private final String value;

    @JsonValue
    public String toJson() {
        return value;
    }

    @JsonCreator
    public static QuestionnaireQuestionTypeEnum fromJson(Object raw) {
        String text = QuestionnaireStatusEnum.textOf(raw);
        QuestionnaireQuestionTypeEnum type = ValueEnum.ofEnum(QuestionnaireQuestionTypeEnum.class, text, true);
        if (type != null) {
            return type;
        }
        if (text != null) {
            for (QuestionnaireQuestionTypeEnum item : values()) {
                if (item.name().equalsIgnoreCase(text) || item.name.equals(text)) {
                    return item;
                }
            }
        }
        throw new IllegalArgumentException("Unknown questionnaire question type: " + text);
    }
}
