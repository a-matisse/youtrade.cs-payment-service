package cs.youtrade.payment.util.dmpay.dto;

public record DmpayNotification(String event, String id, DmpayInvoice payment) {
}
