package in.vitasyn.api.data;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SecurityRecordCleanup {
    private final DatabaseStore store;

    public SecurityRecordCleanup(DatabaseStore store) {
        this.store = store;
    }

    @Scheduled(fixedRate = 3_600_000)
    public void removeExpiredChallengesAndRateLimits() {
        store.cleanupExpiredSecurityRecords();
    }
}
