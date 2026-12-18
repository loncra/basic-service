package io.github.loncra.basic.service.ai.server.resolver.model;

import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import io.agentscope.extensions.model.openai.formatter.OpenAIChatFormatter;
import io.github.loncra.basic.service.ai.api.domain.metadata.ModelSettingMetadata;
import io.github.loncra.basic.service.ai.server.config.AiAppConfig;
import io.github.loncra.basic.service.ai.server.resolver.ModelResolver;
import io.github.loncra.framework.commons.CastUtils;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Component
@Setter(onMethod_ = {@Autowired})
public abstract class AbstractOpenAIChatModelResolver implements ModelResolver {

    protected AiAppConfig aiAppConfig;

    @Override
    public boolean support(ModelSettingMetadata model) {
        return getModelName().equals(model.getManufacturer().getValue());
    }

    protected abstract String getModelName();

    protected abstract String getBaseUrl();

    @Override
    public Model resolve(
            ModelSettingMetadata modelSetting,
            Map<String, Object> options
    ) {
        Model model;
        if (Objects.isNull(options)) {
            model = OpenAIChatModel.builder()
                    .apiKey(aiAppConfig.getKey().get(getModelName()))
                    .modelName(modelSetting.getModel())
                    .baseUrl(getBaseUrl())
                    .formatter(new OpenAIChatFormatter())
                    .build();
        } else {
            Object defaults = modelSetting.getMetadata()
                    .getOrDefault(ModelSettingMetadata.MODEL_DEFAULT_OPTIONS_KEY, new LinkedHashMap<>());

            GenerateOptions generateOptions = buildGenerateOptions(
                    CastUtils.convertValue(defaults, CastUtils.MAP_TYPE_REFERENCE),
                    options
            );

            model = OpenAIChatModel.builder()
                    .apiKey(aiAppConfig.getKey().get(getModelName()))
                    .modelName(modelSetting.getModel())
                    .baseUrl(getBaseUrl())
                    .generateOptions(generateOptions)
                    .formatter(new OpenAIChatFormatter())
                    .build();
        }

        return model;
    }
}
