package cs.youtrade.payment.finance;

import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.regex.Pattern;

public record FinanceWindow(@JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate from,
                            @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate to, int limit) {
    private static final int MAX_LIMIT = 100;
    private static final int MAX_DAYS = 31;
    private static final Pattern ISO_DAY = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    public static FinanceWindow parse(String from, String to, String limit) {
        try {
            var start = parseDate(from);
            var end = parseDate(to);
            int pageSize = MAX_LIMIT;
            if (limit != null) {
                if (!limit.matches("[0-9]{1,3}")) {
                    throw invalid();
                }
                pageSize = Integer.parseInt(limit);
            }
            if (end.isBefore(start) || ChronoUnit.DAYS.between(start, end) >= MAX_DAYS
                    || pageSize < 1 || pageSize > MAX_LIMIT) {
                throw invalid();
            }
            return new FinanceWindow(start, end, pageSize);
        } catch (DateTimeException e) {
            throw invalid();
        }
    }

    public boolean includes(Instant createdAt) {
        if (createdAt == null) {
            return false;
        }
        var day = createdAt.atOffset(ZoneOffset.UTC).toLocalDate();
        return !day.isBefore(from) && !day.isAfter(to);
    }

    private static LocalDate parseDate(String value) {
        if (value == null || !ISO_DAY.matcher(value).matches()) {
            throw invalid();
        }
        var date = LocalDate.parse(value);
        if (date.getYear() < 1 || date.equals(LocalDate.of(9999, 12, 31))) {
            throw invalid();
        }
        return date;
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid finance dates or limit");
    }
}
