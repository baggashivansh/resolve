package in.resolve.cases;

import in.resolve.ApiErrors.Failure;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

final class EvidenceFacts {
    enum Kind {
        ORDER_REFERENCE, REFUND_REFERENCE, PURCHASE, CANCELLATION, RETURN, REFUND_PROMISE,
        MERCHANT_RESPONSE, REFUND_ISSUED, PAYMENT, DISPUTED_AMOUNT, REFUND_AMOUNT, EXPECTED_CHARGE,
        PAYMENT_CREDIT, SUPPORTING_RECORD, NOTE
    }
    enum Precision { DAY, MONTH, YEAR }
    enum State { PENDING, CONFIRMED, REJECTED }
    enum Origin { DETERMINISTIC, MANUAL }

    private static final Set<Kind> DATED = Set.of(Kind.PURCHASE, Kind.CANCELLATION, Kind.RETURN);
    private static final Set<Kind> MONEY = Set.of(Kind.PAYMENT, Kind.DISPUTED_AMOUNT, Kind.REFUND_AMOUNT,
            Kind.EXPECTED_CHARGE, Kind.PAYMENT_CREDIT);
    private static final Set<Kind> TEXT = Set.of(Kind.ORDER_REFERENCE, Kind.REFUND_REFERENCE,
            Kind.SUPPORTING_RECORD, Kind.NOTE);
    private static final Map<String, Kind> LABELS = Map.ofEntries(
            Map.entry("order reference", Kind.ORDER_REFERENCE), Map.entry("invoice reference", Kind.ORDER_REFERENCE),
            Map.entry("refund reference", Kind.REFUND_REFERENCE), Map.entry("purchase date", Kind.PURCHASE),
            Map.entry("cancellation date", Kind.CANCELLATION), Map.entry("return date", Kind.RETURN),
            Map.entry("refund promise", Kind.REFUND_PROMISE), Map.entry("merchant response", Kind.MERCHANT_RESPONSE),
            Map.entry("refund issued", Kind.REFUND_ISSUED), Map.entry("purchase amount", Kind.PAYMENT),
            Map.entry("charged amount", Kind.PAYMENT), Map.entry("disputed amount", Kind.DISPUTED_AMOUNT),
            Map.entry("refund amount", Kind.REFUND_AMOUNT), Map.entry("expected amount", Kind.EXPECTED_CHARGE));
    private static final Pattern LINE = Pattern.compile("(?m)^[ \\t]*([A-Za-z ]{1,30}):[ \\t]*([^\\r\\n]{1,200})$");
    private static final Pattern INR = Pattern.compile("(?:INR[ \\t]+|₹[ \\t]*)([0-9]{1,10}(?:\\.[0-9]{1,2})?)");
    private static final Pattern DECIMAL = Pattern.compile("[0-9]{1,10}\\.[0-9]{2}");
    private static final DateTimeFormatter WRITTEN = DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.ENGLISH)
            .withResolverStyle(ResolverStyle.STRICT);

    private EvidenceFacts() {}

    static Extraction extract(String text) {
        var scanner = LINE.matcher(text);
        var items = new ArrayList<Candidate>();
        boolean unresolved = false;
        while (scanner.find()) {
            var kind = LABELS.get(scanner.group(1).strip().toLowerCase(Locale.ROOT));
            if (kind == null) continue;
            var raw = scanner.group(2).strip();
            if (scanner.end() - scanner.start() > 200 || items.size() == 10) {
                unresolved = true;
                continue;
            }
            try {
                var value = extractValue(kind, raw);
                if (!valid(kind, value)) throw new IllegalArgumentException();
                items.add(new Candidate(kind, value, scanner.start(), scanner.end(), scanner.group()));
            } catch (DateTimeParseException | IllegalArgumentException exception) {
                unresolved = true;
            }
        }
        return new Extraction(List.copyOf(items), unresolved || items.isEmpty()
                ? "Some details need manual review. Use explicit labels, INR amounts and unambiguous dates." : null);
    }

    private static Value extractValue(Kind kind, String raw) {
        if (raw.isBlank()) throw new IllegalArgumentException();
        if (MONEY.contains(kind)) {
            var number = INR.matcher(raw);
            if (!number.matches()) throw new IllegalArgumentException();
            return new Value(null, new BigDecimal(number.group(1)).setScale(2).toPlainString(), null, null);
        }
        if (DATED.contains(kind)) {
            if (raw.matches("[0-9]{4}")) return new Value(null, null, Year.parse(raw).atDay(1), Precision.YEAR);
            if (raw.matches("[0-9]{4}-[0-9]{2}")) {
                return new Value(null, null, YearMonth.parse(raw).atDay(1), Precision.MONTH);
            }
            var date = raw.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") ? LocalDate.parse(raw) : LocalDate.parse(raw, WRITTEN);
            return new Value(null, null, date, Precision.DAY);
        }
        return new Value(raw, null, null, null);
    }

    static void validate(Kind kind, Value v) {
        if (!valid(kind, v)) {
            throw new Failure(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_fact");
        }
    }

    private static boolean valid(Kind kind, Value v) {
        return kind != null && v != null && !invalidAmount(kind, v) && !invalidDate(v) && !invalidText(kind, v)
                && (v.text() != null || v.amount() != null || v.date() != null)
                && (!DATED.contains(kind) || v.date() != null);
    }

    private static boolean invalidAmount(Kind kind, Value v) {
        return v.amount() == null ? MONEY.contains(kind)
                : !(MONEY.contains(kind) || kind == Kind.REFUND_PROMISE) || !DECIMAL.matcher(v.amount()).matches();
    }

    private static boolean invalidText(Kind kind, Value v) {
        return v.text() == null ? TEXT.contains(kind)
                : v.text().isBlank() || v.text().length() > 1000 || v.text().chars().anyMatch(Character::isISOControl);
    }

    private static boolean invalidDate(Value v) {
        if (v.date() == null) return v.precision() != null;
        return v.precision() == null || v.date().getYear() < 1 || v.date().getYear() > 9999
                || v.precision() != Precision.DAY && v.date().getDayOfMonth() != 1
                || v.precision() == Precision.YEAR && v.date().getMonthValue() != 1;
    }

    record Value(String text, String amount, LocalDate date, Precision precision) {
    }
    record Candidate(Kind kind, Value value, int start, int end, String excerpt) {}
    record Extraction(List<Candidate> candidates, String warning) {}
    record Source(UUID attachmentId, int start, int end, String excerpt) {}
    record Fact(UUID id, Kind kind, Value value, State state, Origin origin, Source source) {}
}
