package in.resolve.cases;

import in.resolve.ApiErrors.Failure;
import in.resolve.identity.SessionController;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cases")
class CaseController {
    private final CaseService cases;
    private final SessionController sessions;

    CaseController(CaseService cases, SessionController sessions) {
        this.cases = cases;
        this.sessions = sessions;
    }

    @GetMapping
    CaseList list(@AuthenticationPrincipal OidcUser user, @RequestParam(required = false) String cursor,
                  @RequestParam(defaultValue = "20") int limit) {
        return cases.list(sessions.accountId(user), cursor, limit);
    }

    @PostMapping
    ResponseEntity<CaseView> create(@AuthenticationPrincipal OidcUser user,
                                    @RequestHeader("Idempotency-Key") UUID key, @Valid @RequestBody Create input) {
        var result = cases.create(sessions.accountId(user), key, input);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .location(URI.create("/api/v1/cases/" + result.row().id()))
                .eTag(etag(result.row())).body(CaseView.from(result.row()));
    }

    @GetMapping("/{id}")
    ResponseEntity<CaseView> get(@AuthenticationPrincipal OidcUser user, @PathVariable UUID id) {
        return response(cases.get(sessions.accountId(user), id, false));
    }

    @PatchMapping("/{id}")
    ResponseEntity<CaseView> update(@AuthenticationPrincipal OidcUser user, @PathVariable UUID id,
                                    @RequestHeader(value = "If-Match", required = false) String version,
                                    @RequestBody JsonNode input) {
        return response(cases.update(sessions.accountId(user), id, version, Update.from(input)));
    }

    private static ResponseEntity<CaseView> response(CaseRepository.StoredCase row) {
        return ResponseEntity.ok().eTag(etag(row)).body(CaseView.from(row));
    }

    static String etag(CaseRepository.StoredCase row) {
        return "\"" + row.version() + "\"";
    }

    record Create(@NotNull CaseService.Kind kind,
                  @NotBlank @Size(max = 120) @Pattern(regexp = "[^\\p{Cntrl}]+") String title,
                  @NotBlank @Size(max = 120) @Pattern(regexp = "[^\\p{Cntrl}]+") String merchant) {
        Create {
            title = title == null ? null : title.strip();
            merchant = merchant == null ? null : merchant.strip();
        }
    }

    record Update(String title, String merchant, CaseService.Status status, boolean followUpPresent,
                  LocalDate followUpOn) {
        private static final Set<String> FIELDS = Set.of("title", "merchant", "status", "followUpOn");

        static Update from(JsonNode raw) {
            if (!raw.isObject() || raw.isEmpty() || !FIELDS.containsAll(raw.propertyNames())) {
                throw new Failure(HttpStatus.BAD_REQUEST, "invalid_request");
            }
            try {
                String status = text(raw.get("status"), false);
                var date = raw.get("followUpOn");
                String dateText = date == null || date.isNull() ? null : text(date, false);
                if (dateText != null && !dateText.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                    throw new IllegalArgumentException();
                }
                return new Update(text(raw.get("title"), true), text(raw.get("merchant"), true),
                        status == null ? null : CaseService.Status.valueOf(status), raw.has("followUpOn"),
                        dateText == null ? null : LocalDate.parse(dateText));
            } catch (IllegalArgumentException | DateTimeParseException exception) {
                throw new Failure(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_fields");
            }
        }

        private static String text(JsonNode node, boolean strip) {
            if (node == null) return null;
            if (!node.isString()) throw new IllegalArgumentException();
            var value = strip ? node.asString().strip() : node.asString();
            if (value.isBlank() || value.length() > 120 || value.chars().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException();
            }
            return value;
        }
    }

    record CaseList(List<CaseView> items, String nextCursor) {}

    record CaseView(UUID id, CaseService.Kind kind, String title, String merchant, CaseService.Status status,
                    LocalDate followUpOn, Instant updatedAt) {
        static CaseView from(CaseRepository.StoredCase row) {
            return new CaseView(row.id(), row.kind(), row.title(), row.merchant(), row.status(),
                    row.followUpOn(), row.updatedAt());
        }
    }
}
