package in.resolve.identity;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SessionController {
    private final JdbcClient jdbc;

    public SessionController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/v1/session")
    SessionView session(@AuthenticationPrincipal OidcUser user, CsrfToken token) {
        return new SessionView(accountId(user), token.getToken());
    }

    public UUID accountId(OidcUser user) {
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

    record SessionView(UUID accountId, String csrfToken) {}
}
