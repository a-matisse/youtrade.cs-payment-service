package cs.youtrade.payment.util.communication;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

@Getter
public class ReadFailure extends ResponseStatusException {
    private final int upstreamStatus;
    private final long delay;

    public ReadFailure(int status, long delay) {
        super(HttpStatus.BAD_GATEWAY, "Financial source unavailable");
        this.upstreamStatus = status;
        this.delay = Math.max(1, delay);
    }

    public static <T> T require(RestAnswer<T> answer) {
        if (answer.getStatus() != 200 || answer.getResponse() == null) {
            throw new ReadFailure(answer.getStatus(), seconds(answer.getRetryAfter()));
        }
        return answer.getResponse();
    }

    public static long seconds(String value) {
        if (value == null) return 60;
        if (value.matches("[0-9]{1,9}")) return Long.parseLong(value);
        try {
            var date = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME);
            return Math.max(1, date.toEpochSecond() - Instant.now().getEpochSecond());
        } catch (DateTimeParseException ignored) {
            return 60;
        }
    }
}
