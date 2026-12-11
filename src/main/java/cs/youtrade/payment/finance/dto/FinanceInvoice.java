package cs.youtrade.payment.finance.dto;

import cs.youtrade.payment.api.finance.PaymentFinance;

import java.math.BigDecimal;
import java.time.Instant;

public record FinanceInvoice(String invoiceId, Instant createdAt, BigDecimal receivedAmountUsd, PaymentFinance details) {
}
