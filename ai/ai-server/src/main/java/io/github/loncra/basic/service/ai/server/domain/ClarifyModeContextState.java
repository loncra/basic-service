package io.github.loncra.basic.service.ai.server.domain;

import io.agentscope.core.state.State;
import io.github.loncra.basic.service.ai.api.enumerate.ClarifyModeStatusEnum;
import io.github.loncra.framework.commons.id.StringIdEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.util.LinkedList;
import java.util.List;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class ClarifyModeContextState extends StringIdEntity implements State {

    private ClarifyModeStatusEnum status = ClarifyModeStatusEnum.READY;

    private List<ClarifyAskRecord> questions = new LinkedList<>();

    private int maxClarifyRounds;

    private int maxQuestionsPerAsk;
}
