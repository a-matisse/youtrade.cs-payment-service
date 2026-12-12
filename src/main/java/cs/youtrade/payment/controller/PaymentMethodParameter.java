package cs.youtrade.payment.controller;

import cs.youtrade.payment.api.PaymentMethod;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PaymentMethodParameter {
    public static PaymentMethod resolve(String value, PaymentMethod defaultMethod) {
        if (value == null && defaultMethod != null) {
            return defaultMethod;
        }
        if (value != null) {
            try {
                return PaymentMethod.valueOf(value);
            } catch (IllegalArgumentException ignored) {
                // Only the names in the HTTP contract are supported.
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment method");
    }

    public static void requireCrypto(String value) {
        if (resolve(value, PaymentMethod.CRYPTO) != PaymentMethod.CRYPTO) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This provider only supports CRYPTO");
        }
    }
}
