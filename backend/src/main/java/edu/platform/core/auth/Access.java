package edu.platform.core.auth;

/**
 * 由拦截器从数据库恢复的本次请求身份。业务接口只接收这个请求属性，
 * 不信任客户端提交的角色、学校或班级作为授权依据。
 */
public record Access(long userId, long authVersion, long grantId, String roleCode,
                     long orgId, boolean mustChangePassword, Identity identity) {
    public static final String ATTRIBUTE = "platformAccess";
}
