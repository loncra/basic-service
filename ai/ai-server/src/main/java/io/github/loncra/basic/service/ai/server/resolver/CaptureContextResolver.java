package io.github.loncra.basic.service.ai.server.resolver;

public interface CaptureContextResolver {

    Object getContext();

    void setContext(Object context);

    void clearContext(Object context);

    Class<?> getContextClass();

    /**
     * 捕获当前上下文的快照，用于写入 Reactor Context。
     *
     * <p>持有可变容器（如 ThreadLocal Map）的实现必须返回副本，避免 Reactor Context
     * 与 ThreadLocal 持有同一引用导致请求间上下文串数据；不可变上下文直接返回自身。
     *
     * @return 上下文快照
     */
    default Object snapshotContext() {
        return getContext();
    }
}
