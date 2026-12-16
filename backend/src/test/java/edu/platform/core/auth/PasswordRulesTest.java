package edu.platform.core.auth;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class PasswordRulesTest {
    @Test
    void enforcesLengthBytesAndBlank() {
        assertDoesNotThrow(() -> PasswordRules.check("ChangeMe1"));
        assertThrows(ResponseStatusException.class, () -> PasswordRules.check("short"));
        assertThrows(ResponseStatusException.class, () -> PasswordRules.check("        "));
        assertThrows(ResponseStatusException.class, () -> PasswordRules.check("短"));
        assertThrows(ResponseStatusException.class, () -> PasswordRules.check("密".repeat(30)));
    }
}
