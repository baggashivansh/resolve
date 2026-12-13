package in.resolve.cases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"resolve.retention.enabled=true", "resolve.retention.closed-age=PT1M"})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class CaseApiIT {
    private static final String PATH = "/api/v1/cases";
    private static final String ORIGIN = BrowserLauncher.ORIGIN;
    private static final String INPUT = """
            {"kind":"DELAYED_REFUND","title":"Refund overdue","merchant":"Fictional Store"}
            """;
    private static final ConfigurableApplicationContext ISSUER = BrowserLauncher.startIssuer();

    @LocalServerPort int port;
    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired CaseRetention retention;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;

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
    void durableRestoreRefusesWrongWatermarkAndReplaysInterruptedDeletion(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        String subject = "restore-replay";
        String deleted = create(subject, UUID.randomUUID());
        String kept = create(subject, UUID.randomUUID());
        UUID deletedId = UUID.fromString(deleted.substring(deleted.lastIndexOf('/') + 1));
        UUID owner = jdbc.sql("SELECT owner_id FROM grievance_case WHERE id = :id")
                .param("id", deletedId).query(UUID.class).single();
        var file = new org.springframework.mock.web.MockMultipartFile("file", "restore.txt", "text/plain",
                "Order reference: RESTORE-FICTIONAL".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        mvc.perform(multipart(deleted + "/attachments").file(file).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"1\"")).andExpect(status().isCreated());
        UUID keptId = UUID.fromString(kept.substring(kept.lastIndexOf('/') + 1));
        String accountCase = create("restore-erased-account", UUID.randomUUID());
        UUID accountCaseId = UUID.fromString(accountCase.substring(accountCase.lastIndexOf('/') + 1));
        UUID erasedAccount = jdbc.sql("SELECT owner_id FROM grievance_case WHERE id = :id")
                .param("id", accountCaseId).query(UUID.class).single();
        var attached = mvc.perform(multipart(kept + "/attachments").file(file).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"1\"")).andExpect(status().isCreated())
                .andReturn().getResponse();
        var upload = tools.jackson.databind.json.JsonMapper.shared().readTree(attached.getContentAsByteArray());
        UUID attachmentId = UUID.fromString(upload.at("/attachment/id").asString());
        var createdFact = mvc.perform(jsonPost(kept + "/facts", subject, "\"2\"",
                        "{\"kind\":\"NOTE\",\"value\":{\"text\":\"Synthetic manual note\"}}"))
                .andExpect(status().isCreated()).andReturn().getResponse();
        UUID factId = UUID.fromString(tools.jackson.databind.json.JsonMapper.shared()
                .readTree(createdFact.getContentAsByteArray()).get("id").asString());
        var environment = new org.springframework.core.env.StandardEnvironment();
        environment.setActiveProfiles("local");
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        String watermark;
        try (var original = new in.resolve.DeletionJournal(jdbc, tx, environment, dir.toString(), false, "")) {
            tx.executeWithoutResult(status -> {
                original.record(in.resolve.DeletionJournal.Kind.CASE, owner, deletedId, null);
                original.record(in.resolve.DeletionJournal.Kind.ATTACHMENT, owner, keptId, attachmentId);
                original.record(in.resolve.DeletionJournal.Kind.FACT, owner, keptId, factId);
                original.deleteAccount(erasedAccount);
                status.setRollbackOnly();
            });
            watermark = original.watermark();
            org.assertj.core.api.Assertions.assertThat(original.available()).isFalse();
            assertThatThrownBy(() -> new in.resolve.DeletionJournal(jdbc, tx, environment, dir.toString(), false, ""))
                    .isInstanceOf(java.nio.channels.OverlappingFileLockException.class);
        }
        assertThatThrownBy(() -> new in.resolve.DeletionJournal(jdbc, tx, environment, dir.toString(), true, ""))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new in.resolve.DeletionJournal(jdbc, tx, environment, dir.toString(), true, "0:missing"))
                .isInstanceOf(java.io.IOException.class);
        mvc.perform(get(deleted).with(identity(subject))).andExpect(status().isOk());
        for (int attempt = 0; attempt < 2; attempt++) {
            try (var replayed = new in.resolve.DeletionJournal(jdbc, tx, environment, dir.toString(), true, watermark)) {
                org.assertj.core.api.Assertions.assertThat(replayed.watermark()).isEqualTo(watermark);
            }
        }
        mvc.perform(get(deleted).with(identity(subject))).andExpect(status().isNotFound());
        mvc.perform(get(kept).with(identity(subject))).andExpect(status().isOk())
                .andExpect(jsonPath("$.facts.length()").value(0)).andExpect(jsonPath("$.attachments.length()").value(0));
        mvc.perform(get(accountCase).with(identity("restore-erased-account"))).andExpect(status().isNotFound());
        var children = jdbc.sql("""
                SELECT (SELECT count(*) FROM evidence_attachment WHERE case_id = :id)
                    + (SELECT count(*) FROM case_fact WHERE case_id = :id)
                """).param("id", deletedId).query(Integer.class).single();
        org.assertj.core.api.Assertions.assertThat(children).isZero();
        var entry = dir.resolve("00000000000000000001.entry");
        org.assertj.core.api.Assertions.assertThat(java.nio.file.Files.readString(entry))
                .contains(owner.toString(), deletedId.toString()).doesNotContain("RESTORE-FICTIONAL");
        java.nio.file.Files.writeString(entry, "corrupt");
        assertThatThrownBy(() -> new in.resolve.DeletionJournal(jdbc, tx, environment, dir.toString(), true, watermark))
                .isInstanceOf(java.io.IOException.class);
    }

    @Test
    void ownerDeletionCascadesEvidenceAndRejectsStaleAndForeignRequests() throws Exception {
        String subject = "delete-owner";
        String path = create(subject, UUID.randomUUID());
        String id = path.substring(path.lastIndexOf('/') + 1);
        var file = new org.springframework.mock.web.MockMultipartFile("file", "delete.txt", "text/plain",
                "Order reference: DELETE-SAMPLE".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        mvc.perform(multipart(path + "/attachments").file(file).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"1\"")).andExpect(status().isCreated());
        mvc.perform(delete(path).with(identity(subject)).header("Origin", ORIGIN).header("If-Match", "\"2\""))
                .andExpect(status().isForbidden());
        mvc.perform(delete(path).with(identity("delete-foreign")).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"2\"")).andExpect(status().isNotFound());
        mvc.perform(delete(path).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"1\"")).andExpect(status().isPreconditionFailed());
        mvc.perform(delete(path).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"2\"")).andExpect(status().isNoContent());
        mvc.perform(get(path).with(identity(subject))).andExpect(status().isNotFound());
        var counts = jdbc.sql("""
                SELECT (SELECT count(*) FROM evidence_attachment WHERE case_id = :id)
                    + (SELECT count(*) FROM case_fact WHERE case_id = :id)
                """).param("id", UUID.fromString(id)).query(Integer.class).single();
        org.assertj.core.api.Assertions.assertThat(counts).isZero();
    }

    @Test
    void accountDeletionRequiresRecentSignInAndPreservesDataOnRefusal() throws Exception {
        String subject = "stale-delete-account";
        String path = create(subject, UUID.randomUUID());
        mvc.perform(delete("/api/v1/account").with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).contentType("application/json").content("{\"confirm\":true}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("recent_sign_in_required"));
        mvc.perform(get(path).with(identity(subject))).andExpect(status().isOk());
    }

    @Test
    void concurrentDeleteAndUpdateCannotBothSucceedAtTheSameVersion() throws Exception {
        String subject = "delete-race";
        String path = create(subject, UUID.randomUUID());
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var deleting = workers.submit(() -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException();
                return mvc.perform(delete(path).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"1\"")).andReturn().getResponse().getStatus();
            });
            var updating = workers.submit(() -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException();
                return mvc.perform(change(path, subject, "\"1\"", "{\"title\":\"Updated synthetic case\"}"))
                        .andReturn().getResponse().getStatus();
            });
            org.assertj.core.api.Assertions.assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int deleteStatus = deleting.get(10, TimeUnit.SECONDS);
            int updateStatus = updating.get(10, TimeUnit.SECONDS);
            org.assertj.core.api.Assertions.assertThat(java.util.List.of(deleteStatus, updateStatus))
                    .isIn(java.util.List.of(204, 404), java.util.List.of(412, 200));
        }
    }

    @Test
    void syntheticRetentionPurgesExpiredClosedCasesAndPreservesOpenAndRecentCases() throws Exception {
        String subject = "retention-owner";
        String expired = create(subject, UUID.randomUUID());
        String recent = create(subject, UUID.randomUUID());
        String open = create(subject, UUID.randomUUID());
        mvc.perform(change(expired, subject, "\"1\"", "{\"status\":\"CLOSED\"}")).andExpect(status().isOk());
        mvc.perform(change(recent, subject, "\"1\"", "{\"status\":\"CLOSED\"}")).andExpect(status().isOk());
        for (String path : java.util.List.of(expired, open)) {
            jdbc.sql("UPDATE grievance_case SET updated_at = CURRENT_TIMESTAMP - interval '2 minutes' WHERE id = :id")
                    .param("id", UUID.fromString(path.substring(path.lastIndexOf('/') + 1))).update();
        }
        retention.purge();
        mvc.perform(get(expired).with(identity(subject))).andExpect(status().isNotFound());
        mvc.perform(get(recent).with(identity(subject))).andExpect(status().isOk());
        mvc.perform(get(open).with(identity(subject))).andExpect(status().isOk());
    }

    @Test
    void uploadsReviewsAndDeletesOnlyOwnedEvidence() throws Exception {
        String subject = "evidence-owner";
        String path = create(subject, UUID.randomUUID());
        String other = create(subject, UUID.randomUUID());
        String evidence = "Purchase amount: INR 499.90\r\nPurchase date: 04/05/2026\r\n"
                + "Refund issued: Merchant says paid\r\n";
        var file = new org.springframework.mock.web.MockMultipartFile("file", "receipt.txt", "text/plain",
                evidence.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var upload = mvc.perform(multipart(path + "/attachments").file(file).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"1\""))
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"2\""))
                .andExpect(jsonPath("$.attachment.extractionWarning").isString())
                .andExpect(jsonPath("$.facts.length()").value(2))
                .andExpect(jsonPath("$.facts[0].value.amount").value("499.90"))
                .andExpect(jsonPath("$.facts[0].source.excerpt").value("Purchase amount: INR 499.90"))
                .andReturn().getResponse();
        var body = tools.jackson.databind.json.JsonMapper.shared().readTree(upload.getContentAsByteArray());
        String aid = body.at("/attachment/id").asString();
        String fid = body.at("/facts/0/id").asString();
        mvc.perform(get(path + "/attachments/" + aid).with(identity("other-owner")))
                .andExpect(status().isNotFound());
        mvc.perform(get(other + "/attachments/" + aid).with(identity(subject))).andExpect(status().isNotFound());
        mvc.perform(get(path + "/attachments/" + aid).with(identity(subject)))
                .andExpect(status().isOk()).andExpect(content().string(evidence))
                .andExpect(content().contentType("application/octet-stream"));
        mvc.perform(multipart(path + "/attachments").file(file).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"2\""))
                .andExpect(status().isConflict());
        mvc.perform(change(path + "/facts/" + fid, subject, "\"1\"", "{\"state\":\"CONFIRMED\"}"))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(change(path + "/facts/" + fid, subject, "\"2\"", "{\"state\":\"CONFIRMED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CONFIRMED"));
        mvc.perform(get(path).with(identity(subject))).andExpect(status().isOk())
                .andExpect(jsonPath("$.timeline.length()").value(1))
                .andExpect(jsonPath("$.gaps[?(@.code == 'payment_credit')]").isNotEmpty());
        mvc.perform(delete(path + "/attachments/" + aid).with(identity(subject))
                        .header("Origin", ORIGIN).header("If-Match", "\"3\""))
                .andExpect(status().isForbidden());
        mvc.perform(delete(path + "/attachments/" + aid).with(identity(subject)).with(csrf())
                        .header("Origin", ORIGIN).header("If-Match", "\"3\""))
                .andExpect(status().isNoContent());
        mvc.perform(get(path).with(identity(subject))).andExpect(jsonPath("$.facts.length()").value(0));
    }

    @Test
    void throttlesDemoByPeerAndExpensiveRequestsByAccount() throws Exception {
        String demo = "/api/v1/demo";
        for (int i = 0; i < 30; i++) {
            mvc.perform(get(demo).with(request -> {
                request.setRemoteAddr("192.0.2.14");
                return request;
            })).andExpect(status().isOk());
        }
        mvc.perform(get(demo).header("X-Forwarded-For", "192.0.2.99").with(request -> {
            request.setRemoteAddr("192.0.2.14");
            return request;
        })).andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", org.hamcrest.Matchers.matchesPattern("[1-9][0-9]?")))
                .andExpect(jsonPath("$.code").value("rate_limit_exceeded"));
        mvc.perform(get(demo).with(request -> {
            request.setRemoteAddr("192.0.2.15");
            return request;
        })).andExpect(status().isOk());

        String owner = "limited-operations";
        String path = create(owner, UUID.randomUUID());
        var file = new org.springframework.mock.web.MockMultipartFile("file", "rate.txt", "text/plain",
                new byte[]{'a'});
        mvc.perform(multipart(path + "/attachments").file(file).with(identity(owner)).with(csrf().asHeader())
                .header("Origin", ORIGIN).header("If-Match", "\"1\"")).andExpect(status().isCreated());
        for (int i = 0; i < 15; i++) {
            mvc.perform(jsonPost(path + "/export-preview", owner, "\"2\"", "{\"attachmentIds\":[]}"))
                    .andExpect(status().isOk());
        }
        mvc.perform(jsonPost(path + "/export", owner, "\"2\"", "{\"attachmentIds\":[]}"))
                .andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        for (int i = 0; i < 19; i++) {
            mvc.perform(multipart(path + "/attachments").file(file).with(identity(owner)).with(csrf().asHeader())
                    .header("Origin", ORIGIN).header("If-Match", "\"2\"")).andExpect(status().isConflict());
        }
        mvc.perform(multipart(path + "/attachments").file(file).with(identity(owner)).with(csrf().asHeader())
                .header("Origin", ORIGIN).header("If-Match", "\"2\"")).andExpect(status().isTooManyRequests());
        mvc.perform(get(path).with(identity(owner))).andExpect(status().isOk());
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(jsonPost(path + "/export-preview", "limited-other", "\"2\"", "{\"attachmentIds\":[]}"))
                .andExpect(status().isNotFound());
        String other = create("limited-other", UUID.randomUUID());
        mvc.perform(jsonPost(other + "/export-preview", "limited-other", "\"1\"", "{\"attachmentIds\":[]}"))
                .andExpect(status().isOk());
    }

    @Test
    void generatedComplaintAndExportIdentifyUnresolvedChargeAmounts() throws Exception {
        String subject = "conflicting-charge";
        String path = mvc.perform(post(PATH).with(identity(subject)).with(csrf()).header("Origin", ORIGIN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
                        .content(INPUT.replace("DELAYED_REFUND", "INCORRECT_CHARGE")))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        var file = new org.springframework.mock.web.MockMultipartFile("file", "synthetic-charges.txt", "text/plain",
                "Charged amount: INR 1299.00\nCharged amount: INR 1499.00".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var json = tools.jackson.databind.json.JsonMapper.shared();
        var uploaded = json.readTree(mvc.perform(multipart(path + "/attachments").file(file).with(identity(subject))
                        .with(csrf().asHeader()).header("Origin", ORIGIN).header("If-Match", "\"1\""))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray());
        var facts = uploaded.get("facts");
        for (int i = 0; i < facts.size(); i++) {
            mvc.perform(change(path + "/facts/" + facts.get(i).get("id").asString(), subject,
                            "\"" + (i + 2) + "\"", "{\"state\":\"CONFIRMED\"}"))
                    .andExpect(status().isOk());
        }
        var detail = json.readTree(mvc.perform(get(path).with(identity(subject)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gaps[?(@.code == 'conflict_payment')]").isNotEmpty())
                .andReturn().getResponse().getContentAsByteArray());
        String draft = detail.at("/draft/text").asString();
        org.assertj.core.api.Assertions.assertThat(draft).contains("Unresolved amount discrepancy", "INR 1299.00",
                "INR 1499.00", "requires verification");
        String selection = "{\"attachmentIds\":[\"" + uploaded.at("/attachment/id").asString() + "\"]}";
        var preview = json.readTree(mvc.perform(jsonPost(path + "/export-preview", subject, "\"4\"", selection))
                .andExpect(status().isOk()).andExpect(jsonPath("$.draftText").value(draft))
                .andReturn().getResponse().getContentAsByteArray());
        String payload = selection.substring(0, selection.length() - 1)
                + ",\"previewToken\":\"" + preview.get("previewToken").asString() + "\"}";
        var zipped = mvc.perform(jsonPost(path + "/export", subject, "\"4\"", payload))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var archive = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zipped))) {
            org.assertj.core.api.Assertions.assertThat(archive.getNextEntry().getName()).isEqualTo("complaint.txt");
            org.assertj.core.api.Assertions.assertThat(new String(archive.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8)).isEqualTo(draft);
        }
    }

    @Test
    void distinguishesInvalidUploadAndFactInputsAndRejectsAlteredExport() throws Exception {
        String subject = "export-owner";
        String path = create(subject, UUID.randomUUID());
        var file = new org.springframework.mock.web.MockMultipartFile("file", "invalid.txt", "text/plain",
                new byte[]{(byte) 0xc3, 0x28});
        mvc.perform(multipart(path + "/attachments").file(file).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"1\""))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(jsonPost(path + "/facts", subject, "\"1\"",
                        "{\"kind\":\"PAYMENT\",\"value\":{\"amount\":\"12.345\"}}"))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(jsonPost(path + "/facts", subject, "\"1\"",
                        "{\"kind\":\"PAYMENT\",\"value\":{\"amount\":\"12.30\"}}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.value.amount").value("12.30"));
        mvc.perform(jsonPost(path + "/facts", subject, "\"2\"",
                        "{\"kind\":\"PAYMENT\",\"value\":{\"amount\":\"12.31\"}}"))
                .andExpect(status().isCreated());
        mvc.perform(get(path).with(identity(subject))).andExpect(jsonPath("$.gaps[?(@.code == 'conflict_payment')]").isNotEmpty());
        var preview = mvc.perform(jsonPost(path + "/export-preview", subject, "\"3\"",
                        "{\"attachmentIds\":[],\"draftText\":\"Reviewed complaint\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.draftText").value("Reviewed complaint"))
                .andReturn().getResponse();
        String token = tools.jackson.databind.json.JsonMapper.shared().readTree(preview.getContentAsByteArray())
                .get("previewToken").asString();
        String payload = "{\"attachmentIds\":[],\"draftText\":\"Reviewed complaint\",\"previewToken\":\"" + token + "\"}";
        mvc.perform(jsonPost(path + "/export", subject, "\"3\"", payload.replace("Reviewed", "Altered")))
                .andExpect(status().isConflict());
        mvc.perform(jsonPost(path + "/export", "stranger", "\"3\"", payload)).andExpect(status().isNotFound());
        var zip = mvc.perform(jsonPost(path + "/export", subject, "\"3\"", payload))
                .andExpect(status().isOk()).andExpect(content().contentType("application/zip")).andReturn().getResponse();
        try (var archive = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip.getContentAsByteArray()))) {
            org.assertj.core.api.Assertions.assertThat(archive.getNextEntry().getName()).isEqualTo("complaint.txt");
            org.assertj.core.api.Assertions.assertThat(new String(archive.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8))
                    .isEqualTo("Reviewed complaint");
            org.assertj.core.api.Assertions.assertThat(archive.getNextEntry().getName()).isEqualTo("chronology.txt");
            org.assertj.core.api.Assertions.assertThat(archive.getNextEntry().getName()).isEqualTo("index.txt");
            org.assertj.core.api.Assertions.assertThat(archive.getNextEntry()).isNull();
        }
    }

    @Test
    void enforcesUploadBoundsAndReviewRules() throws Exception {
        String subject = "limit-owner";
        String path = create(subject, UUID.randomUUID());
        for (var invalid : java.util.Map.of("archive.txt", "\0binary", "web.txt", "<!doctype html>",
                "report.pdf", "plain", "nested/receipt.txt", "plain", "blank.txt", " ").entrySet()) {
            var file = new org.springframework.mock.web.MockMultipartFile("file", invalid.getKey(),
                    "text/plain", invalid.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            mvc.perform(multipart(path + "/attachments").file(file).with(identity(subject)).with(csrf().asHeader())
                            .header("Origin", ORIGIN).header("If-Match", "\"1\""))
                    .andExpect(status().isUnprocessableContent());
        }
        var tooBig = new org.springframework.mock.web.MockMultipartFile("file", "large.txt", "text/plain",
                new byte[256 * 1024 + 1]);
        mvc.perform(multipart(path + "/attachments").file(tooBig).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"1\""))
                .andExpect(status().isContentTooLarge());
        String factPath = null;
        for (int version = 1; version <= 11; version++) {
            var text = "Order reference: CASE-TEST-" + version;
            var file = new org.springframework.mock.web.MockMultipartFile("file", "receipt.txt", "text/plain",
                    text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var result = mvc.perform(multipart(path + "/attachments").file(file).with(identity(subject)).with(csrf().asHeader())
                    .header("Origin", ORIGIN).header("If-Match", "\"" + version + "\""));
            if (version == 11) {
                result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("attachment_limit"));
            } else {
                var response = result.andExpect(status().isCreated()).andReturn().getResponse();
                factPath = path + "/facts/" + tools.jackson.databind.json.JsonMapper.shared()
                        .readTree(response.getContentAsByteArray()).at("/facts/0/id").asString();
            }
        }
        mvc.perform(change(factPath, subject, "\"11\"", "{\"state\":\"PENDING\"}"))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(change(factPath, subject, "\"11\"", "{\"state\":\"REJECTED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source.excerpt").value("Order reference: CASE-TEST-10"));
        mvc.perform(change(factPath, subject, "\"12\"", "{\"state\":\"CONFIRMED\"}"))
                .andExpect(status().isConflict());
        mvc.perform(get(path).with(identity(subject))).andExpect(jsonPath("$.timeline.length()").value(0))
                .andExpect(jsonPath("$.draft.text").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("CASE-TEST-10"))));
        mvc.perform(change(path, subject, "\"12\"", "{\"status\":\"CLOSED\"}")).andExpect(status().isOk());
        mvc.perform(jsonPost(path + "/facts", subject, "\"13\"",
                "{\"kind\":\"NOTE\",\"value\":{\"text\":\"Synthetic\"}}")).andExpect(status().isConflict());
    }

    @Test
    void boundsChunkedJsonBeforeDemoSelectionRuns() throws Exception {
        var demo = URI.create("http://127.0.0.1:" + port + "/api/v1/demo");
        try (var client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5)).build()) {
            var fixture = client.send(HttpRequest.newBuilder(demo).timeout(Duration.ofSeconds(5)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(fixture.statusCode()).isEqualTo(200);
            String cookie = fixture.headers().allValues("Set-Cookie").stream()
                    .filter(value -> value.startsWith("RESOLVE-DEMO-CSRF=")).findFirst().orElseThrow().split(";", 2)[0];
            String csrfToken = fixture.headers().firstValue("X-CSRF-TOKEN").orElseThrow();
            String valid = "{\"acceptedFactIds\":[],\"selectedAttachmentIds\":[]}";
            String invalid = valid.replaceFirst("\\[\\]", "[\"" + UUID.randomUUID() + "\"]");
            assertThat(sendChunkedPreview(client, demo, cookie, csrfToken, valid).statusCode()).isEqualTo(200);
            assertThat(sendChunkedPreview(client, demo, cookie, csrfToken, invalid).statusCode()).isEqualTo(422);
            var oversized = sendChunkedPreview(client, demo, cookie, csrfToken, invalid + " ".repeat(32 * 1024));
            assertThat(oversized.statusCode()).isEqualTo(413);
            assertThat(tools.jackson.databind.json.JsonMapper.shared().readTree(oversized.body())
                    .path("code").asString()).isEqualTo("request_too_large");
        }
    }

    private static HttpResponse<String> sendChunkedPreview(HttpClient client, URI demo, String cookie,
                                                            String csrfToken, String json) throws Exception {
        var body = HttpRequest.BodyPublishers.ofInputStream(
                () -> new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
        assertThat(body.contentLength()).isEqualTo(-1);
        var request = HttpRequest.newBuilder(URI.create(demo + "/preview")).timeout(Duration.ofSeconds(5))
                .header("Origin", ORIGIN).header("Cookie", cookie).header("X-CSRF-TOKEN", csrfToken)
                .header("Content-Type", "application/json").POST(body).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void anonymousDemoUsesFixtureIdsAndRequiresIntendedOrigin() throws Exception {
        String demo = "/api/v1/demo";
        var response = mvc.perform(get(demo)).andExpect(status().isOk())
                .andExpect(jsonPath("$.facts.length()").value(6)).andReturn().getResponse();
        var data = tools.jackson.databind.json.JsonMapper.shared().readTree(response.getContentAsByteArray());
        var id = data.at("/facts/0/id").asString();
        var selected = "{\"acceptedFactIds\":[\"" + id + "\"],\"selectedAttachmentIds\":[]}";
        mvc.perform(post(demo + "/preview").contentType("application/json").content(selected))
                .andExpect(status().isForbidden());
        mvc.perform(post(demo + "/preview").with(csrf().asHeader()).header("Origin", ORIGIN).contentType("application/json").content(selected))
                .andExpect(status().isOk()).andExpect(jsonPath("$.previewToken").isEmpty())
                .andExpect(jsonPath("$.draftText").value(org.hamcrest.Matchers.containsString("DEMO-101")));
        mvc.perform(post(demo + "/export").with(csrf().asHeader()).header("Origin", ORIGIN).contentType("application/json").content(selected))
                .andExpect(status().isOk()).andExpect(content().contentType("application/zip"));
        mvc.perform(post(demo + "/preview").with(csrf().asHeader()).header("Origin", ORIGIN).contentType("application/json")
                .content(selected.replace(id, UUID.randomUUID().toString()))).andExpect(status().isUnprocessableContent());
        mvc.perform(get(demo + "?caseId=" + UUID.randomUUID())).andExpect(status().isBadRequest());
    }

    @Test
    void preservesPartialDatesAndSuppressesUnreviewedEscalation() throws Exception {
        String subject = "partial-dates";
        String path = create(subject, UUID.randomUUID());
        String text = """
                Unknown label: ignore
                Purchase date: 2025
                Cancellation date: 2025-04
                Return date: 18 June 2025
                Purchase amount: USD 9.00
                Order reference: %s
                Order reference: SYNTHETIC-ORDER
                Merchant response: Received your request
                """.formatted("x".repeat(190));
        var file = new org.springframework.mock.web.MockMultipartFile("file", "partial.txt", "text/plain",
                text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var uploaded = mvc.perform(multipart(path + "/attachments").file(file).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"1\""))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.facts.length()").value(5))
                .andExpect(jsonPath("$.facts[0].value.precision").value("YEAR"))
                .andExpect(jsonPath("$.facts[1].value.precision").value("MONTH"))
                .andExpect(jsonPath("$.facts[2].value.date").value("2025-06-18"))
                .andReturn().getResponse();
        var facts = tools.jackson.databind.json.JsonMapper.shared().readTree(uploaded.getContentAsByteArray()).get("facts");
        for (int index = 0; index < facts.size(); index++) {
            mvc.perform(change(path + "/facts/" + facts.get(index).get("id").asString(), subject,
                            "\"" + (index + 2) + "\"", "{\"state\":\"CONFIRMED\"}"))
                    .andExpect(status().isOk());
        }
        mvc.perform(jsonPost(path + "/facts", subject, "\"7\"",
                        "{\"kind\":\"NOTE\",\"value\":{\"text\":\"Same day\",\"date\":\"2025-06-18\",\"precision\":\"DAY\"}}"))
                .andExpect(status().isCreated());
        mvc.perform(get(path).with(identity(subject))).andExpect(status().isOk())
                .andExpect(jsonPath("$.timeline[0].date").value("2025-01-01"))
                .andExpect(jsonPath("$.timeline[2].orderUncertain").value(true))
                .andExpect(jsonPath("$.timeline[3].orderUncertain").value(true))
                .andExpect(jsonPath("$.timeline[5].date").isEmpty())
                .andExpect(jsonPath("$.guidance.sourceUrl").value("https://consumeraffairs.gov.in/pages/nch"));
        var archiveProjection = Resolution.prepare(new EvidenceService.Workspace(
                new CaseRepository.StoredCase(UUID.randomUUID(), CaseService.Kind.INCORRECT_CHARGE,
                        "Synthetic charge", "Example Shop", CaseService.Status.OPEN, null, 1, java.time.Instant.EPOCH),
                java.util.List.of(), java.util.List.of()), java.time.LocalDate.of(2027, 5, 1));
        org.assertj.core.api.Assertions.assertThat(archiveProjection.guidance().sourceUrl()).isNull();
        org.assertj.core.api.Assertions.assertThat(archiveProjection.gaps()).extracting(Resolution.Gap::code)
                .contains("expected_amount", "actual_amount", "supporting_record");
        org.assertj.core.api.Assertions.assertThat(archiveProjection.draft().text()).contains("review the charge");
    }

    @Test
    void rejectsInvalidManualFactShapesWithoutMutatingTheCase() throws Exception {
        String subject = "fact-shapes";
        String path = create(subject, UUID.randomUUID());
        for (String input : java.util.List.of(
                "{}",
                "{\"kind\":\"NOTE\"}",
                "{\"kind\":\"NOTE\",\"value\":{\"text\":\" \"}}",
                "{\"kind\":\"NOTE\",\"value\":{\"text\":\"Control\\u0000character\"}}",
                "{\"kind\":\"NOTE\",\"value\":{\"text\":\"" + "x".repeat(1001) + "\"}}",
                "{\"kind\":\"NOTE\",\"value\":{\"text\":\"Wrong type\",\"amount\":\"0.00\"}}",
                "{\"kind\":\"NOTE\",\"value\":{\"text\":\"No date\",\"precision\":\"DAY\"}}",
                "{\"kind\":\"PURCHASE\",\"value\":{\"text\":\"Missing date\"}}",
                "{\"kind\":\"PURCHASE\",\"value\":{\"date\":\"2025-01-01\"}}",
                "{\"kind\":\"PURCHASE\",\"value\":{\"date\":\"0000-01-01\",\"precision\":\"YEAR\"}}",
                "{\"kind\":\"PURCHASE\",\"value\":{\"date\":\"+10000-01-01\",\"precision\":\"YEAR\"}}",
                "{\"kind\":\"PURCHASE\",\"value\":{\"date\":\"2025-01-02\",\"precision\":\"MONTH\"}}",
                "{\"kind\":\"PURCHASE\",\"value\":{\"date\":\"2025-02-01\",\"precision\":\"YEAR\"}}",
                "{\"kind\":\"REFUND_PROMISE\",\"value\":{}}")) {
            mvc.perform(jsonPost(path + "/facts", subject, "\"1\"", input))
                    .andExpect(status().isUnprocessableContent());
        }
        mvc.perform(get(path).with(identity(subject))).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.facts.length()").value(0));
        var fact = mvc.perform(jsonPost(path + "/facts", subject, "\"1\"",
                        "{\"kind\":\"REFUND_PROMISE\",\"value\":{\"amount\":\"12.30\"}}"))
                .andExpect(status().isCreated()).andReturn().getResponse();
        var fid = tools.jackson.databind.json.JsonMapper.shared().readTree(fact.getContentAsByteArray()).get("id").asString();
        mvc.perform(delete(path + "/facts/" + fid).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"2\""))
                .andExpect(status().isNoContent());
        mvc.perform(delete(path + "/facts/" + fid).with(identity(subject)).with(csrf().asHeader())
                        .header("Origin", ORIGIN).header("If-Match", "\"3\""))
                .andExpect(status().isNotFound());
    }

    @Test
    void exportsOnlySelectedEvidenceAndRequiresUnexpiredConsent() throws Exception {
        String subject = "export-selection";
        String path = create(subject, UUID.randomUUID());
        var ids = new java.util.ArrayList<String>();
        for (int version = 1; version <= 2; version++) {
            var file = new org.springframework.mock.web.MockMultipartFile("file", "sample.txt", "text/plain",
                    ("Synthetic bytes " + version).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var result = mvc.perform(multipart(path + "/attachments").file(file).with(identity(subject)).with(csrf().asHeader())
                            .header("Origin", ORIGIN).header("If-Match", "\"" + version + "\""))
                    .andExpect(status().isCreated()).andReturn().getResponse();
            ids.add(tools.jackson.databind.json.JsonMapper.shared().readTree(result.getContentAsByteArray())
                    .at("/attachment/id").asString());
        }
        String selection = "{\"attachmentIds\":[\"" + ids.getFirst() + "\"]}";
        for (String invalid : java.util.List.of("{\"attachmentIds\":null}", "{\"attachmentIds\":[null]}",
                "{\"attachmentIds\":[\"" + ids.getFirst() + "\",\"" + ids.getFirst() + "\"]}",
                "{\"attachmentIds\":[],\"draftText\":\" \"}",
                "{\"attachmentIds\":[],\"draftText\":\"" + "a".repeat(17 * 1024) + "\"}",
                "{\"attachmentIds\":[],\"draftText\":\"Text\\u0000\"}")) {
            mvc.perform(jsonPost(path + "/export-preview", subject, "\"3\"", invalid))
                    .andExpect(status().isUnprocessableContent());
        }
        mvc.perform(jsonPost(path + "/export-preview", subject, "\"3\"",
                selection.replace(ids.getFirst(), UUID.randomUUID().toString()))).andExpect(status().isNotFound());
        var preview = mvc.perform(jsonPost(path + "/export-preview", subject, "\"3\"", selection))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(ids.getFirst()))
                .andReturn().getResponse();
        String token = tools.jackson.databind.json.JsonMapper.shared().readTree(preview.getContentAsByteArray())
                .get("previewToken").asString();
        String payload = selection.substring(0, selection.length() - 1) + ",\"previewToken\":\"" + token + "\"}";
        mvc.perform(jsonPost(path + "/export", subject, "\"3\"", selection)).andExpect(status().isConflict());
        mvc.perform(jsonPost(path + "/export", subject, "\"3\"", payload.replace(token, "invalid"))).andExpect(status().isConflict());
        mvc.perform(jsonPost(path + "/export", subject, "\"3\"",
                payload.replace(token, "1" + token.substring(token.indexOf('.'))))).andExpect(status().isConflict());
        mvc.perform(jsonPost(path + "/export", subject, "\"3\"",
                payload.replace(ids.getFirst(), ids.getLast()))).andExpect(status().isConflict());
        var response = mvc.perform(jsonPost(path + "/export", subject, "\"3\"", payload))
                .andExpect(status().isOk()).andReturn().getResponse();
        var files = new java.util.HashMap<String, String>();
        try (var archive = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(response.getContentAsByteArray()))) {
            for (var entry = archive.getNextEntry(); entry != null; entry = archive.getNextEntry()) {
                files.put(entry.getName(), new String(archive.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        org.assertj.core.api.Assertions.assertThat(files).hasSize(4)
                .containsEntry("evidence/" + ids.getFirst() + ".txt", "Synthetic bytes 1")
                .doesNotContainKey("evidence/" + ids.getLast() + ".txt");
    }

    @Test
    void concurrentUploadsAcrossCasesCannotExceedAccountQuota() throws Exception {
        String subject = "shared-quota";
        for (int index = 0; index < 7; index++) {
            String path = create(subject, UUID.randomUUID());
            jdbc.sql("""
                    INSERT INTO evidence_attachment(id, case_id, display_name, content, size_bytes, sha256)
                    SELECT gen_random_uuid(), :caseId, 'quota-seed.txt', content, octet_length(content), sha256(content)
                    FROM (SELECT convert_to(repeat(g::text || chr(10), 131072), 'UTF8') AS content
                          FROM generate_series(1, 9) AS g) AS seed
                    """).param("caseId", UUID.fromString(path.substring(path.lastIndexOf('/') + 1))).update();
        }
        String first = create(subject, UUID.randomUUID());
        String second = create(subject, UUID.randomUUID());
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var uploads = java.util.stream.Stream.of(first, second).map(path -> workers.submit(() -> {
                var file = new org.springframework.mock.web.MockMultipartFile("file", "quota-test.txt", "text/plain",
                        "x\n".repeat(131072).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Upload did not start");
                return mvc.perform(multipart(path + "/attachments").file(file).with(identity(subject)).with(csrf().asHeader())
                                .header("Origin", ORIGIN).header("If-Match", "\"1\""))
                        .andReturn().getResponse().getStatus();
            })).toList();
            org.assertj.core.api.Assertions.assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            org.assertj.core.api.Assertions.assertThat(java.util.List.of(uploads.get(0).get(10, TimeUnit.SECONDS),
                    uploads.get(1).get(10, TimeUnit.SECONDS))).containsExactlyInAnyOrder(201, 409);
        }
        var used = jdbc.sql("""
                SELECT sum(a.size_bytes) FROM evidence_attachment a JOIN grievance_case c ON c.id = a.case_id
                  JOIN account u ON c.owner_id = u.id WHERE u.subject = :subject
                """).param("subject", subject).query(Long.class).single();
        org.assertj.core.api.Assertions.assertThat(used).isEqualTo(16L * 1024 * 1024);
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder jsonPost(
            String path, String subject, String tag, String body) {
        return post(path).with(identity(subject)).with(csrf()).header("Origin", ORIGIN)
                .header("If-Match", tag).contentType("application/json").content(body);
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
