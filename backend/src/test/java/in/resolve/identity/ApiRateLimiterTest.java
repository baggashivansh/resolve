package in.resolve.identity;

import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ApiRateLimiterTest {
    @Test
    void boundedBucketsExpireWithoutEvictingActiveIdentities() {
        var clock = new AtomicLong();
        var window = new ApiRateLimiter.Window(2, 2, clock::get);
        assertThat(window.take("first")).isZero();
        clock.set(TimeUnit.SECONDS.toNanos(1));
        assertThat(window.take("second")).isZero();
        assertThat(window.take("first")).isZero();
        assertThat(window.take("first")).isEqualTo(59);
        for (int i = 0; i < 100; i++) assertThat(window.take("new-" + i)).isEqualTo(59);
        clock.set(TimeUnit.SECONDS.toNanos(60));
        assertThat(window.take("replacement")).isZero();
        assertThat(window.take("second")).isZero();
        assertThat(window.take("second")).isEqualTo(1);
        clock.set(TimeUnit.SECONDS.toNanos(61));
        assertThat(window.take("second")).isZero();
    }

    @Test
    void concurrentRequestsCannotExceedQuota() throws Exception {
        var window = new ApiRateLimiter.Window(10, 4, () -> 0);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var requests = IntStream.range(0, 32).<java.util.concurrent.Callable<Long>>mapToObj(
                    i -> () -> window.take("one-account")).toList();
            int admitted = 0;
            for (var result : pool.invokeAll(requests)) {
                if (result.get() == 0) admitted++;
            }
            assertThat(admitted).isEqualTo(10);
            assertThat(window.take("another-account")).isZero();
        }
    }
}
