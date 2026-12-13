package io.github.loncra.basic.service.ai.server.resolver.context;

import io.github.loncra.basic.service.ai.server.resolver.CaptureContextResolver;
import io.github.loncra.framework.commons.CastUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class SpringSecurityCaptureContextResolver implements CaptureContextResolver {

    @Override
    public Object getContext() {
        return SecurityContextHolder.getContext();
    }

    @Override
    public void setContext(Object context) {
        SecurityContextHolder.setContext(CastUtils.cast(context));
    }

    @Override
    public void clearContext(Object context) {
        if (context == null) {
            SecurityContextHolder.clearContext();
        } else {
            setContext(context);
        }
    }

    @Override
    public Class<?> getContextClass() {
        return SecurityContext.class;
    }
}
