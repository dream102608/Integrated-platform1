package edu.platform.core.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import edu.platform.core.auth.CoreIntegrationTest;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class StoredTextRepairTest extends CoreIntegrationTest {
    @Test
    void repairsMojibakeAndKeepsExistingChinese() {
        String broken = new String("教学平台".getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
        jdbc.update("UPDATE sys_org SET org_name=? WHERE id=1", broken);
        assertEquals(1, new StoredTextRepair(jdbc).repair());
        assertEquals("教学平台", jdbc.queryForObject("SELECT org_name FROM sys_org WHERE id=1", String.class));
        assertEquals("示范学校", jdbc.queryForObject("SELECT org_name FROM sys_org WHERE id=2", String.class));
        assertNull(StoredTextRepair.decode("示范学校"));
        assertNull(StoredTextRepair.decode("platform.admin"));
    }
}
