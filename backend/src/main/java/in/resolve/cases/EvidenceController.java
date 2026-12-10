package in.resolve.cases;

import in.resolve.ApiErrors.Failure;
import in.resolve.identity.SessionController;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/cases/{id}")
class EvidenceController {
    private final EvidenceService evidence;
    private final SessionController sessions;

    EvidenceController(EvidenceService evidence, SessionController sessions) {
        this.evidence = evidence;
        this.sessions = sessions;
    }

    @PostMapping(value = "/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<Uploaded> upload(@AuthenticationPrincipal OidcUser user, @PathVariable UUID id,
                                   @RequestHeader(value = "If-Match", required = false) String tag,
                                   @RequestPart("file") MultipartFile file, MultipartHttpServletRequest request) throws IOException {
        if (request.getMultiFileMap().size() != 1 || request.getFiles("file").size() != 1
                || !request.getParameterMap().isEmpty()) {
            throw new Failure(HttpStatus.BAD_REQUEST, "invalid_upload");
        }
        var result = evidence.upload(sessions.accountId(user), id, tag, file.getOriginalFilename(), file.getBytes());
        return ResponseEntity.status(201).eTag(CaseController.etag(result.row()))
                .body(new Uploaded(result.attachment(), result.facts()));
    }

    @GetMapping("/attachments/{aid}")
    ResponseEntity<byte[]> download(@AuthenticationPrincipal OidcUser user, @PathVariable UUID id,
                                    @PathVariable UUID aid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"evidence.txt\"")
                .body(evidence.content(sessions.accountId(user), id, aid));
    }

    @DeleteMapping("/attachments/{aid}")
    ResponseEntity<Void> deleteAttachment(@AuthenticationPrincipal OidcUser user, @PathVariable UUID id,
                                          @PathVariable UUID aid,
                                          @RequestHeader(value = "If-Match", required = false) String tag) {
        var row = evidence.deleteAttachment(sessions.accountId(user), id, aid, tag);
        return ResponseEntity.noContent().eTag(CaseController.etag(row)).build();
    }

    @PostMapping("/facts")
    ResponseEntity<EvidenceFacts.Fact> createFact(@AuthenticationPrincipal OidcUser user, @PathVariable UUID id,
                                                 @RequestHeader(value = "If-Match", required = false) String tag,
                                                 @RequestBody CreateFact input) {
        var result = evidence.createFact(sessions.accountId(user), id, tag, input.kind(), input.value());
        return ResponseEntity.status(201).eTag(CaseController.etag(result.row())).body(result.fact());
    }

    @PatchMapping("/facts/{fid}")
    ResponseEntity<EvidenceFacts.Fact> decide(@AuthenticationPrincipal OidcUser user, @PathVariable UUID id,
                                             @PathVariable UUID fid,
                                             @RequestHeader(value = "If-Match", required = false) String tag,
                                             @RequestBody Decision input) {
        var result = evidence.decide(sessions.accountId(user), id, fid, tag, input.state());
        return ResponseEntity.ok().eTag(CaseController.etag(result.row())).body(result.fact());
    }

    @DeleteMapping("/facts/{fid}")
    ResponseEntity<Void> deleteFact(@AuthenticationPrincipal OidcUser user, @PathVariable UUID id,
                                   @PathVariable UUID fid,
                                   @RequestHeader(value = "If-Match", required = false) String tag) {
        var row = evidence.deleteFact(sessions.accountId(user), id, fid, tag);
        return ResponseEntity.noContent().eTag(CaseController.etag(row)).build();
    }

    record Uploaded(EvidenceService.Attachment attachment, List<EvidenceFacts.Fact> facts) {}
    record CreateFact(EvidenceFacts.Kind kind, EvidenceFacts.Value value) {}
    record Decision(EvidenceFacts.State state) {}
}
