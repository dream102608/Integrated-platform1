package edu.platform.core.modules;

import edu.platform.core.auth.Access;

/** Optional course integration exposed to modules without leaking course entities or SQL. */
public interface CourseLinkAccess {
    void requireResourceLink(Access actor, long courseId, long resourceOrgId);
}
