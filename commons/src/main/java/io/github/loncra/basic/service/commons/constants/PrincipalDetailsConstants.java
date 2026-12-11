package io.github.loncra.basic.service.commons.constants;

import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.exception.SystemException;
import io.github.loncra.framework.commons.id.metadata.IdNameMetadata;
import io.github.loncra.framework.commons.tenant.TenantEntity;
import io.github.loncra.framework.security.audit.AuditPrincipal;
import io.github.loncra.framework.spring.security.core.authentication.token.AuditAuthenticationToken;
import io.github.loncra.framework.spring.security.core.entity.AuditAuthenticationSuccessDetails;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.security.authentication.AbstractAuthenticationToken;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * spring security 用户明细常量，对应 {@link AbstractAuthenticationToken#getDetails()} 的 key
 *
 * @author maurice.chen
 */
public interface PrincipalDetailsConstants {

    /**
     * 是否新用户
     */
    String NEW_USER_KEY = "isNew";

    /**
     * 真实姓名
     */
    String REAL_NAME_KEY = "realName";

    /**
     * 昵称
     */
    String NICKNAME_KEY = "nickname";

    /**
     * 电子邮箱
     */
    String EMAIL_KEY = "email";

    /**
     * 是否校验邮箱
     */
    String EMAIL_VERIFIED_KEY = "emailVerified";

    /**
     * 手机号码
     */
    String PHONE_NUMBER_KEY = "phoneNumber";

    /**
     * 手机号码是否验证码
     */
    String PHONE_NUMBER_VERIFIED_KEY = "phoneNumberVerified";

    /**
     * 性别
     */
    String GENDER_KEY = "gender";

    /**
     * 头像
     */
    String AVATAR_KEY = "avatar";

    /**
     * 备注
     */
    String REMARK_KEY = "remark";

    String GROUP_INFO_KEY = "groupsInfo";

    String USERNAME_KEY = "username";

    String USER_INITIALIZATION_METADATA_KEY = "initialization";

    String PRINCIPAL_KEY = "principal";

    String SYSTEM_NAME_KEY = "systemName";

    String ENTERPRISE_KEY = "enterprise";

    //String ENTERPRISE_ID_KEY = "enterpriseId";

    String TERMINAL_KEY = "terminal";

    /**
     * 企业管理员（owner）的 authority；授予侧为 EnterpriseMemberRoleEnum.SECURITY_ROLE_PREFIX + OWNER 拼接，
     * 修改该串需与 auth 授予链、前端 usePluginInstallActions 三处同步
     */
    String ENTERPRISE_OWNER_AUTHORITY = "ROLE_ENTERPRISE_OWNER";

    /**
     * 判断 token 是否持有企业管理员（owner）authority
     */
    static boolean isEnterpriseOwner(AuditAuthenticationToken token) {
        return token.getAuthorities().stream()
                .anyMatch(a -> ENTERPRISE_OWNER_AUTHORITY.equals(a.getAuthority()));
    }

    static void equals(
            AuditPrincipal source,
            AuditAuthenticationToken target
    ) {
        equals(source, target, "ID 为 [" + target.getSecurityPrincipal()
                .getId() + "] 的用户操作不属于自己的数据");
    }

    static void equals(
            AuditPrincipal source,
            AuditAuthenticationToken target,
            String message
    ) {
        contains(List.of(source), target, message);
    }

    static void equals(
            AuditPrincipal source,
            AuditPrincipal target
    ) {
        equals(source, target, "ID 为 [" + target.getPrincipal() + "] 的用户操作不属于自己的数据");
    }

    static void equals(
            AuditPrincipal source,
            AuditPrincipal target,
            String message
    ) {
        contains(List.of(source), target, message);
    }

    static void contains(
            List<AuditPrincipal> sources,
            AuditAuthenticationToken target
    ) {
        contains(sources, target, "ID 为 [" + target.getName() + "] 的用户操作不属于自己的数据");
    }

    static void contains(
            List<AuditPrincipal> sources,
            AuditAuthenticationToken target,
            String message
    ) {
        SystemException.isTrue(
                sources.stream()
                        .anyMatch(t -> Strings.CS.equals(t.getPrincipal(), target.getName())),
                message
        );
    }

    static void contains(
            List<AuditPrincipal> sources,
            AuditPrincipal target
    ) {
        contains(sources, target, "ID 为 [" + target.getPrincipal() + "] 的用户操作不属于自己的数据");
    }

    static void contains(
            List<AuditPrincipal> sources,
            AuditPrincipal target,
            String message
    ) {
        SystemException.isTrue(
                sources.stream().anyMatch(t -> Strings.CS.equals(t.getPrincipal(), target.getPrincipal())),
                message
        );
    }

    static String getPrincipalName(Map<String, Object> principal) {
        return Objects.toString(
                principal.get(REAL_NAME_KEY),
                principal.getOrDefault(NICKNAME_KEY,principal.getOrDefault(USERNAME_KEY, StringUtils.EMPTY)).toString());
    }

    static String getPrincipalName(AuditAuthenticationToken token) {
        AuditAuthenticationSuccessDetails details = CastUtils.cast(token.getDetails());
        return Objects.toString(
                details.getMetadata().get(REAL_NAME_KEY),
                Objects.toString(details.getMetadata().get(NICKNAME_KEY), token.getName())
        );
    }

    static String getTerminal(AuditAuthenticationToken token) {
        AuditAuthenticationSuccessDetails details = CastUtils.cast(token.getDetails());
        return details.getMetadata().get(TERMINAL_KEY).toString();
    }

    static IdNameMetadata getEnterprise(AuditAuthenticationToken token) {
        AuditAuthenticationSuccessDetails details = CastUtils.cast(token.getDetails());
        return CastUtils.convertValue(details.getMetadata().get(ENTERPRISE_KEY), IdNameMetadata.class);
    }

    static String getTenantId(AuditAuthenticationToken token) {
        AuditAuthenticationSuccessDetails details = CastUtils.cast(token.getDetails());
        return details.getMetadata().get(TenantEntity.TENANT_ID_FIELD).toString();
    }

    /*static String getEnterpriseId(AuditAuthenticationToken token) {
        AuditAuthenticationSuccessDetails details = CastUtils.cast(token.getDetails());
        return details.getMetadata()
                .get(PrincipalDetailsConstants.ENTERPRISE_ID_KEY)
                .toString();
    }*/
}
