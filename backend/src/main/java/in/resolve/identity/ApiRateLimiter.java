package in.resolve.identity;

import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
final class ApiRateLimiter {
    private static final String CASES = "/api/v1/cases";
    private static final PathPatternRequestMatcher UPLOAD = PathPatternRequestMatcher.withDefaults().matcher(CASES + "/{id}/attachments");
    private static final PathPatternRequestMatcher PREVIEW = PathPatternRequestMatcher.withDefaults().matcher(CASES + "/{id}/export-preview");
    private static final PathPatternRequestMatcher EXPORT = PathPatternRequestMatcher.withDefaults().matcher(CASES + "/{id}/export");
    private static final PathPatternRequestMatcher CREATE = PathPatternRequestMatcher.withDefaults().matcher(CASES);
    private final Window demo;
    private final Window read;
    private final Window mutation;
    private final Window upload;
    private final Window export;
    private final Window create;

    ApiRateLimiter(@Value("${resolve.rate-limit.demo:30}") int demo,
                   @Value("${resolve.rate-limit.read:120}") int read,
                   @Value("${resolve.rate-limit.mutation:30}") int mutation,
                   @Value("${resolve.rate-limit.upload:20}") int upload,
                   @Value("${resolve.rate-limit.export:15}") int export,
                   @Value("${resolve.rate-limit.create:10}") int create) {
        this.demo = window(demo);
        this.read = window(read);
        this.mutation = window(mutation);
        this.upload = window(upload);
        this.export = window(export);
        this.create = window(create);
    }

    long retryAfter(HttpServletRequest request, String account) {
        if (account == null) return demo.take(request.getRemoteAddr());
        return switch (request.getMethod()) {
            case "GET", "HEAD" -> read.take(account);
            case "POST" -> postBucket(request).take(account);
            default -> mutation.take(account);
        };
    }

    private Window postBucket(HttpServletRequest request) {
        if (CREATE.matches(request)) return create;
        if (UPLOAD.matches(request)) return upload;
        if (EXPORT.matches(request) || PREVIEW.matches(request)) return export;
        return mutation;
    }

    private static Window window(int limit) {
        return new Window(limit, 4096, System::nanoTime);
    }

    static final class Window {
        private static final long MINUTE = TimeUnit.MINUTES.toNanos(1);
        private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
        private final int limit;
        private final int capacity;
        private final LongSupplier clock;
        private final LinkedHashMap<String, Counter> counters = new LinkedHashMap<>();

        Window(int limit, int capacity, LongSupplier clock) {
            if (limit < 1 || capacity < 1) throw new IllegalArgumentException("Rate limits must be positive");
            this.limit = limit;
            this.capacity = capacity;
            this.clock = clock;
        }

        synchronized long take(String identity) {
            long now = clock.getAsLong();
            while (!counters.isEmpty() && now - counters.firstEntry().getValue().resetAt >= 0) {
                counters.pollFirstEntry();
            }
            var counter = counters.get(identity);
            if (counter == null) {
                if (counters.size() == capacity) {
                    return retrySeconds(now, counters.firstEntry().getValue().resetAt);
                }
                counters.put(identity, new Counter(now + MINUTE));
                return 0;
            }
            if (counter.used == limit) return retrySeconds(now, counter.resetAt);
            counter.used++;
            return 0;
        }

        private static long retrySeconds(long now, long resetAt) {
            return Math.ceilDiv(resetAt - now, SECOND);
        }

        private static final class Counter {
            private final long resetAt;
            private int used = 1;

            private Counter(long resetAt) {
                this.resetAt = resetAt;
            }
        }
    }
}
