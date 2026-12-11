package in.resolve.cases;

import in.resolve.ApiErrors.Failure;
import in.resolve.DeletionJournal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
class EvidenceService {
    private final JdbcClient jdbc;
    private final CaseService cases;
    private final CaseRepository repository;
    private final DeletionJournal journal;

    EvidenceService(JdbcClient jdbc, CaseService cases, CaseRepository repository, DeletionJournal journal) {
        this.jdbc = jdbc;
        this.cases = cases;
        this.repository = repository;
        this.journal = journal;
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
    Workspace workspace(UUID owner, UUID id) {
        var row = cases.get(owner, id, false);
        var sourceText = new java.util.HashMap<UUID, String>();
        var attachments = jdbc.sql("""
                SELECT id, display_name, size_bytes, created_at, extraction_warning, content
                FROM evidence_attachment WHERE case_id = :id ORDER BY created_at, id
                """).param("id", id).query((rs, number) -> {
            var aid = rs.getObject("id", UUID.class);
            sourceText.put(aid, new String(rs.getBytes("content"), StandardCharsets.UTF_8));
            return new Attachment(aid, rs.getString("display_name"), rs.getInt("size_bytes"),
                    rs.getObject("created_at", OffsetDateTime.class).toInstant(), rs.getString("extraction_warning"));
        }).list();
        var facts = jdbc.sql("SELECT * FROM case_fact WHERE case_id = :id ORDER BY created_at, id")
                .param("id", id).query((rs, number) -> {
            var aid = rs.getObject("attachment_id", UUID.class);
            var amount = rs.getBigDecimal("amount");
            var precision = rs.getString("date_precision");
            EvidenceFacts.Source source = null;
            if (aid != null) {
                int start = rs.getInt("source_start");
                int end = rs.getInt("source_end");
                source = new EvidenceFacts.Source(aid, start, end,
                        sourceText.get(aid).substring(start, end));
            }
            return new EvidenceFacts.Fact(rs.getObject("id", UUID.class),
                    EvidenceFacts.Kind.valueOf(rs.getString("kind")),
                    new EvidenceFacts.Value(rs.getString("text_value"), amount == null ? null : amount.toPlainString(),
                            rs.getObject("date_value", LocalDate.class),
                            precision == null ? null : EvidenceFacts.Precision.valueOf(precision)),
                    EvidenceFacts.State.valueOf(rs.getString("state")),
                    EvidenceFacts.Origin.valueOf(rs.getString("origin")), source);
        }).list();
        return new Workspace(row, attachments, facts);
    }

    @Transactional
    Upload upload(UUID owner, UUID id, String tag, String name, byte[] bytes) {
        String content = decode(bytes);
        if (name == null || !name.toLowerCase(java.util.Locale.ROOT).endsWith(".txt")
                || name.length() > 120 || name.chars().anyMatch(c -> Character.isISOControl(c) || c == '/' || c == '\\')) {
            throw new Failure(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_attachment_name");
        }
        var digest = digest(bytes);
        var extraction = EvidenceFacts.extract(content);
        cases.get(owner, id, false);
        repository.lockAccount(owner);
        writable(owner, id, tag);
        int total = jdbc.sql("""
                SELECT coalesce(sum(a.size_bytes), 0) FROM evidence_attachment a
                JOIN grievance_case c ON c.id = a.case_id WHERE c.owner_id = :owner
                """).param("owner", owner).query(Integer.class).single();
        int count = jdbc.sql("SELECT count(*) FROM evidence_attachment WHERE case_id = :id")
                .param("id", id).query(Integer.class).single();
        if (total + bytes.length > 16 * 1024 * 1024 || count >= 10) {
            throw new Failure(HttpStatus.CONFLICT, "attachment_limit");
        }
        checkFactLimit(id, extraction.candidates().size());
        UUID aid = UUID.randomUUID();
        var created = jdbc.sql("""
                INSERT INTO evidence_attachment (id, case_id, display_name, content, size_bytes, sha256, extraction_warning)
                VALUES (:aid, :id, :name, :content, :size, :digest, :warning)
                ON CONFLICT (case_id, sha256) DO NOTHING RETURNING created_at
                """).param("aid", aid).param("id", id).param("name", name).param("content", bytes)
                .param("size", bytes.length).param("digest", digest).param("warning", extraction.warning())
                .query(OffsetDateTime.class).optional()
                .orElseThrow(() -> new Failure(HttpStatus.CONFLICT, "duplicate_attachment"));
        var facts = extraction.candidates().stream().map(candidate -> insert(id, candidate.kind(), candidate.value(),
                new EvidenceFacts.Source(aid, candidate.start(), candidate.end(), candidate.excerpt()))).toList();
        return new Upload(new Attachment(aid, name, bytes.length, created.toInstant(), extraction.warning()),
                facts, repository.touch(owner, id));
    }

    byte[] content(UUID owner, UUID id, UUID aid) {
        return jdbc.sql("""
                SELECT a.content FROM evidence_attachment a JOIN grievance_case c ON c.id = a.case_id
                WHERE c.owner_id = :owner AND c.id = :id AND a.id = :aid
                """).param("owner", owner).param("id", id).param("aid", aid).query(byte[].class).optional()
                .orElseThrow(() -> new Failure(HttpStatus.NOT_FOUND, "attachment_not_found"));
    }

    @Transactional
    CaseRepository.StoredCase deleteAttachment(UUID owner, UUID id, UUID aid, String tag) {
        writable(owner, id, tag);
        var exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM evidence_attachment WHERE case_id = :id AND id = :aid)")
                .param("id", id).param("aid", aid).query(Boolean.class).single();
        if (!exists) throw new Failure(HttpStatus.NOT_FOUND, "attachment_not_found");
        journal.record(DeletionJournal.Kind.ATTACHMENT, owner, id, aid);
        jdbc.sql("DELETE FROM evidence_attachment WHERE case_id = :id AND id = :aid")
                .param("id", id).param("aid", aid).update();
        return repository.touch(owner, id);
    }

    @Transactional
    FactChange createFact(UUID owner, UUID id, String tag, EvidenceFacts.Kind kind, EvidenceFacts.Value value) {
        EvidenceFacts.validate(kind, value);
        writable(owner, id, tag);
        checkFactLimit(id, 1);
        return new FactChange(insert(id, kind, value, null), repository.touch(owner, id));
    }

    @Transactional
    FactChange decide(UUID owner, UUID id, UUID fid, String tag, EvidenceFacts.State state) {
        if (state == null || state == EvidenceFacts.State.PENDING) {
            throw new Failure(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_fact_state");
        }
        writable(owner, id, tag);
        var current = factState(id, fid);
        if (current != EvidenceFacts.State.PENDING) {
            throw new Failure(HttpStatus.CONFLICT, "fact_already_reviewed");
        }
        jdbc.sql("UPDATE case_fact SET state = :state, decided_at = CURRENT_TIMESTAMP WHERE case_id = :id AND id = :fid")
                .param("state", state.name()).param("id", id).param("fid", fid).update();
        var result = workspace(owner, id).facts().stream().filter(fact -> fact.id().equals(fid)).findFirst().orElseThrow();
        return new FactChange(result, repository.touch(owner, id));
    }

    @Transactional
    CaseRepository.StoredCase deleteFact(UUID owner, UUID id, UUID fid, String tag) {
        writable(owner, id, tag);
        if (factState(id, fid) != EvidenceFacts.State.CONFIRMED) {
            throw new Failure(HttpStatus.CONFLICT, "fact_not_confirmed");
        }
        journal.record(DeletionJournal.Kind.FACT, owner, id, fid);
        jdbc.sql("DELETE FROM case_fact WHERE case_id = :id AND id = :fid")
                .param("id", id).param("fid", fid).update();
        return repository.touch(owner, id);
    }

    private EvidenceFacts.State factState(UUID id, UUID fid) {
        return jdbc.sql("SELECT state FROM case_fact WHERE case_id = :id AND id = :fid")
                .param("id", id).param("fid", fid).query(String.class).optional()
                .map(EvidenceFacts.State::valueOf).orElseThrow(() -> new Failure(HttpStatus.NOT_FOUND, "fact_not_found"));
    }

    private void writable(UUID owner, UUID id, String tag) {
        var row = cases.get(owner, id, true);
        CaseService.requireVersion(row, tag);
        if (row.status() == CaseService.Status.CLOSED) throw new Failure(HttpStatus.CONFLICT, "case_closed");
    }

    private void checkFactLimit(UUID id, int incoming) {
        int count = jdbc.sql("SELECT count(*) FROM case_fact WHERE case_id = :id")
                .param("id", id).query(Integer.class).single();
        if (count + incoming > 100) throw new Failure(HttpStatus.CONFLICT, "fact_limit");
    }

    private EvidenceFacts.Fact insert(UUID caseId, EvidenceFacts.Kind kind, EvidenceFacts.Value value,
                                      EvidenceFacts.Source source) {
        UUID id = UUID.randomUUID();
        var state = source == null ? EvidenceFacts.State.CONFIRMED : EvidenceFacts.State.PENDING;
        var origin = source == null ? EvidenceFacts.Origin.MANUAL : EvidenceFacts.Origin.DETERMINISTIC;
        jdbc.sql("""
                INSERT INTO case_fact (id, case_id, attachment_id, origin, state, kind, text_value, amount,
                    date_value, date_precision, source_start, source_end, decided_at)
                VALUES (:id, :caseId, :aid, :origin, :state, :kind, :text, :amount, :date, :precision, :start, :end,
                    CASE WHEN :state <> 'PENDING' THEN CURRENT_TIMESTAMP END)
                """).param("id", id).param("caseId", caseId).param("aid", source == null ? null : source.attachmentId())
                .param("origin", origin.name()).param("state", state.name()).param("kind", kind.name())
                .param("text", value.text()).param("amount", value.amount() == null ? null : new BigDecimal(value.amount()))
                .param("date", value.date()).param("precision", value.precision() == null ? null : value.precision().name())
                .param("start", source == null ? null : source.start()).param("end", source == null ? null : source.end())
                .update();
        return new EvidenceFacts.Fact(id, kind, value, state, origin, source);
    }

    private static String decode(byte[] bytes) {
        if (bytes.length > 256 * 1024) throw new Failure(HttpStatus.CONTENT_TOO_LARGE, "attachment_too_large");
        try {
            var value = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (!value.isBlank() && value.chars().noneMatch(c -> Character.isISOControl(c)
                    && c != '\t' && c != '\n' && c != '\r')
                    && value.lines().noneMatch(line -> line.length() > 8192)
                    && !value.stripLeading().startsWith("<") && !value.startsWith("%PDF-")) return value;
        } catch (CharacterCodingException exception) {
            throw new Failure(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_attachment_encoding");
        }
        throw new Failure(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_attachment_content");
    }

    private static byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    record Attachment(UUID id, String name, int sizeBytes, Instant createdAt, String extractionWarning) {}
    record Workspace(CaseRepository.StoredCase row, List<Attachment> attachments, List<EvidenceFacts.Fact> facts) {}
    record Upload(Attachment attachment, List<EvidenceFacts.Fact> facts, CaseRepository.StoredCase row) {}
    record FactChange(EvidenceFacts.Fact fact, CaseRepository.StoredCase row) {}
}
