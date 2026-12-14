package edu.platform.core.system;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
class HealthService {
    private final HealthMapper mapper;

    HealthService(HealthMapper mapper) {
        this.mapper = mapper;
    }

    boolean databaseAvailable() {
        try {
            return mapper.ping() == 1;
        } catch (DataAccessException unavailable) {
            return false;
        }
    }
}
