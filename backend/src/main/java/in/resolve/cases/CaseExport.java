package in.resolve.cases;

import in.resolve.ApiErrors.Failure;
import in.resolve.identity.SessionController;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RestController
@RequestMapping("/api/v1/cases/{id}")
class CaseExport {
    private final SessionController sessions;
    private final ExportSnapshot snapshots;
    private final java.util.Set<UUID> activeExports = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.Semaphore exportCapacity = new java.util.concurrent.Semaphore(4);
    private final byte[] key = new SecureRandom().generateSeed(32);

    CaseExport(SessionController sessions, ExportSnapshot snapshots) {
        this.sessions = sessions;
        this.snapshots = snapshots;
    }

    @PostMapping("/export-preview")
    Preview preview(@AuthenticationPrincipal OidcUser user, @PathVariable UUID id,
                    @RequestHeader(value = "If-Match", required = false) String tag, @RequestBody Selection input) {
        UUID owner = sessions.accountId(user);
        var pack = snapshots.load(owner, id, tag, input.attachmentIds(), input.draftText());
        long expiry = Instant.now().plusSeconds(300).getEpochSecond();
        return pack.preview(expiry + "." + signature(owner, id, pack, expiry));
    }

    @PostMapping("/export")
    ResponseEntity<byte[]> export(@AuthenticationPrincipal OidcUser user, @PathVariable UUID id,
                                  @RequestHeader(value = "If-Match", required = false) String tag,
                                  @RequestBody Download input) {
        UUID owner = sessions.accountId(user);
        if (!exportCapacity.tryAcquire()) return busy();
        try {
            if (!activeExports.add(owner)) return busy();
            try {
                var pack = snapshots.load(owner, id, tag, input.attachmentIds(), input.draftText());
                verify(owner, id, pack, input.previewToken());
                return archive(pack, "resolve-grievance.zip");
            } finally {
                activeExports.remove(owner);
            }
        } finally {
            exportCapacity.release();
        }
    }

    static ResponseEntity<byte[]> busy() {
        return ResponseEntity.status(429).header("Retry-After", "2").build();
    }

    private void verify(UUID owner, UUID id, Pack pack, String token) {
        try {
            if (token == null || !token.matches("[0-9]{1,12}\\.[0-9a-f]{64}")) throw new IllegalArgumentException();
            int separator = token.indexOf('.');
            long expiry = Long.parseLong(token.substring(0, separator));
            if (expiry <= Instant.now().getEpochSecond() || !MessageDigest.isEqual(
                    HexFormat.of().parseHex(token.substring(separator + 1)),
                    HexFormat.of().parseHex(signature(owner, id, pack, expiry)))) throw new IllegalArgumentException();
        } catch (IllegalArgumentException exception) {
            throw new Failure(HttpStatus.CONFLICT, "invalid_preview");
        }
    }

    private String signature(UUID owner, UUID id, Pack pack, long expiry) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            var ids = pack.files().stream().map(file -> file.item().id()).toList();
            var binding = "grievance:v1|" + owner + "|" + id + "|" + pack.version() + "|" + expiry + "|" + ids + "|";
            mac.update(binding.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(mac.doFinal(pack.draft().getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Export signing unavailable", exception);
        }
    }

    static ResponseEntity<byte[]> archive(Pack pack, String filename) {
        var target = new ByteArrayOutputStream();
        var index = new StringBuilder("Selected evidence may contain sensitive information. Review before sharing.\n");
        try (var zip = new ZipOutputStream(target, StandardCharsets.UTF_8)) {
            write(zip, "complaint.txt", pack.draft().getBytes(StandardCharsets.UTF_8));
            write(zip, "chronology.txt", pack.chronology().getBytes(StandardCharsets.UTF_8));
            for (var entry : pack.files()) {
                String path = "evidence/" + entry.item().id() + ".txt";
                write(zip, path, entry.bytes());
                index.append(path).append(" — ").append(entry.item().name()).append('\n');
            }
            if (pack.files().isEmpty()) index.append("No evidence files selected.\n");
            write(zip, "index.txt", index.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException exception) {
            throw new IllegalStateException("Could not create grievance archive", exception);
        }
        if (target.size() > 3 * 1024 * 1024) throw new Failure(HttpStatus.CONTENT_TOO_LARGE, "export_too_large");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(target.toByteArray());
    }

    private static void write(ZipOutputStream zip, String path, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(bytes);
        zip.closeEntry();
    }

    static void validateIds(List<UUID> ids, int limit) {
        if (ids == null || ids.size() > limit || ids.stream().anyMatch(java.util.Objects::isNull)
                || ids.stream().distinct().count() != ids.size()) {
            throw new Failure(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_selection");
        }
    }

    record Selection(List<UUID> attachmentIds, String draftText) {}
    record Download(List<UUID> attachmentIds, String draftText, String previewToken) {}
    record Item(UUID id, String name, int sizeBytes) {}
    static final class File {
        private final Item item;
        private final byte[] bytes;

        File(Item item, byte[] bytes) {
            this.item = item;
            this.bytes = bytes;
        }

        Item item() { return item; }
        byte[] bytes() { return bytes; }
    }
    record Preview(long caseVersion, String draftText, LocalDate asOf, List<Item> items,
                   int totalInputBytes, String previewToken) {}
    record Pack(long version, String draft, String chronology, LocalDate asOf, List<File> files) {
        Preview preview(String token) {
            return new Preview(version, draft, asOf, files.stream().map(File::item).toList(),
                    files.stream().mapToInt(file -> file.item().sizeBytes()).sum(), token);
        }
    }
}

@Service
class ExportSnapshot {
    private final EvidenceService evidence;

    ExportSnapshot(EvidenceService evidence) {
        this.evidence = evidence;
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
    CaseExport.Pack load(UUID owner, UUID id, String tag, List<UUID> ids, String edited) {
        var workspace = evidence.workspace(owner, id);
        CaseService.requireVersion(workspace.row(), tag);
        CaseExport.validateIds(ids, 10);
        if (edited != null && (edited.isBlank() || edited.getBytes(StandardCharsets.UTF_8).length > 16 * 1024
                || edited.chars().anyMatch(c -> Character.isISOControl(c) && c != '\t' && c != '\n' && c != '\r'))) {
            throw new Failure(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_draft");
        }
        var today = Resolution.today();
        var view = Resolution.prepare(workspace, today);
        var files = ids.stream().sorted().map(aid -> {
            var attachment = workspace.attachments().stream().filter(item -> item.id().equals(aid)).findFirst()
                    .orElseThrow(() -> new Failure(HttpStatus.NOT_FOUND, "attachment_not_found"));
            return new CaseExport.File(new CaseExport.Item(aid, attachment.name(), attachment.sizeBytes()),
                    evidence.content(owner, id, aid));
        }).toList();
        return new CaseExport.Pack(workspace.row().version(), edited == null ? view.draft().text() : edited,
                view.chronology(), today, files);
    }
}
