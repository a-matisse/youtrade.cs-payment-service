package cs.youtrade.payment.service.dmpay;

import cs.youtrade.payment.api.PaymentStatus;

public record DmpayResult(PaymentStatus status, String providerStatus) {
}
