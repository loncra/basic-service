package io.github.loncra.basic.service.ai.server.resolver.model;

import io.github.loncra.basic.service.ai.api.domain.metadata.ModelSettingMetadata;
import org.springframework.stereotype.Component;

@Component
public class DeepSeekModelResolver extends AbstractOpenAIChatModelResolver {

    public static final String MODEL_NAME = "deepSeek";

    public static final String BASE_URL = "https://api.deepseek.com";

    @Override
    public boolean support(ModelSettingMetadata model) {
        return MODEL_NAME.equals(model.getManufacturer().getValue());
    }

    @Override
    protected String getModelName() {
        return MODEL_NAME;
    }

    @Override
    protected String getBaseUrl() {
        return BASE_URL;
    }

}
