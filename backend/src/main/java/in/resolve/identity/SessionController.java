package in.resolve.identity;

import java.util.UUID;
import java.time.Duration;
import java.time.Instant;

import in.resolve.ApiErrors.Failure;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SessionController {
    static final String ACCOUNT = "resolveAccountId";
    static final String SIGNED_IN = "resolveSignedInAt";
    private final JdbcClient jdbc;
    private final HttpServletRequest request;

    public SessionController(JdbcClient jdbc, HttpServletRequest request) {
        this.jdbc = jdbc;
        this.request = request;
    }

    @GetMapping("/api/v1/session")
    SessionView session(@AuthenticationPrincipal OidcUser user, CsrfToken token) {
        var id = accountId(user);
        if (!accountExists(id)) throw new Failure(HttpStatus.UNAUTHORIZED, "sign_in_required");
        return new SessionView(id, token.getToken());
    }

    @DeleteMapping("/api/v1/account")
    ResponseEntity<Void> delete(@RequestBody Deletion input, Authentication auth,
                                jakarta.servlet.http.HttpServletResponse response) {
        if (input.confirm() == null || !input.confirm().isBoolean() || !input.confirm().asBoolean()) {
            throw new Failure(HttpStatus.UNPROCESSABLE_CONTENT, "confirmation_required");
        }
        var session = request.getSession(false);
        if (session == null || !(session.getAttribute(SIGNED_IN) instanceof Instant signedIn)
                || signedIn.plus(Duration.ofMinutes(5)).isBefore(Instant.now())) {
            throw new Failure(HttpStatus.CONFLICT, "recent_sign_in_required");
        }
        var id = accountId((OidcUser) auth.getPrincipal());
        int deleted = jdbc.sql("DELETE FROM account WHERE id = :id").param("id", id).update();
        if (deleted == 0) throw new Failure(HttpStatus.NOT_FOUND, "account_not_found");
        new SecurityContextLogoutHandler().logout(request, response, auth);
        return ResponseEntity.noContent().build();
    }

    public UUID accountId(OidcUser user) {
        var session = request.getSession(false);
        if (session != null && session.getAttribute(ACCOUNT) instanceof UUID id) return id;
        return resolveAccount(user);
    }

    boolean accountExists(UUID id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM account WHERE id = :id)")
                .param("id", id).query(Boolean.class).single();
    }

    UUID resolveAccount(OidcUser user) {
        var issuer = user.getIssuer().toExternalForm();
        var subject = user.getSubject();
        var existing = jdbc.sql("SELECT id FROM account WHERE issuer = :issuer AND subject = :subject")
                .param("issuer", issuer).param("subject", subject).query(UUID.class).optional();
        return existing.orElseGet(() -> jdbc.sql("""
                INSERT INTO account (id, issuer, subject) VALUES (:id, :issuer, :subject)
                ON CONFLICT (issuer, subject) DO UPDATE SET subject = EXCLUDED.subject
                RETURNING id
                """)
                .param("id", UUID.randomUUID())
                .param("issuer", issuer).param("subject", subject)
                .query(UUID.class).single());
    }

    record Deletion(tools.jackson.databind.JsonNode confirm) {}

    record SessionView(UUID accountId, String csrfToken) {}
}
