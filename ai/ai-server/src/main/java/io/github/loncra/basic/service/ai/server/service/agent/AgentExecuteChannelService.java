package io.github.loncra.basic.service.ai.server.service.agent;

import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.resolver.AgentExecuteChannelResolver;
import io.github.loncra.basic.service.auth.api.enumerate.TerminalTypeEnum;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.framework.commons.enumerate.NameEnum;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.Getter;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Objects;

@Getter
@Setter(onMethod_ = {@Autowired})
public class AgentExecuteChannelService<T extends AgentExecuteChannelResolver> {

    protected List<T> resolvers;

    public T getChannelResolver(
            ExecutionChannelEnum channel
    ) {
        Objects.requireNonNull(channel, "执行通道不能为空");
        return resolvers.stream()
                .filter(s -> s.getChannel().equals(channel))
                .findFirst()
                .orElseThrow(() -> new SystemException("找不到通道 [" + channel + "] 的解析器"));
    }

    public List<T> getChannelResolvers(AuditAuthenticationToken token) {
        TerminalTypeEnum terminal = NameEnum.ofEnum(TerminalTypeEnum.class, PrincipalDetailsConstants.getTerminal(token));
        return resolvers.stream()
                .filter(s -> s.getSupportTerminalTypes().contains(terminal))
                .toList();
    }
}
