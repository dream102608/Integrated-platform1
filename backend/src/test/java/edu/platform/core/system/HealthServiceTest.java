package edu.platform.core.system;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;

class HealthServiceTest {
    @Test
    void reportsDatabaseDownWithoutThrowing() {
        HealthMapper down = () -> {
            throw new DataRetrievalFailureException("down");
        };
        assertFalse(new HealthService(down).databaseAvailable());
        assertTrue(new HealthService(() -> 1).databaseAvailable());
    }
}
