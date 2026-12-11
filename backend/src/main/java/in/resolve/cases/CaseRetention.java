package in.resolve.cases;

import in.resolve.DeletionJournal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@Profile("local")
@ConditionalOnProperty(name = "resolve.retention.enabled", havingValue = "true")
@EnableScheduling
class CaseRetention {
    private final CaseRepository cases;
    private final Duration retention;
    private final DeletionJournal journal;

    CaseRetention(CaseRepository cases, DeletionJournal journal, @Value("${resolve.retention.closed-age}") Duration retention) {
        if (retention.isZero() || retention.isNegative()) {
            throw new IllegalArgumentException("Closed case retention must be positive");
        }
        this.cases = cases;
        this.journal = journal;
        this.retention = retention;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "UTC")
    @org.springframework.transaction.annotation.Transactional
    void purge() {
        for (var item : cases.expiredClosedBefore(OffsetDateTime.now(ZoneOffset.UTC).minus(retention))) {
            journal.record(DeletionJournal.Kind.CASE, item.owner(), item.id(), null);
            cases.delete(item.owner(), item.id());
        }
    }
}
