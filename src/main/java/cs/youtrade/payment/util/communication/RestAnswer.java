package cs.youtrade.payment.util.communication;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public class RestAnswer<T> {
    private final int status;
    private final T response;

    private final String retryAfter;

    public RestAnswer(int status, T response) {
        this(status, response, null);
    }

    public RestAnswer(int status) {
        this(status, null);
    }

    public static <T> RestAnswer<T> getErrorAns() {
        return new RestAnswer<>(500);
    }
}
