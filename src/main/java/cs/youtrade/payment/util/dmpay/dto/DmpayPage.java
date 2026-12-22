package cs.youtrade.payment.util.dmpay.dto;

import java.util.List;

public record DmpayPage(int total, List<DmpayInvoice> items) {
}
