package io.github.loncra.basic.service.ai.server.resolver;

import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.auth.api.enumerate.TerminalTypeEnum;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;

import java.util.List;

public interface AgentExecuteChannelResolver {

    ExecutionChannelEnum getChannel();

    List<TerminalTypeEnum> getSupportTerminalTypes();

    List<OwnershipEnum> getOwnerships(AuditAuthenticationToken token);
}
