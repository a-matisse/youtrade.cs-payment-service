package cs.youtrade.payment.controller.platega.dto;

public record PlategaBuyer(String buyerEmail, String buyerId) {
    @Override
    public String toString() {
        return "PlategaBuyer[redacted]";
    }
}
