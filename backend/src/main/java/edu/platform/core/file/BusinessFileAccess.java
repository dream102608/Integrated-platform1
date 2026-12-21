package edu.platform.core.file;

import edu.platform.core.auth.Access;

/** Module-owned authorization for files attached to business records. */
public interface BusinessFileAccess {
    String businessType();
    void requireUpload(Access actor, long businessId);
    void requireRead(Access actor, long businessId);

    /** Called only after the file bytes have passed size and checksum validation. */
    default void recordUse(Access actor, long businessId, String action) {}
}
