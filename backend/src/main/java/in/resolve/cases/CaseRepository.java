package in.resolve.cases;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class CaseRepository {
    private static final String COLUMNS = "id, kind, title, merchant, status, follow_up_on, version, updated_at";
    private static final RowMapper<StoredCase> ROW = (rs, index) -> new StoredCase(
            rs.getObject("id", UUID.class), CaseService.Kind.valueOf(rs.getString("kind")),
            rs.getString("title"), rs.getString("merchant"), CaseService.Status.valueOf(rs.getString("status")),
            rs.getObject("follow_up_on", LocalDate.class), rs.getLong("version"),
            rs.getObject("updated_at", OffsetDateTime.class).toInstant());
    private final JdbcClient jdbc;

    CaseRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void lockAccount(UUID owner) {
        jdbc.sql("SELECT id FROM account WHERE id = :owner FOR UPDATE")
                .param("owner", owner).query(UUID.class).optional()
                .orElseThrow(() -> new in.resolve.ApiErrors.Failure(
                        org.springframework.http.HttpStatus.UNAUTHORIZED, "sign_in_required"));
    }

    int count(UUID owner) {
        return jdbc.sql("SELECT count(*) FROM grievance_case WHERE owner_id = :owner")
                .param("owner", owner).query(Integer.class).single();
    }

    Optional<Replay> findByKey(UUID owner, UUID key) {
        return jdbc.sql("SELECT " + COLUMNS + ", encode(create_fingerprint, 'hex') AS fingerprint "
                        + "FROM grievance_case WHERE owner_id = :owner AND create_key = :key")
                .param("owner", owner).param("key", key)
                .query((rs, index) -> new Replay(ROW.mapRow(rs, index), rs.getString("fingerprint"))).optional();
    }

    Optional<StoredCase> find(UUID owner, UUID id, boolean lock) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM grievance_case WHERE owner_id = :owner AND id = :id"
                        + (lock ? " FOR UPDATE" : ""))
                .param("owner", owner).param("id", id).query(ROW).optional();
    }

    List<StoredCase> list(UUID owner, OffsetDateTime before, UUID beforeId, int limit) {
        var query = before == null
                ? jdbc.sql("""
                        SELECT %s FROM grievance_case WHERE owner_id = :owner
                        ORDER BY updated_at DESC, id DESC LIMIT :limit
                        """.formatted(COLUMNS))
                : jdbc.sql("""
                        SELECT %s FROM grievance_case WHERE owner_id = :owner
                        AND (updated_at, id) < (:before, :beforeId)
                        ORDER BY updated_at DESC, id DESC LIMIT :limit
                        """.formatted(COLUMNS)).param("before", before).param("beforeId", beforeId);
        return query.param("owner", owner).param("limit", limit).query(ROW).list();
    }

    StoredCase create(UUID owner, UUID key, byte[] fingerprint, CaseController.Create input) {
        return jdbc.sql("""
                INSERT INTO grievance_case
                    (id, owner_id, kind, title, merchant, status, version, create_key, create_fingerprint)
                VALUES (:id, :owner, :kind, :title, :merchant, 'OPEN', 1, :key, :fingerprint)
                RETURNING %s
                """.formatted(COLUMNS))
                .param("id", UUID.randomUUID()).param("owner", owner).param("kind", input.kind().name())
                .param("title", input.title()).param("merchant", input.merchant())
                .param("key", key).param("fingerprint", fingerprint).query(ROW).single();
    }

    StoredCase update(UUID owner, UUID id, String title, String merchant, CaseService.Status status,
                      LocalDate followUp) {
        return jdbc.sql("""
                UPDATE grievance_case SET title = :title, merchant = :merchant, status = :status,
                    follow_up_on = :followUp, updated_at = clock_timestamp(), version = version + 1
                WHERE owner_id = :owner AND id = :id
                RETURNING %s
                """.formatted(COLUMNS))
                .param("title", title).param("merchant", merchant).param("status", status.name())
                .param("followUp", followUp, java.sql.Types.DATE)
                .param("owner", owner).param("id", id).query(ROW).single();
    }

    StoredCase touch(UUID owner, UUID id) {
        return jdbc.sql("UPDATE grievance_case SET updated_at = clock_timestamp(), version = version + 1 "
                        + "WHERE owner_id = :owner AND id = :id RETURNING " + COLUMNS)
                .param("owner", owner).param("id", id).query(ROW).single();
    }

    void delete(UUID owner, UUID id) {
        jdbc.sql("DELETE FROM grievance_case WHERE owner_id = :owner AND id = :id")
                .param("owner", owner).param("id", id).update();
    }

    List<ExpiredCase> expiredClosedBefore(OffsetDateTime cutoff) {
        return jdbc.sql("""
                SELECT id, owner_id FROM grievance_case WHERE status = 'CLOSED' AND updated_at <= :cutoff
                ORDER BY id FOR UPDATE
                """).param("cutoff", cutoff).query((rs, index) ->
                new ExpiredCase(rs.getObject("id", UUID.class), rs.getObject("owner_id", UUID.class))).list();
    }

    record ExpiredCase(UUID id, UUID owner) {}

    record StoredCase(UUID id, CaseService.Kind kind, String title, String merchant, CaseService.Status status,
                      LocalDate followUpOn, long version, Instant updatedAt) {}

    record Replay(StoredCase row, String fingerprint) {}
}
