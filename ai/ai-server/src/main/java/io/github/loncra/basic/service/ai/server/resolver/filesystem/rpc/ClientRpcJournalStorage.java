package io.github.loncra.basic.service.ai.server.resolver.filesystem.rpc;

import io.agentscope.core.journal.AtomicJournalStorage;
import io.agentscope.core.journal.JournalException;
import io.github.loncra.basic.service.ai.server.enumerate.agent.RpcFilesystemOperationEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.RestResult;
import org.apache.commons.lang3.StringUtils;

import java.util.*;

final class ClientRpcJournalStorage implements AtomicJournalStorage {

    private final ClientRpcSandboxFilesystem filesystem;

    ClientRpcJournalStorage(ClientRpcSandboxFilesystem filesystem) {
        this.filesystem = filesystem;
    }

    @Override
    public Value read(String path) {
        Map<String, Object> data = call(RpcFilesystemOperationEnum.JOURNAL_READ, Map.of("key", path));
        return toValue(data);
    }

    @Override
    public Map<String, Value> readAll(Collection<String> paths) {
        Map<String, Object> data = call(RpcFilesystemOperationEnum.JOURNAL_READ_ALL, Map.of("keys", List.copyOf(paths)));
        Map<String, Object> values = map(data.get("values"));
        Map<String, Value> result = new LinkedHashMap<>();
        values.forEach((key, value) -> {
            Value decoded = toValue(map(value));
            if (decoded != null) {
                result.put(key, decoded);
            }
        });
        return result;
    }

    @Override
    public List<String> listPaths(String prefix) {
        Map<String, Object> data = call(RpcFilesystemOperationEnum.JOURNAL_LIST, Map.of("prefix", prefix == null ? "" : prefix));
        Object paths = data.get("paths");
        if (!(paths instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(String::valueOf).toList();
    }

    @Override
    public boolean compareAndSet(String path, long expectedVersion, byte[] bytes) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("key", path);
        params.put("expectedVersion", expectedVersion);
        params.put("contentBase64", Base64.getEncoder().encodeToString(bytes == null ? new byte[0] : bytes));
        Map<String, Object> data = call(RpcFilesystemOperationEnum.JOURNAL_CAS, params);
        return Boolean.TRUE.equals(data.get("updated"));
    }

    private Map<String, Object> call(RpcFilesystemOperationEnum operation, Map<String, Object> params) {
        RestResult<Object> result = filesystem.invoke(operation, params);
        if (!result.isSuccess()) {
            throw new JournalException(StringUtils.defaultIfBlank(result.getMessage(), "客户端 journal 请求失败"));
        }
        return map(result.getData());
    }

    private static Value toValue(Map<String, Object> data) {
        if (data == null || data.isEmpty() || data.get("version") == null) {
            return null;
        }
        long version = data.get("version") instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(data.get("version")));
        byte[] bytes = Base64.getDecoder().decode(String.valueOf(data.getOrDefault("contentBase64", "")));
        return new Value(version, bytes);
    }

    private static Map<String, Object> map(Object value) {
        if (value == null) {
            return Map.of();
        }
        return CastUtils.convertValue(value, CastUtils.MAP_TYPE_REFERENCE);
    }
}
