package in.resolve.cases;

import in.resolve.ApiErrors.Failure;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;

@RestController
@RequestMapping("/api/v1/demo")
class DemoController {
    private static final UUID ATTACHMENT_ID = new UUID(1, 1);
    private static final String TEXT = """
            Synthetic demonstration evidence
            Order reference: DEMO-101
            Purchase date: 2026-11-12
            Purchase amount: INR 499.90
            Cancellation date: 2026-11-13
            Refund promise: Refund within seven days
            Merchant response: Checking the refund status
            """;
    private static final byte[] BYTES = TEXT.getBytes(StandardCharsets.UTF_8);
    private static final CaseRepository.StoredCase CASE = new CaseRepository.StoredCase(new UUID(1, 2),
            CaseService.Kind.DELAYED_REFUND, "Synthetic delayed refund", "Example Kite Shop (fictional)",
            CaseService.Status.OPEN, null, 1, Instant.EPOCH);
    private static final List<EvidenceFacts.Fact> CANDIDATES = EvidenceFacts.extract(TEXT).candidates().stream()
            .map(item -> new EvidenceFacts.Fact(new UUID(2, item.start()), item.kind(), item.value(),
                    EvidenceFacts.State.PENDING, EvidenceFacts.Origin.DETERMINISTIC,
                    new EvidenceFacts.Source(ATTACHMENT_ID, item.start(), item.end(), item.excerpt()))).toList();
    private final Semaphore capacity = new Semaphore(2);

    @GetMapping
    ResponseEntity<Demo> demo(HttpServletRequest request, CsrfToken csrf) {
        if (request.getQueryString() != null || request.getContentLengthLong() > 0
                || request.getHeader("Transfer-Encoding") != null) {
            throw new Failure(HttpStatus.BAD_REQUEST, "invalid_request");
        }
        return ResponseEntity.ok().header(csrf.getHeaderName(), csrf.getToken())
                .body(new Demo(CASE.title(), CASE.merchant(), ATTACHMENT_ID, TEXT, CANDIDATES));
    }

    @PostMapping("/preview")
    CaseExport.Preview preview(@RequestBody Selection input) {
        return pack(input).preview(null);
    }

    @PostMapping("/export")
    ResponseEntity<byte[]> export(@RequestBody Selection input) {
        if (!capacity.tryAcquire()) return CaseExport.busy();
        try {
            return CaseExport.archive(pack(input), "resolve-synthetic-demo.zip");
        } finally {
            capacity.release();
        }
    }

    private static CaseExport.Pack pack(Selection input) {
        CaseExport.validateIds(input.acceptedFactIds(), CANDIDATES.size());
        CaseExport.validateIds(input.selectedAttachmentIds(), 1);
        var facts = CANDIDATES.stream().filter(item -> input.acceptedFactIds().contains(item.id()))
                .map(item -> new EvidenceFacts.Fact(item.id(), item.kind(), item.value(), EvidenceFacts.State.CONFIRMED,
                        item.origin(), item.source())).toList();
        if (facts.size() != input.acceptedFactIds().size()
                || input.selectedAttachmentIds().stream().anyMatch(id -> !ATTACHMENT_ID.equals(id))) {
            throw new Failure(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_selection");
        }
        var today = Resolution.today();
        var projection = Resolution.prepare(new EvidenceService.Workspace(CASE, List.of(), facts), today);
        var files = input.selectedAttachmentIds().stream().map(id ->
                new CaseExport.File(new CaseExport.Item(id, "synthetic-evidence.txt", BYTES.length), BYTES)).toList();
        return new CaseExport.Pack(CASE.version(), "SYNTHETIC DEMONSTRATION — DO NOT SUBMIT\n\n"
                + projection.draft().text(), "Synthetic demonstration chronology\n\n" + projection.chronology(), today, files);
    }

    record Selection(List<UUID> acceptedFactIds, List<UUID> selectedAttachmentIds) {}
    record Demo(String title, String merchant, UUID attachmentId, String evidence, List<EvidenceFacts.Fact> facts) {}
}
