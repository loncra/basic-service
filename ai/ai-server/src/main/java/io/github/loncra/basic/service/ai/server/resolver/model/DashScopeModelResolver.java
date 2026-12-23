package io.github.loncra.basic.service.ai.server.resolver.model;

import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.extensions.model.dashscope.DashScopeChatModel;
import io.github.loncra.basic.service.ai.api.domain.metadata.ModelSettingMetadata;
import io.github.loncra.basic.service.ai.server.config.AiAppConfig;
import io.github.loncra.basic.service.ai.server.resolver.ModelResolver;
import io.github.loncra.framework.commons.CastUtils;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.xml.BeanDefinitionParserDelegate;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class DashScopeModelResolver implements ModelResolver {

    public static final String MODEL_NAME = "dashScope";

    public static final String MULTIMODAL_MODEL_PATTERNS_KEY = "multimodal-model-patterns";

    private final AiAppConfig aiAppConfig;

    @Override
    public boolean support(ModelSettingMetadata model) {
        return MODEL_NAME.equals(model.getManufacturer().getValue());
    }

    @Override
    public Model resolve(
            ModelSettingMetadata modelSetting,
            Map<String, Object> options
    ) {
        Map<String, Object> config = aiAppConfig.getModelConfig().get(MODEL_NAME);
        String apiKey = config.getOrDefault(BeanDefinitionParserDelegate.KEY_ATTRIBUTE, StringUtils.EMPTY).toString();

        DashScopeChatModel.Builder builder;
        if (Objects.isNull(options)) {
            builder = DashScopeChatModel.builder()
                    .apiKey(apiKey)
                    .enableSearch(false)
                    .enableThinking(false)
                    .modelName(modelSetting.getModel());
        } else {
            Object defaults = modelSetting.getMetadata().getOrDefault(ModelSettingMetadata.MODEL_DEFAULT_OPTIONS_KEY, new LinkedHashMap<>());

            GenerateOptions generateOptions = buildGenerateOptions(
                    CastUtils.convertValue(defaults, CastUtils.MAP_TYPE_REFERENCE),
                    options
            );

            builder = DashScopeChatModel.builder()
                    .apiKey(apiKey)
                    .modelName(modelSetting.getModel())
                    //.enableSearch(true)
                    .enableThinking(Objects.nonNull(generateOptions.getThinkingBudget()))
                    .defaultOptions(generateOptions);
        }
        Object multimodalModelPatterns = config.get(MULTIMODAL_MODEL_PATTERNS_KEY);
        if (Objects.nonNull(multimodalModelPatterns)) {
            Map<String, Object> map = CastUtils.convertValue(multimodalModelPatterns, CastUtils.MAP_TYPE_REFERENCE);
            builder.multimodalModelPatterns(map.values().stream().map(Object::toString).toList());
        }

        return builder.build();
    }
}
