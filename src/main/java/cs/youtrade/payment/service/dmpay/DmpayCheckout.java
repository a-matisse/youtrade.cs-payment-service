package cs.youtrade.payment.service.dmpay;

public record DmpayCheckout(DmpayBinding binding, String url) {
    @Override
    public String toString() {
        return "DmpayCheckout[redacted]";
    }
}
