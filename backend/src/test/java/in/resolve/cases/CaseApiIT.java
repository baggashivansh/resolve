package in.resolve.cases;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import testsupport.BrowserLauncher;

@SpringBootTest
@ActiveProfiles("local")
@AutoConfigureMockMvc
class CaseApiIT {
    private static final String PATH = "/api/v1/cases";
    private static final String ORIGIN = BrowserLauncher.ORIGIN;
    private static final String INPUT = """
            {"kind":"DELAYED_REFUND","title":"Refund overdue","merchant":"Fictional Store"}
            """;
    private static final ConfigurableApplicationContext ISSUER = BrowserLauncher.startIssuer();

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("resolve.origin", () -> ORIGIN);
        registry.add("server.servlet.session.cookie.secure", () -> "false");
        registry.add("spring.security.oauth2.client.provider.resolve.issuer-uri", () -> BrowserLauncher.ISSUER);
        registry.add("spring.security.oauth2.client.registration.resolve.redirect-uri",
                () -> ORIGIN + "/login/oauth2/code/resolve");
        registry.add("spring.security.oauth2.client.registration.resolve.client-id", () -> "resolve-synthetic-test");
        registry.add("spring.security.oauth2.client.registration.resolve.client-secret", () -> "synthetic-test-only");
    }

    @AfterAll
    static void closeIssuer() {
        ISSUER.close();
    }

    @Test
    void requiresAuthenticationCsrfAndCorrectOrigin() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(post(PATH).with(identity("csrf")).header("Origin", ORIGIN)
                .header("Idempotency-Key", UUID.randomUUID()).contentType("application/json").content(INPUT))
                .andExpect(status().isForbidden());
        mvc.perform(post(PATH).with(identity("csrf")).with(csrf()).header("Origin", "https://invalid.example")
                .header("Idempotency-Key", UUID.randomUUID()).contentType("application/json").content(INPUT))
                .andExpect(status().isForbidden());
    }

    @Test
    void validatesCaseRequestsAndUnexpectedMoneyField() throws Exception {
        mvc.perform(post(PATH).with(identity("validate")).with(csrf()).header("Origin", ORIGIN)
                .header("Idempotency-Key", UUID.randomUUID()).contentType("application/json")
                .content(INPUT.replace("DELAYED_REFUND", "OTHER"))).andExpect(status().isBadRequest());
        mvc.perform(post(PATH).with(identity("validate")).with(csrf()).header("Origin", ORIGIN)
                .header("Idempotency-Key", UUID.randomUUID()).contentType("application/json")
                .content(INPUT.replace("Fictional Store", ""))).andExpect(status().isUnprocessableContent());
        mvc.perform(post(PATH).with(identity("validate")).with(csrf()).header("Origin", ORIGIN)
                .header("Idempotency-Key", UUID.randomUUID()).contentType("application/json")
                .content(INPUT.replace("}", ",\"amount\":1.24}"))).andExpect(status().isBadRequest());
        mvc.perform(post(PATH).with(identity("validate")).with(csrf()).header("Origin", ORIGIN)
                .header("Idempotency-Key", UUID.randomUUID()).contentType("application/json")
                .content(INPUT.replace("\"Fictional Store\"", "123"))).andExpect(status().isBadRequest());
        mvc.perform(post(PATH).with(identity("validate")).with(csrf()).header("Origin", ORIGIN)
                .header("Idempotency-Key", UUID.randomUUID()).contentType("application/json")
                .content(INPUT.replace("Fictional Store", "a".repeat(33 * 1024))))
                .andExpect(status().isContentTooLarge());
    }

    @Test
    void createsReplaysListsAndIsolatesCases() throws Exception {
        UUID key = UUID.randomUUID();
        var path = create("first", key);
        mvc.perform(post(PATH).with(identity("first")).with(csrf()).header("Origin", ORIGIN)
                .header("Idempotency-Key", key).contentType("application/json").content(INPUT))
                .andExpect(status().isOk()).andExpect(header().string("Location", path));
        mvc.perform(post(PATH).with(identity("first")).with(csrf()).header("Origin", ORIGIN)
                .header("Idempotency-Key", key).contentType("application/json")
                .content(INPUT.replace("overdue", "late"))).andExpect(status().isConflict());
        mvc.perform(get(PATH).with(identity("first"))).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get(path).with(identity("first"))).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        mvc.perform(get(PATH).with(identity("other"))).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get(path).with(identity("other"))).andExpect(status().isNotFound());
        mvc.perform(get(path).with(oidcLogin().idToken(token ->
                token.subject("first").issuer("https://other-issuer.example"))))
                .andExpect(status().isNotFound());
        mvc.perform(change(path, "other", "\"1\"", "{\"title\":\"Another title\"}"))
                .andExpect(status().isNotFound());
        var session = mvc.perform(get("/api/v1/session").with(identity("first")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(session).contains("accountId", "csrfToken");
        var accounts = jdbc.sql("select count(*) from account where issuer = :issuer and subject = :subject")
                .param("issuer", BrowserLauncher.ISSUER).param("subject", "first").query(Long.class).single();
        org.assertj.core.api.Assertions.assertThat(accounts).isEqualTo(1);
    }

    @Test
    void concurrentCreationWithTheSameKeyPersistsOneCase() throws Exception {
        var key = UUID.randomUUID();
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        java.util.concurrent.Callable<org.springframework.mock.web.MockHttpServletResponse> create = () -> {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Creation did not start");
            return mvc.perform(post(PATH).with(identity("concurrent-create")).with(csrf()).header("Origin", ORIGIN)
                    .header("Idempotency-Key", key).contentType("application/json").content(INPUT))
                    .andReturn().getResponse();
        };
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(create);
            var second = pool.submit(create);
            org.assertj.core.api.Assertions.assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var a = first.get(10, TimeUnit.SECONDS);
            var b = second.get(10, TimeUnit.SECONDS);
            org.assertj.core.api.Assertions.assertThat(java.util.List.of(a.getStatus(), b.getStatus()))
                    .containsExactlyInAnyOrder(200, 201);
            org.assertj.core.api.Assertions.assertThat(a.getHeader("Location")).startsWith(PATH + "/")
                    .isEqualTo(b.getHeader("Location"));
        }
        mvc.perform(get(PATH).with(identity("concurrent-create")))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void appliesOneConcurrentUpdateAndRejectsAStaleVersion() throws Exception {
        var path = create("concurrent", UUID.randomUUID());
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> concurrentChange(path, "First edit", ready, start));
            var second = pool.submit(() -> concurrentChange(path, "Second edit", ready, start));
            ready.await();
            start.countDown();
            org.assertj.core.api.Assertions.assertThat(java.util.List.of(first.get(), second.get()))
                    .containsExactlyInAnyOrder(200, 412);
        }
        mvc.perform(change(path, "concurrent", "\"2\"", "{\"status\":\"CLOSED\"}"))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"3\""));
        mvc.perform(change(path, "concurrent", "\"3\"", "{\"title\":\"Another edit\"}"))
                .andExpect(status().isConflict());
        mvc.perform(change(path, "concurrent", "\"3\"", "{\"status\":\"OPEN\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void databaseEnforcesOwnerForeignKeyAndAllowedState() throws Exception {
        var path = create("database", UUID.randomUUID());
        UUID id = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
        assertThatThrownBy(() -> jdbc.sql("update grievance_case set status='INVALID' where id=:id")
                .param("id", id).update()).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.sql("update grievance_case set owner_id=:owner where id=:id")
                .param("owner", UUID.randomUUID()).param("id", id).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void paginatesByOwnedCursorAndRejectsInvalidLimits() throws Exception {
        create("pages", UUID.randomUUID());
        create("pages", UUID.randomUUID());
        var firstPage = mvc.perform(get(PATH).with(identity("pages")).param("limit", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andReturn().getResponse().getContentAsString();
        var cursor = tools.jackson.databind.json.JsonMapper.builder().build().readTree(firstPage)
                .get("nextCursor").asString();
        mvc.perform(get(PATH).with(identity("pages")).param("limit", "1").param("cursor", cursor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
        mvc.perform(get(PATH).with(identity("other")).param("cursor", cursor))
                .andExpect(status().isBadRequest());
        mvc.perform(get(PATH).with(identity("pages")).param("cursor", "bad"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(PATH).with(identity("pages")).param("limit", "51"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(PATH).with(identity("pages")).param("limit", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void keepsOriginalCursorWhenItsAnchorIsUpdated() throws Exception {
        var ids = java.util.stream.Stream.of(
                create("moving-anchor", UUID.randomUUID()),
                create("moving-anchor", UUID.randomUUID()),
                create("moving-anchor", UUID.randomUUID()))
                .map(path -> path.substring(PATH.length() + 1)).sorted(java.util.Comparator.reverseOrder()).toList();
        jdbc.sql("update grievance_case set updated_at = timestamp with time zone '2026-01-01 00:00:00+00' "
                + "where owner_id = (select id from account where subject = 'moving-anchor')")
                .update();
        var firstPage = mvc.perform(get(PATH).with(identity("moving-anchor")).param("limit", "2"))
                .andExpect(jsonPath("$.items[0].id").value(ids.get(0)))
                .andExpect(jsonPath("$.items[1].id").value(ids.get(1)))
                .andReturn().getResponse().getContentAsString();
        var cursor = tools.jackson.databind.json.JsonMapper.builder().build().readTree(firstPage)
                .get("nextCursor").asString();
        mvc.perform(change(PATH + "/" + ids.get(1), "moving-anchor", "\"1\"", "{\"title\":\"Edited anchor\"}"))
                .andExpect(status().isOk());
        mvc.perform(get(PATH).with(identity("moving-anchor")).param("limit", "2").param("cursor", cursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(ids.get(2)));
    }

    @Test
    void rejectsInvalidPatchesAndHandlesNullableFollowUp() throws Exception {
        var path = create("patches", UUID.randomUUID());
        mvc.perform(patch(path).with(identity("patches")).with(csrf()).header("Origin", ORIGIN)
                .contentType("application/json").content("{\"status\":\"WAITING_FOR_MERCHANT\"}"))
                .andExpect(status().isPreconditionRequired());
        for (String invalid : java.util.List.of("[]", "{}", "{\"amount\":12}")) {
            mvc.perform(change(path, "patches", "\"1\"", invalid)).andExpect(status().isBadRequest());
        }
        for (String invalid : java.util.List.of("{\"followUpOn\":\"2026-02-30\"}",
                "{\"followUpOn\":\"26-12-12\"}", "{\"merchant\":null}", "{\"title\":\" \"}")) {
            mvc.perform(change(path, "patches", "\"1\"", invalid)).andExpect(status().isUnprocessableContent());
        }
        mvc.perform(change(path, "patches", "\"1\"", """
                {"title":"  Revised title  ","merchant":"Fictional shop",
                 "status":"WAITING_FOR_MERCHANT","followUpOn":"2026-12-12"}
                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Revised title"))
                .andExpect(jsonPath("$.status").value("WAITING_FOR_MERCHANT"))
                .andExpect(jsonPath("$.followUpOn").value("2026-12-12"));
        mvc.perform(change(path, "patches", "\"2\"", "{\"followUpOn\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.followUpOn").doesNotExist());
    }

    private int concurrentChange(String path, String title, CountDownLatch ready, CountDownLatch start)
            throws Exception {
        ready.countDown();
        start.await();
        return mvc.perform(change(path, "concurrent", "\"1\"", "{\"title\":\"" + title + "\"}"))
                .andReturn().getResponse().getStatus();
    }

    private String create(String subject, UUID key) throws Exception {
        return mvc.perform(post(PATH).with(identity(subject)).with(csrf()).header("Origin", ORIGIN)
                .header("Idempotency-Key", key).contentType("application/json").content(INPUT))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder change(
            String path, String subject, String version, String body) {
        return patch(path).with(identity(subject)).with(csrf()).header("Origin", ORIGIN).header("If-Match", version)
                .contentType("application/json").content(body);
    }

    private static OidcLoginRequestPostProcessor identity(String subject) {
        return oidcLogin().idToken(token -> token.subject(subject).issuer(BrowserLauncher.ISSUER));
    }
}
