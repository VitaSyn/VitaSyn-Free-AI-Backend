package in.vitasyn.api;

import java.time.Instant;
import java.util.Map;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {
    private final JdbcTemplate jdbc;

    public HealthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/")
    @Cacheable(cacheNames = "api-metadata", key = "'root'")
    public Map<String, Object> root() {
        return Map.of(
                "name", "VitaSyn Free AI API",
                "company", "VitaSyn Pvt Ltd",
                "version", "2.0.0",
                "status", "online",
                "endpoints", new String[] {"/api/health", "/api/auth", "/api/hair", "/api/eye", "/api/history"},
                "website", "https://vitasyn.in");
    }

    @GetMapping("/api/health")
    public Map<String, Object> health() {
        jdbc.queryForObject("SELECT 1", Integer.class);
        return Map.of(
                "status", "online",
                "appName", "VitaSyn Free AI API",
                "company", "VitaSyn Pvt Ltd",
                "website", "https://vitasyn.in",
                "database", "connected",
                "timestamp", Instant.now().toString());
    }
}
