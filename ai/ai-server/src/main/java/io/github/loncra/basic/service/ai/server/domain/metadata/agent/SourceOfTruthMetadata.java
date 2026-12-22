package io.github.loncra.basic.service.ai.server.domain.metadata.agent;

import io.agentscope.core.agent.RuntimeContext;
import io.github.loncra.basic.service.ai.api.domain.metadata.agent.BasicSourceOfTruthMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.ExecutionChannelEnum;
import io.github.loncra.basic.service.ai.server.resolver.filesystem.SourceOfTruthFilesystemFactory;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.framework.commons.tenant.TenantEntity;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@AllArgsConstructor(staticName = "of")
public class SourceOfTruthMetadata extends BasicSourceOfTruthMetadata {

    @Serial
    private static final long serialVersionUID = -5707797115218566303L;

    private String deviceIdentified;

    private AuditAuthenticationToken token;

    public RuntimeContext toRuntimeContext() {
        return obtainRuntimeContextBuilder()
                .put(OwnershipEnum.class, getOwnership())
                .put(ExecutionChannelEnum.class, getChannel())
                .build();
    }

    public RuntimeContext.Builder obtainRuntimeContextBuilder() {
        RuntimeContext.Builder builder = RuntimeContext.builder()
                .userId(SourceOfTruthFilesystemFactory.segment(token.getName()));
        if (OwnershipEnum.ENTERPRISE.equals(getOwnership())) {
            String tenantId = SourceOfTruthFilesystemFactory.segment(PrincipalDetailsConstants.getTenantId(token));
            builder.put(TenantEntity.TENANT_ID_FIELD, tenantId);
        }
        return builder;
    }
}
