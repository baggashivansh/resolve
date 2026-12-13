package in.resolve.identity;

import in.resolve.ApiErrors;
import in.resolve.DeletionJournal;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
class SecurityConfig {
    @Bean
    @Order(1)
    SecurityFilterChain demoSecurity(HttpSecurity http, @Value("${resolve.origin}") String origin, ApiRateLimiter limiter) throws Exception {
        var repository = new CookieCsrfTokenRepository();
        repository.setCookieName("RESOLVE-DEMO-CSRF");
        repository.setHeaderName("X-CSRF-TOKEN");
        repository.setCookieCustomizer(cookie -> cookie.path("/api/v1/demo").sameSite("Strict"));
        return http.securityMatcher("/api/v1/demo", "/api/v1/demo/preview", "/api/v1/demo/export")
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.csrfTokenRepository(repository))
                .exceptionHandling(errors -> errors.accessDeniedHandler(
                        (request, response, exception) -> error(response, 403, "access_denied")))
                .addFilterBefore(requestGuard(origin, null, null), CsrfFilter.class)
                .addFilterAfter(rateLimit(limiter, null), AuthorizationFilter.class)
                .build();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, @Value("${resolve.origin}") String origin,
                                 @Value("${server.servlet.session.cookie.secure}") boolean secure,
                                 @Value("${server.address}") String bindAddress, SessionController accounts,
                                 DeletionJournal journal, ApiRateLimiter limiter)
            throws Exception {
        var address = URI.create(origin);
        boolean loopbackDevelopment = !secure && "http".equals(address.getScheme())
                && "localhost".equals(address.getHost()) && "127.0.0.1".equals(bindAddress);
        if (!loopbackDevelopment && (!secure || !"https".equals(address.getScheme()))) {
            throw new IllegalArgumentException("A non-development origin requires HTTPS and secure cookies");
        }
        return http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/cases/", "/case/", "/evidence/", "/demo/", "/index.html",
                                "/cases/index.html", "/case/index.html", "/evidence/index.html", "/demo/index.html",
                                "/index.txt", "/__next.__PAGE__.txt", "/__next._tree.txt",
                                "/_next/**", "/health", "/oauth2/authorization/resolve",
                                "/login/oauth2/code/resolve").permitAll()
                        .requestMatchers("/api/v1/session", "/api/v1/account", "/api/v1/cases", "/api/v1/cases/*",
                                "/api/v1/cases/*/attachments", "/api/v1/cases/*/attachments/*",
                                "/api/v1/cases/*/facts", "/api/v1/cases/*/facts/*",
                                "/api/v1/cases/*/export-preview", "/api/v1/cases/*/export", "/logout").authenticated()
                        .anyRequest().denyAll())
                .oauth2Login(oidc -> oidc.successHandler((request, response, authentication) -> {
                    var session = request.getSession();
                    session.setAttribute(SessionController.ACCOUNT, accounts.resolveAccount(
                            (org.springframework.security.oauth2.core.oidc.user.OidcUser) authentication.getPrincipal()));
                    session.setAttribute(SessionController.SIGNED_IN, Instant.now());
                    response.sendRedirect("/cases/");
                }).failureHandler((request, response, exception) -> response.sendRedirect("/?signIn=failed")))
                .logout(logout -> logout.deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((request, response, authentication) -> response.setStatus(204)))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) -> error(response, 401, "sign_in_required"))
                        .accessDeniedHandler((request, response, exception) -> error(response, 403, "access_denied")))
                .addFilterBefore(requestGuard(origin, accounts, journal), CsrfFilter.class)
                .addFilterAfter(rateLimit(limiter, accounts), AuthorizationFilter.class)
                .build();
    }

    private static OncePerRequestFilter rateLimit(ApiRateLimiter limiter, SessionController accounts) {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                            FilterChain chain) throws ServletException, IOException {
                if (accounts == null) {
                    if (throttled(limiter, request, response, null)) return;
                } else if (request.getRequestURI().startsWith("/api/v1/")) {
                    var auth = SecurityContextHolder.getContext().getAuthentication();
                    if (auth != null && auth.getPrincipal() instanceof OidcUser user
                            && throttled(limiter, request, response, accounts.accountId(user).toString())) return;
                }
                chain.doFilter(request, response);
            }
        };
    }

    private static boolean throttled(ApiRateLimiter limiter, HttpServletRequest request,
                                     HttpServletResponse response, String account) throws IOException {
        long seconds = limiter.retryAfter(request, account);
        if (seconds == 0) return false;
        response.setHeader("Retry-After", Long.toString(seconds));
        error(response, 429, "rate_limit_exceeded");
        return true;
    }

    private static OncePerRequestFilter requestGuard(String origin, SessionController accounts, DeletionJournal journal) {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                            FilterChain chain) throws ServletException, IOException {
                if (journal != null && !journal.available()) {
                    error(response, 503, "deletion_journal_unavailable");
                    return;
                }
                if (accounts != null && privateSessionRequest(request)) expireSession(request, accounts);
                if (unsafeMethod(request) && !origin.equals(request.getHeader("Origin"))) {
                    error(response, 403, "invalid_origin");
                    return;
                }
                long limit = attachmentUpload(request) ? 320L * 1024 : ApiErrors.REQUEST_BODY_LIMIT;
                if (request.getRequestURI().startsWith("/api/v1/") && request.getContentLengthLong() > limit) {
                    error(response, 413, "request_too_large");
                    return;
                }
                chain.doFilter(request, response);
            }
        };
    }

    private static boolean privateSessionRequest(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/api/v1/") || "/logout".equals(request.getRequestURI());
    }

    private static void expireSession(HttpServletRequest request, SessionController accounts) {
        var session = request.getSession(false);
        if (session == null || !(session.getAttribute(SessionController.SIGNED_IN) instanceof Instant start)) return;
        if (start.plus(Duration.ofHours(12)).isBefore(Instant.now())
                || !(session.getAttribute(SessionController.ACCOUNT) instanceof java.util.UUID id)
                || !accounts.accountExists(id)) {
            session.invalidate();
            SecurityContextHolder.clearContext();
        }
    }

    private static boolean unsafeMethod(HttpServletRequest request) {
        return switch (request.getMethod()) {
            case "POST", "PATCH", "DELETE" -> true;
            default -> false;
        };
    }

    private static boolean attachmentUpload(HttpServletRequest request) {
        return "POST".equals(request.getMethod()) && request.getRequestURI().matches("/api/v1/cases/[^/]+/attachments")
                && request.getContentType() != null && request.getContentType().startsWith("multipart/form-data");
    }

    private static void error(HttpServletResponse response, int status, String code) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.getWriter().printf("{\"type\":\"about:blank\",\"title\":\"%s\",\"status\":%d,\"code\":\"%s\"}",
                status == 429 ? "Too Many Requests" : "Access denied", status, code);
    }
}
