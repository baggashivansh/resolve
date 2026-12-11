package in.resolve.cases;

import in.resolve.ApiErrors.Failure;
import in.resolve.DeletionJournal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Base64;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CaseService {
    enum Kind { DELAYED_REFUND, INCORRECT_CHARGE }
    enum Status { OPEN, WAITING_FOR_MERCHANT, CLOSED }

    private final CaseRepository repository;
    private final DeletionJournal journal;
    private final byte[] cursorKey = new SecureRandom().generateSeed(32);

    CaseService(CaseRepository repository, DeletionJournal journal) {
        this.repository = repository;
        this.journal = journal;
    }

    @Transactional
    Creation create(UUID owner, UUID key, CaseController.Create input) {
        var fingerprint = fingerprint(input);
        repository.lockAccount(owner);
        var prior = repository.findByKey(owner, key);
        if (prior.isPresent()) {
            if (!HexFormat.of().formatHex(fingerprint).equals(prior.get().fingerprint())) {
                throw new Failure(HttpStatus.CONFLICT, "create_key_conflict");
            }
            return new Creation(prior.get().row(), false);
        }
        if (repository.count(owner) >= 25) {
            throw new Failure(HttpStatus.CONFLICT, "case_limit");
        }
        return new Creation(repository.create(owner, key, fingerprint, input), true);
    }

    CaseController.CaseList list(UUID owner, String cursor, int limit) {
        if (limit < 1 || limit > 50) {
            throw new Failure(HttpStatus.BAD_REQUEST, "invalid_limit");
        }
        var anchor = cursor == null ? null : decode(owner, cursor);
        var rows = repository.list(owner, anchor == null ? null : anchor.updatedAt(),
                anchor == null ? null : anchor.id(), limit + 1);
        var items = rows.stream().limit(limit).map(CaseController.CaseView::from).toList();
        return new CaseController.CaseList(items, rows.size() > limit ? encode(owner, rows.get(limit - 1)) : null);
    }

    CaseRepository.StoredCase get(UUID owner, UUID id, boolean lock) {
        return repository.find(owner, id, lock)
                .orElseThrow(() -> new Failure(HttpStatus.NOT_FOUND, "case_not_found"));
    }

    @Transactional
    CaseRepository.StoredCase update(UUID owner, UUID id, String version, CaseController.Update patch) {
        var current = get(owner, id, true);
        requireVersion(current, version);
        var status = patch.status() == null ? current.status() : patch.status();
        if (current.status() == Status.CLOSED && (patch.title() != null || patch.merchant() != null
                || patch.followUpPresent() || status != Status.OPEN)) {
            throw new Failure(HttpStatus.CONFLICT, "case_closed");
        }
        var title = patch.title() == null ? current.title() : patch.title();
        var merchant = patch.merchant() == null ? current.merchant() : patch.merchant();
        LocalDate date = patch.followUpPresent() ? patch.followUpOn() : current.followUpOn();
        return repository.update(owner, id, title, merchant, status, date);
    }

    @Transactional
    void delete(UUID owner, UUID id, String version) {
        requireVersion(get(owner, id, true), version);
        journal.record(DeletionJournal.Kind.CASE, owner, id, null);
        repository.delete(owner, id);
    }

    static void requireVersion(CaseRepository.StoredCase row, String version) {
        if (version == null) {
            throw new Failure(HttpStatus.PRECONDITION_REQUIRED, "version_required");
        }
        if (!CaseController.etag(row).equals(version)) {
            throw new Failure(HttpStatus.PRECONDITION_FAILED, "stale_version");
        }
    }

    private static byte[] fingerprint(CaseController.Create input) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String value : new String[]{input.kind().name(), input.title(), input.merchant()}) {
                digest.update(value.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return digest.digest();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private String encode(UUID owner, CaseRepository.StoredCase row) {
        var payload = row.updatedAt() + "|" + row.id();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.US_ASCII))
                + "." + HexFormat.of().formatHex(sign(owner, payload));
    }

    private Cursor decode(UUID owner, String cursor) {
        try {
            var parts = cursor.length() <= 160 ? cursor.split("\\.", -1) : new String[0];
            if (parts.length != 2) throw new IllegalArgumentException();

            var payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.US_ASCII);
            if (!MessageDigest.isEqual(sign(owner, payload), HexFormat.of().parseHex(parts[1]))) {
                throw new IllegalArgumentException();
            }

            int separator = payload.indexOf('|');
            return new Cursor(OffsetDateTime.parse(payload.substring(0, separator)),
                    UUID.fromString(payload.substring(separator + 1)));
        } catch (IllegalArgumentException | DateTimeParseException exception) {
            throw new Failure(HttpStatus.BAD_REQUEST, "invalid_cursor");
        }
    }

    private byte[] sign(UUID owner, String payload) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(cursorKey, "HmacSHA256"));
            return mac.doFinal(("case-list:v1:" + owner + ":" + payload).getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Cursor signing unavailable", exception);
        }
    }

    private record Cursor(OffsetDateTime updatedAt, UUID id) {}

    record Creation(CaseRepository.StoredCase row, boolean created) {}
}
