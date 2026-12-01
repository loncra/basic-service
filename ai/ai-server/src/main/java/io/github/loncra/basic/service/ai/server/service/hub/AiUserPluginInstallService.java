package io.github.loncra.basic.service.ai.server.service.hub;

import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallStatusEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginInstallWorkspaceScopeEnum;
import io.github.loncra.basic.service.ai.api.enumerate.hub.PluginTypeEnum;
import io.github.loncra.basic.service.ai.server.dao.hub.AiUserPluginInstallDao;
import io.github.loncra.basic.service.ai.server.domain.body.UserPluginRequestBody;
import io.github.loncra.basic.service.ai.server.domain.entity.hub.AiUserPluginInstallEntity;
import io.github.loncra.basic.service.ai.server.domain.metadata.plugin.UserPluginInstallMetadata;
import io.github.loncra.basic.service.commons.constants.PrincipalDetailsConstants;
import io.github.loncra.basic.service.commons.enumerate.OwnershipEnum;
import io.github.loncra.basic.service.commons.enumerate.ResourceSourceEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.tenant.holder.TenantContextHolder;
import io.github.loncra.framework.mybatis.plus.service.BasicService;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import io.github.loncra.framework.spring.security.core.entity.AuditAuthenticationSuccessDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 *
 * tb_ai_user_plugin_install 的业务逻辑
 *
 * <p>Table: tb_ai_user_plugin_install - 用户广场插件统一安装关联</p>
 *
 * @author maurice.chen
 * @see AiUserPluginInstallEntity
 * @since 2026-08-04 09:21:08
 */
@Service
@RequiredArgsConstructor
public class AiUserPluginInstallService extends BasicService<AiUserPluginInstallDao, AiUserPluginInstallEntity> {

    public List<AiUserPluginInstallEntity> findByPrincipal(
            AuditAuthenticationToken token
    ) {
        return findByPrincipal(token, null, null);
    }

    /**
     * 按归属查未禁用的安装行：个人 = principal 维度（仅本人）；企业 = tenantId 维度（对全体成员可见）
     */
    public List<AiUserPluginInstallEntity> findByPrincipal(
            AuditAuthenticationToken token,
            OwnershipEnum ownership,
            PluginTypeEnum targetType
    ) {
        LambdaQueryChainWrapper<AiUserPluginInstallEntity> query = lambdaQuery()
                .eq(AiUserPluginInstallEntity::getOwnership, ownership);
        if (OwnershipEnum.ENTERPRISE.equals(ownership)) {

            String enterpriseId = PrincipalDetailsConstants.getEnterpriseId(token);
            query.eq(AiUserPluginInstallEntity::getTenantId, enterpriseId);
        } else if (OwnershipEnum.USER.equals(ownership)) {
            query.eq(AiUserPluginInstallEntity::getPrincipal, token.getName());
        }

        if (Objects.nonNull(targetType)) {
            query.eq(AiUserPluginInstallEntity::getType, targetType);
        }

        return query.list();
    }

    public List<AiUserPluginInstallEntity> findActivatedInstalls(
            PluginTypeEnum targetType,
            AuditAuthenticationToken token
    ) {
        Map<String, AiUserPluginInstallEntity> effective = new LinkedHashMap<>();

        if (ResourceSourceEnum.ENTERPRISE_SOURCE_VALUE.equals(token.getType())) {
            LambdaQueryChainWrapper<AiUserPluginInstallEntity> query = lambdaQuery()
                    .eq(AiUserPluginInstallEntity::getStatus, PluginInstallStatusEnum.ACTIVATED)
                    .eq(AiUserPluginInstallEntity::getTenantId, TenantContextHolder.get().getId())
                    .eq(AiUserPluginInstallEntity::getOwnership, OwnershipEnum.ENTERPRISE);
            if (Objects.nonNull(targetType)) {
                query.eq(AiUserPluginInstallEntity::getType, targetType);
            }
            query.list()
                    .forEach(s -> effective.put(s.getPackageId().toString(), s));
        }

        LambdaQueryChainWrapper<AiUserPluginInstallEntity> query = lambdaQuery()
                .ne(AiUserPluginInstallEntity::getStatus, PluginInstallStatusEnum.DISABLED)
                .eq(AiUserPluginInstallEntity::getOwnership, OwnershipEnum.USER)
                .eq(AiUserPluginInstallEntity::getPrincipal, token.getName());
        if (Objects.nonNull(targetType)) {
            query.eq(AiUserPluginInstallEntity::getType, targetType);
        }
        query.list()
                .forEach(s -> effective.putIfAbsent(s.getPackageId().toString(), s));

        return effective.values().stream()
                .toList();
    }

    public AiUserPluginInstallEntity getByPrincipal(
            AuditAuthenticationToken token,
            UserPluginRequestBody body
    ) {
        LambdaQueryChainWrapper<AiUserPluginInstallEntity> query = lambdaQuery()
                .eq(AiUserPluginInstallEntity::getOwnership, body.getOwnership())
                .eq(AiUserPluginInstallEntity::getType, body.getType())
                .eq(AiUserPluginInstallEntity::getPackageId, body.getPackageId());
        if (OwnershipEnum.ENTERPRISE.equals(body.getOwnership())) {
            query.eq(AiUserPluginInstallEntity::getTenantId, PrincipalDetailsConstants.getEnterpriseId(token));
        } else if (OwnershipEnum.USER.equals(body.getOwnership())) {
            query.eq(AiUserPluginInstallEntity::getPrincipal, token.getName());
        }

        return query.one();
    }
}
