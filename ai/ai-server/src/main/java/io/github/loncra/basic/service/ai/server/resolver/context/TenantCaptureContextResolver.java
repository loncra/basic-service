package io.github.loncra.basic.service.ai.server.resolver.context;

import io.github.loncra.basic.service.ai.server.resolver.CaptureContextResolver;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.tenant.TenantContext;
import io.github.loncra.framework.commons.tenant.holder.TenantContextHolder;
import org.springframework.stereotype.Component;

@Component
public class TenantCaptureContextResolver implements CaptureContextResolver
{
    @Override
    public Object getContext() {
        return TenantContextHolder.get();
    }

    @Override
    public void setContext(Object context) {
        TenantContextHolder.set(CastUtils.cast(context));
    }

    @Override
    public void clearContext(Object context) {
        if (context == null) {
            TenantContextHolder.clear();
        } else {
            setContext(context);
        }
    }

    @Override
    public Class<?> getContextClass() {
        return TenantContext.class;
    }
}
