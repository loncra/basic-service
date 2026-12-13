package io.github.loncra.basic.service.ai.server.resolver.context;

import io.github.loncra.basic.service.ai.server.resolver.CaptureContextResolver;
import io.github.loncra.framework.commons.CastUtils;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
public class ThreadLocalCaptureContextResolver implements CaptureContextResolver {

    private static final ThreadLocal<Map<Object, Object>> THREAD_LOCAL = ThreadLocal.withInitial(HashMap::new);

    public static void setContext(Object key, Object value) {
        THREAD_LOCAL.get().put(key, value);
    }

    public static Object getContext(Object key) {
        return THREAD_LOCAL.get().get(key);
    }

    @Override
    public Map<Object, Object> getContext() {
        return THREAD_LOCAL.get();
    }

    @Override
    public void setContext(Object context) {
        Map<Object, Object> map = CastUtils.cast(context);
        THREAD_LOCAL.set(map);
    }

    @Override
    public void clearContext(Object context) {
        THREAD_LOCAL.remove();
    }

    @Override
    public Class<Map<Object, Object>> getContextClass() {
        return CastUtils.cast(Map.class);
    }

    /**
     * 返回 ThreadLocal Map 的副本，避免 Reactor Context 与 ThreadLocal 共享同一引用。
     */
    @Override
    public Map<Object, Object> snapshotContext() {
        Map<Object, Object> current = THREAD_LOCAL.get();
        return new HashMap<>(current);
    }
}
