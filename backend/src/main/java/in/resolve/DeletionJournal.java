package in.resolve;

import in.resolve.ApiErrors.Failure;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

@Service
@DependsOnDatabaseInitialization
public class DeletionJournal implements AutoCloseable {
    public enum Kind { ACCOUNT, CASE, ATTACHMENT, FACT }

    private static final String ZERO_HASH = "0".repeat(64);
    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;
    private final Path directory;
    private FileChannel lockFile;
    private long sequence;
    private String digest = ZERO_HASH;
    private volatile boolean available = true;

    public DeletionJournal(JdbcClient jdbc, TransactionTemplate transactions, Environment environment,
                           @Value("${resolve.deletion.directory:}") String directory,
                           @Value("${resolve.deletion.restore-mode:false}") boolean restoring,
                           @Value("${resolve.deletion.restore-watermark:}") String expected) throws IOException {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.directory = directory.isBlank() ? null : Path.of(directory).toAbsolutePath().normalize();
        if (this.directory == null) {
            if (restoring || !expected.isBlank() || !environment.acceptsProfiles(Profiles.of("local"))) {
                throw new IllegalStateException("A deletion journal is required");
            }
            return;
        }
        if (restoring && expected.isBlank()) {
            throw new IllegalStateException("Restore requires an independent deletion watermark");
        }
        openAndReplay(expected);
    }

    private void openAndReplay(String expected) throws IOException {
        try {
            requirePermissions(directory, "rwx------", true);
            var lock = directory.resolve(".lock");
            lockFile = FileChannel.open(lock, java.util.Set.of(StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    LinkOption.NOFOLLOW_LINKS), PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rw-------")));
            requirePermissions(lock, "rw-------", false);
            if (lockFile.tryLock() == null) throw new IOException("Deletion journal is already in use");
            var records = readJournal();
            if (!expected.isBlank() && !watermark().equals(expected)) {
                throw new IOException("Deletion journal does not match the expected watermark");
            }
            transactions.executeWithoutResult(status -> records.forEach(this::apply));
        } catch (IOException | RuntimeException failure) {
            close();
            throw failure;
        }
    }

    private ArrayList<Entry> readJournal() throws IOException {
        var records = new ArrayList<Entry>();
        try (var paths = Files.list(directory)) {
            for (var path : paths.sorted().toList()) {
                String name = path.getFileName().toString();
                if (".lock".equals(name) || ".pending".equals(name)) continue;
                requirePermissions(path, "rw-------", false);
                if (!name.equals(filename(sequence + 1)) || Files.size(path) > 256) {
                    throw new IOException("Deletion journal entry is missing or invalid");
                }
                String data = Files.readString(path, StandardCharsets.US_ASCII);
                var entry = Entry.parse(data, digest);
                records.add(entry);
                sequence++;
                digest = hash(data);
            }
        }
        return records;
    }

    @org.springframework.transaction.annotation.Transactional
    public void deleteAccount(UUID owner) {
        boolean exists = jdbc.sql("SELECT id FROM account WHERE id = :owner FOR UPDATE")
                .param("owner", owner).query(UUID.class).optional().isPresent();
        if (!exists) throw new Failure(HttpStatus.NOT_FOUND, "account_not_found");
        record(Kind.ACCOUNT, owner, null, null);
        jdbc.sql("DELETE FROM account WHERE id = :owner").param("owner", owner).update();
    }

    public boolean available() { return available; }

    public synchronized String watermark() { return sequence + ":" + digest; }

    public synchronized void record(Kind kind, UUID owner, UUID caseId, UUID resource) {
        if (!available) throw unavailable();
        if (directory == null) return;
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Deletion journal requires a database transaction");
        }
        var entry = new Entry(kind, owner, caseId, resource);
        try {
            persist(entry);
        } catch (IOException e) {
            available = false;
            throw unavailable();
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) available = false;
            }
        });
    }

    private void persist(Entry entry) throws IOException {
        String data = entry.encode(digest);
        var pending = directory.resolve(".pending");
        Files.deleteIfExists(pending);
        try (var segment = FileChannel.open(pending,
                java.util.Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE),
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))) {
            var content = ByteBuffer.wrap(data.getBytes(StandardCharsets.US_ASCII));
            while (content.hasRemaining()) segment.write(content);
            segment.force(true);
        }
        Files.move(pending, directory.resolve(filename(sequence + 1)), StandardCopyOption.ATOMIC_MOVE);
        try (var parent = FileChannel.open(directory, StandardOpenOption.READ)) {
            parent.force(true);
        }
        sequence++;
        digest = hash(data);
    }

    private void apply(Entry entry) {
        switch (entry.kind()) {
            case ACCOUNT -> jdbc.sql("DELETE FROM account WHERE id = :owner").param("owner", entry.owner()).update();
            case CASE -> jdbc.sql("DELETE FROM grievance_case WHERE owner_id = :owner AND id = :caseId")
                    .param("owner", entry.owner()).param("caseId", entry.caseId()).update();
            case ATTACHMENT -> replayChild(entry, """
                    DELETE FROM evidence_attachment USING grievance_case
                    WHERE evidence_attachment.id = :resource AND evidence_attachment.case_id = :caseId
                      AND grievance_case.id = :caseId AND grievance_case.owner_id = :owner
                    """);
            case FACT -> replayChild(entry, """
                    DELETE FROM case_fact USING grievance_case
                    WHERE case_fact.id = :resource AND case_fact.case_id = :caseId
                      AND grievance_case.id = :caseId AND grievance_case.owner_id = :owner
                    """);
        }
    }

    private void replayChild(Entry entry, String delete) {
        if (jdbc.sql(delete).param("owner", entry.owner()).param("caseId", entry.caseId())
                .param("resource", entry.resource()).update() != 0) {
            jdbc.sql("UPDATE grievance_case SET version = version + 1, updated_at = clock_timestamp() WHERE id = :caseId")
                    .param("caseId", entry.caseId()).update();
        }
    }

    private static Failure unavailable() {
        return new Failure(HttpStatus.SERVICE_UNAVAILABLE, "deletion_journal_unavailable");
    }

    private static String filename(long number) {
        return String.format(Locale.ROOT, "%020d.entry", number);
    }

    private static void requirePermissions(Path path, String permissions, boolean isDirectory) throws IOException {
        boolean correctType = isDirectory ? Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)
                : Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
        if (!correctType || !Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS)
                .equals(PosixFilePermissions.fromString(permissions))) {
            throw new IOException("Deletion journal permissions or file type are invalid");
        }
        var expected = path.getFileSystem().getUserPrincipalLookupService()
                .lookupPrincipalByName(System.getProperty("user.name"));
        if (!Files.getOwner(path, LinkOption.NOFOLLOW_LINKS).equals(expected)) {
            throw new IOException("Deletion journal must be owned by the application user");
        }
    }

    private static String hash(String data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(data.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    @PreDestroy
    @Override
    public void close() throws IOException {
        if (lockFile != null) lockFile.close();
    }

    private record Entry(Kind kind, UUID owner, UUID caseId, UUID resource) {
        String encode(String previous) {
            String payload = kind + " " + owner + " " + caseId + " " + resource + " " + previous;
            return payload + " " + hash(payload) + "\n";
        }

        static Entry parse(String data, String previous) throws IOException {
            var parts = data.strip().split(" ");
            try {
                if (parts.length != 6 || !parts[4].equals(previous)) throw new IllegalArgumentException();
                var entry = new Entry(Kind.valueOf(parts[0]), UUID.fromString(parts[1]), nullableId(parts[2]),
                        nullableId(parts[3]));
                if (!entry.valid() || !entry.encode(previous).equals(data)) throw new IllegalArgumentException();
                return entry;
            } catch (IllegalArgumentException e) {
                throw new IOException("Deletion journal entry is invalid");
            }
        }

        private boolean valid() {
            return switch (kind) {
                case ACCOUNT -> caseId == null && resource == null;
                case CASE -> caseId != null && resource == null;
                case ATTACHMENT, FACT -> caseId != null && resource != null;
            };
        }

        private static UUID nullableId(String value) {
            return "null".equals(value) ? null : UUID.fromString(value);
        }
    }
}
