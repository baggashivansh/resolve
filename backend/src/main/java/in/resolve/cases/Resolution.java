package in.resolve.cases;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static in.resolve.cases.EvidenceFacts.Kind.*;

final class Resolution {
    private static final LocalDate REVIEWED = LocalDate.of(2026, 12, 10);
    private static final String SOURCE = "https://consumeraffairs.gov.in/pages/nch";

    private Resolution() {}

    static View prepare(EvidenceService.Workspace workspace, LocalDate today) {
        var row = workspace.row();
        var confirmed = workspace.facts().stream()
                .filter(fact -> fact.state() == EvidenceFacts.State.CONFIRMED)
                .sorted(Comparator.comparing((EvidenceFacts.Fact fact) -> fact.value().date(),
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(EvidenceFacts.Fact::id)).toList();
        var grouped = new EnumMap<EvidenceFacts.Kind, List<EvidenceFacts.Fact>>(EvidenceFacts.Kind.class);
        confirmed.forEach(fact -> grouped.computeIfAbsent(fact.kind(), key -> new ArrayList<>()).add(fact));
        var timeline = confirmed.stream().map(fact -> new Entry(fact.id(), fact.value().date(),
                fact.value().precision(), uncertain(fact, confirmed))).toList();
        var gaps = gaps(row.kind(), grouped);
        var remedy = row.kind() == CaseService.Kind.DELAYED_REFUND
                ? "Please review the refund and confirm its status and reference."
                : "Please review the charge and correct any discrepancy.";
        var disputed = gaps.stream().flatMap(gap -> gap.relatedFactIds().stream()).collect(Collectors.toSet());
        var unresolved = new StringBuilder();
        var details = new StringBuilder();
        var narrative = new StringBuilder();
        for (var fact : confirmed) {
            String line = "- " + label(fact.kind()) + ": " + describe(fact.value());
            (disputed.contains(fact.id()) ? unresolved : narrative).append(line).append('\n');
            details.append(line);
            if (fact.source() != null) {
                details.append(" [evidence ").append(fact.source().attachmentId()).append("]");
            }
            details.append('\n');
        }
        String text = "To " + row.merchant() + "\n\nRe: " + row.title() + "\n\n" + remedy + "\n"
                + (narrative.isEmpty() ? "" : "\nDetails reviewed:\n" + narrative)
                + (unresolved.isEmpty() ? "" : "\nUnresolved amount discrepancy. The correct amount requires verification:\n"
                        + unresolved)
                + "\nThank you.\n";
        boolean current = !today.isBefore(REVIEWED) && !today.isAfter(REVIEWED.plusDays(90));
        boolean prepared = grouped.containsKey(ORDER_REFERENCE) && grouped.containsKey(MERCHANT_RESPONSE);
        var guidance = current && prepared
                ? new Guidance("AVAILABLE", "National Consumer Helpline", SOURCE, REVIEWED,
                        "For Indian consumer grievances, this is a pre-litigation resource. Check whether it applies to your case.")
                : new Guidance("UNRESOLVED", null, null, REVIEWED, current
                        ? "Confirm an order reference and merchant response before considering escalation."
                        : "The escalation source requires a fresh review.");
        return new View(timeline, gaps, guidance, new Draft(text, row.version()), details.toString());
    }

    private static List<Gap> gaps(CaseService.Kind kind,
                                  EnumMap<EvidenceFacts.Kind, List<EvidenceFacts.Fact>> grouped) {
        var gaps = new ArrayList<Gap>();
        require(gaps, grouped, "order_reference", "Order or invoice reference", ORDER_REFERENCE);
        require(gaps, grouped, "merchant_response", "Merchant response", MERCHANT_RESPONSE);
        if (kind == CaseService.Kind.DELAYED_REFUND) {
            require(gaps, grouped, "purchase_amount", "Purchase amount", PAYMENT);
            require(gaps, grouped, "cancellation_return", "Cancellation or return evidence", CANCELLATION, RETURN);
            require(gaps, grouped, "refund_promise", "Refund promise", REFUND_PROMISE);
            require(gaps, grouped, "refund_reference", "Refund reference", REFUND_REFERENCE);
            require(gaps, grouped, "payment_credit", "Evidence of a refund credit or its current status", PAYMENT_CREDIT);
        } else {
            require(gaps, grouped, "expected_amount", "Expected charge amount", EXPECTED_CHARGE);
            require(gaps, grouped, "actual_amount", "Actual charged amount", PAYMENT);
            require(gaps, grouped, "supporting_record", "Supporting receipt or statement", SUPPORTING_RECORD);
        }
        for (var entry : grouped.entrySet()) {
            var amounts = entry.getValue().stream().filter(fact -> fact.value().amount() != null).toList();
            if (amounts.stream().map(fact -> fact.value().amount()).distinct().count() > 1) {
                gaps.add(new Gap("conflict_" + entry.getKey().name().toLowerCase(java.util.Locale.ROOT),
                        "Different amounts recorded for " + label(entry.getKey()) + ". Check whether they refer to the same order.",
                        amounts.stream().map(EvidenceFacts.Fact::id).toList()));
            }
        }
        return List.copyOf(gaps);
    }

    static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    private static void require(List<Gap> gaps, EnumMap<EvidenceFacts.Kind, List<EvidenceFacts.Fact>> confirmed,
                                String code, String label, EvidenceFacts.Kind... kinds) {
        if (java.util.Arrays.stream(kinds).noneMatch(confirmed::containsKey)) {
            gaps.add(new Gap(code, label, List.of()));
        }
    }

    private static boolean uncertain(EvidenceFacts.Fact fact, List<EvidenceFacts.Fact> confirmed) {
        var value = fact.value();
        return value.precision() != EvidenceFacts.Precision.DAY || confirmed.stream().anyMatch(other ->
                !other.id().equals(fact.id()) && value.date().equals(other.value().date()));
    }

    private static String describe(EvidenceFacts.Value value) {
        var fields = new ArrayList<String>();
        if (value.date() != null) {
            var day = value.date().toString();
            fields.add(switch (value.precision()) {
                case DAY -> day;
                case MONTH -> day.substring(0, 7);
                case YEAR -> day.substring(0, 4);
            });
        }
        if (value.amount() != null) fields.add("INR " + value.amount());
        if (value.text() != null) fields.add(value.text());
        return String.join(" · ", fields);
    }

    static String label(EvidenceFacts.Kind kind) {
        return kind == REFUND_ISSUED ? "Merchant claimed refund issuance"
                : kind.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    record Entry(UUID factId, LocalDate date, EvidenceFacts.Precision precision, boolean orderUncertain) {}
    record Gap(String code, String label, List<UUID> relatedFactIds) {}
    record Guidance(String status, String route, String sourceUrl, LocalDate reviewedOn, String reason) {}
    record Draft(String text, long caseVersion) {}
    record View(List<Entry> timeline, List<Gap> gaps, Guidance guidance, Draft draft, String chronology) {}
}
