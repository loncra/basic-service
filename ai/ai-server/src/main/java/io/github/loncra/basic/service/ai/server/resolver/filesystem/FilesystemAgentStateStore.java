package io.github.loncra.basic.service.ai.server.resolver.filesystem;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.core.state.ListHashUtil;
import io.agentscope.core.state.State;
import io.agentscope.core.util.JsonUtils;
import io.agentscope.harness.agent.filesystem.AbstractFilesystem;
import io.agentscope.harness.agent.filesystem.model.WriteResult;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.SystemException;

import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * 基于沙箱文件系统实现 AgentStateStore：单个状态写 JSON，列表状态写 JSONL（每行一条）。
 *
 * <p>列表保存采用与 JsonFileAgentStateStore 相同的「哈希 + 行数」判断：纯追加时只序列化新增项，
 * 列表被改写、截断或缺失哈希时全量重写。受 AbstractFilesystem 只有整体写、没有 append 的限制，
 * 追加仍需把旧内容读回后整体写回，省掉的是每条历史消息的重复序列化开销。
 */
public class FilesystemAgentStateStore implements AgentStateStore {

    public static final String AGENT_STATE_KEY = "agent_state";

    /**
     * 与框架一致的分段锁：同一 session 的读写互斥，避免并发 save 重复追加同一批尾部。
     * 固定 256 段，不随 session 数量增长。
     */
    private static final ReentrantLock[] SESSION_LOCKS = new ReentrantLock[256];

    static {
        for (int i = 0; i < SESSION_LOCKS.length; i++) {
            SESSION_LOCKS[i] = new ReentrantLock();
        }
    }

    private final AbstractFilesystem filesystem;

    public FilesystemAgentStateStore(AbstractFilesystem filesystem) {
        this.filesystem = filesystem;
    }

    @Override
    public void save(String userId, String sessionId, String key, State value) {
        SourceOfTruthFilesystemFactory.writeObject(filesystem, SourceOfTruthFilesystemFactory.getStateFile(sessionId, key), value);
    }

    @Override
    public void save(String userId, String sessionId, String key, List<? extends State> values) {
        String path = SourceOfTruthFilesystemFactory.getStateListFile(sessionId, key);
        String hashPath = SourceOfTruthFilesystemFactory.getStateListHashFile(sessionId, key);
        String currentHash = ListHashUtil.computeHash(values);

        ReentrantLock lock = lockFor(sessionId);
        lock.lock();
        try {
            String storedHash = SourceOfTruthFilesystemFactory.readText(filesystem, hashPath);
            String content = SourceOfTruthFilesystemFactory.readText(filesystem, path);
            int existingCount = countLines(content);
            if (ListHashUtil.needsFullRewrite(values, storedHash, existingCount)) {
                String newContent = values.stream()
                        .map(item -> JsonUtils.getJsonCodec().toJson(item))
                        .collect(Collectors.joining(System.lineSeparator()));
                SourceOfTruthFilesystemFactory.writeText(filesystem, path, newContent);
            } else if (values.size() > existingCount) {
                String added = values.subList(existingCount, values.size()).stream()
                        .map(item -> JsonUtils.getJsonCodec().toJson(item))
                        .collect(Collectors.joining(System.lineSeparator()));
                String separator = Objects.isNull(content) || content.isBlank() ? "" : System.lineSeparator();
                SourceOfTruthFilesystemFactory.writeText(filesystem, path, content + separator + added);
            }
            SourceOfTruthFilesystemFactory.writeText(filesystem, hashPath, currentHash);
        } finally {
            lock.unlock();
        }
    }

    /** 统计 JSONL 中非空行数；文件缺失或空白时视为 0 条。 */
    private static int countLines(String content) {
        if (Objects.isNull(content) || content.isBlank()) {
            return 0;
        }
        return (int) content.lines().filter(line -> !line.isBlank()).count();
    }

    private static ReentrantLock lockFor(String sessionId) {
        return SESSION_LOCKS[Math.floorMod(sessionId.hashCode(), SESSION_LOCKS.length)];
    }

    @Override
    public <T extends State> Optional<T> get(String userId, String sessionId, String key, Class<T> type) {
        return Optional.ofNullable(SourceOfTruthFilesystemFactory.readObject(filesystem, SourceOfTruthFilesystemFactory.getStateFile(sessionId, key), type));
    }

    @Override
    public <T extends State> List<T> getList(String userId, String sessionId, String key, Class<T> itemType) {
        String content = SourceOfTruthFilesystemFactory.readText(filesystem, SourceOfTruthFilesystemFactory.getStateListFile(sessionId, key));
        if (Objects.isNull(content) || content.isBlank()) {
            return List.of();
        }
        return content.lines()
                .filter(line -> !line.isBlank())
                .map(line -> SystemException.convertSupplier(() -> CastUtils.getObjectMapper().readValue(line, itemType)))
                .toList();
    }

    @Override
    public boolean exists(String userId, String sessionId) {
        return filesystem.exists(RuntimeContext.empty(), SourceOfTruthFilesystemFactory.getStateSession(sessionId));
    }

    @Override
    public void delete(String userId, String sessionId) {
        WriteResult deleted = filesystem.delete(RuntimeContext.empty(), SourceOfTruthFilesystemFactory.getStateSession(sessionId));
        if (!deleted.isSuccess()) {
            throw new SystemException("删除沙箱目录 [" + SourceOfTruthFilesystemFactory.getStateSession(sessionId) + "] 失败: " + deleted.error());
        }
    }

    @Override
    public void delete(String userId, String sessionId, String key) {
        SourceOfTruthFilesystemFactory.deleteFile(filesystem, SourceOfTruthFilesystemFactory.getStateFile(sessionId, key));
        SourceOfTruthFilesystemFactory.deleteFile(filesystem, SourceOfTruthFilesystemFactory.getStateListFile(sessionId, key));
        SourceOfTruthFilesystemFactory.deleteFile(filesystem, SourceOfTruthFilesystemFactory.getStateListHashFile(sessionId, key));
    }

    @Override
    public Set<String> listSessionIds(String userId) {
        return new LinkedHashSet<>(SourceOfTruthFilesystemFactory.listNames(filesystem, SourceOfTruthFilesystemFactory.STATE_DIR));
    }
}
