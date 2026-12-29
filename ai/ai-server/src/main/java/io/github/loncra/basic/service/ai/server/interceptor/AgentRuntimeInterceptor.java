package io.github.loncra.basic.service.ai.server.interceptor;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.Msg;
import io.github.loncra.basic.service.ai.server.domain.entity.agent.AgentMessageEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.AbstractAssistantMessageContentMetadata;
import io.github.loncra.basic.service.ai.server.domain.metadata.agent.AgentExecutionMetadata;

import java.util.List;

/**
 * agent 运行时拦截器
 *
 * @author maurice.chen
 */
public interface AgentRuntimeInterceptor {

    /**
     * 执行 agent 前触发此方法，如果返回的内容不为空，按照当前的 Msg 提交给 agentScope 处理
     *
     * @param execution agent 执行上下文
     * @return agent 执行前返回的 Msg
     */
    default Msg preExecute(
            AgentExecutionMetadata execution
    ) {
        return null;
    }

    /**
     * 拒绝之前的助手消息里存在待确认的数据内容
     *
     * @param execution         agent 执行上下文
     * @param runtimeContext 完整的 agentScope 运行时上下文
     * @param previousAssistant 上一条助手消息
     */
    default Msg rejectPreviousAssistant(
            AgentExecutionMetadata execution,
            RuntimeContext runtimeContext,
            AgentMessageEntity previousAssistant
    ) {
        return null;
    }

    /**
     * agentScope 的 agent.streamEvents 执行完成后的手续处理
     *
     * @param execution agent 执行上下文
     * @return 后续处理的响应实现内容
     */
    default List<AbstractAssistantMessageContentMetadata> postEventsStream(
            AgentExecutionMetadata execution
    ) {
        return List.of();
    }
}
