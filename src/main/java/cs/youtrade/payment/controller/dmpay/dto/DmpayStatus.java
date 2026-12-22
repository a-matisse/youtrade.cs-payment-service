package cs.youtrade.payment.controller.dmpay.dto;

import cs.youtrade.payment.api.PaymentStatus;
import cs.youtrade.payment.api.TopUpType;

public record DmpayStatus(String id, TopUpType type, PaymentStatus status, String providerStatus) {
}
