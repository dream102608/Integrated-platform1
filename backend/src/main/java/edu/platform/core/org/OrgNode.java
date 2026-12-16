package edu.platform.core.org;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 按 parentId 组树；授权根即使不在平台顶层也可以独立展示。 */
public record OrgNode(long id, Long parentId, Type orgType, String orgCode, String orgName, String status) {
    public enum Type {
        PLATFORM, SCHOOL, COLLEGE, CLASS;

        Type childType() {
            return switch (this) {
                case PLATFORM -> SCHOOL;
                case SCHOOL -> COLLEGE;
                case COLLEGE -> CLASS;
                case CLASS -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "班级不能添加下级组织");
            };
        }
    }
}
