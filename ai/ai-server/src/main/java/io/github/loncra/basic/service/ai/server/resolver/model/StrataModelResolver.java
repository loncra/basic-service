package io.github.loncra.basic.service.ai.server.resolver.model;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StrataModelResolver extends AbstractOpenAIChatModelResolver {

    public static final String MODEL_NAME = "strata";

    public static final String BASE_URL = "http://127.0.0.1:47831/v1";

    @Override
    protected String getModelName() {
        return MODEL_NAME;
    }

    @Override
    protected String getBaseUrl() {
        return BASE_URL;
    }
}
