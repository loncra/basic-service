package io.github.loncra.basic.service.ai.server.utils;

import io.github.loncra.basic.service.ai.server.resolver.CaptureContextResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.context.ContextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

@Component
public class ReactorContextUtils {

    private static List<CaptureContextResolver> CAPTURE_CONTEXT_RESOLVERS = new ArrayList<>();

    @Autowired
    public void setCaptureContextResolvers(List<CaptureContextResolver> captureContextResolvers) {
        CAPTURE_CONTEXT_RESOLVERS = captureContextResolvers;
    }

    public static <T> Flux<T> deferContextual(Flux<T> block) {
        return Flux.deferContextual(ctxView -> captureContext(block));
    }

    public static <T> Flux<T> deferContextual(Map<Object, Object> capture,  Flux<T> block) {
        return Flux.deferContextual(ctxView -> captureContext(block, capture));
    }

    public static <T> Flux<T> captureContext(Flux<T> source) {
        return captureContext(source, null);
    }

    public static <T> Flux<T> captureContext(Flux<T> source, Map<Object, Object> capture) {
        Flux<T> result = source;
        for (CaptureContextResolver resolver : CAPTURE_CONTEXT_RESOLVERS) {
            result = result.contextWrite(c -> c.put(resolver.getContextClass(), resolver.snapshotContext()));
        }
        if (capture != null && !capture.isEmpty()) {
            for (Map.Entry<Object, Object> entry : capture.entrySet()) {
                result = result.contextWrite(c -> c.put(entry.getKey(), entry.getValue()));
            }
        }
        return result;
    }

    public static <T> Mono<T> monoWithContext(ContextView ctxView, Supplier<T> block) {
        return Mono.fromSupplier(() -> {
            Map<Class<?>, Object> contexts = fromContextView(ctxView);

            try {
                return block.get();
            } finally {
                contexts.forEach((k, v) ->
                    CAPTURE_CONTEXT_RESOLVERS.stream()
                            .filter(r -> r.getContextClass().isAssignableFrom(k))
                            .forEach(r -> r.clearContext(v))
                );
            }
        });
    }

    public static <T> Flux<T> fluxWithContext(ContextView ctxView, Supplier<Flux<T>> block) {
        return Flux.defer(() -> {
            Map<Class<?>, Object> contexts = fromContextView(ctxView);

            // 3. 执行 + finally 恢复
            return block.get()
                    .doFinally(signal -> contexts.forEach((k, v) ->
                        CAPTURE_CONTEXT_RESOLVERS.stream()
                                .filter(r -> r.getContextClass().isAssignableFrom(k))
                                .forEach(r -> r.clearContext(v))
                    ));
        });
    }

    private static Map<Class<?>, Object> fromContextView(ContextView ctxView) {
        Map<Class<?>, Object> contexts = new ConcurrentHashMap<>();
        for (CaptureContextResolver resolver : CAPTURE_CONTEXT_RESOLVERS) {
            contexts.put(resolver.getContextClass(), resolver.getContext());
        }

        ctxView.forEach((key, value) ->
                CAPTURE_CONTEXT_RESOLVERS.stream()
                        .filter(r -> key instanceof Class<?> && r.getContextClass().isAssignableFrom((Class<?>) key))
                        .forEach(s -> s.setContext(value))
        );

        return contexts;
    }


}
