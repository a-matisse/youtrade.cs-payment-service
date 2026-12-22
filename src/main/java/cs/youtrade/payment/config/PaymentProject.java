package cs.youtrade.payment.config;

import org.springframework.boot.context.properties.bind.ConstructorBinding;

public record PaymentProject(HeleketCredentials heleket, TrybitCredentials trybit, PlategaCredentials platega,
                             DmpayCredentials dmpay) {
    @ConstructorBinding
    public PaymentProject {
    }

    public PaymentProject(HeleketCredentials heleket, TrybitCredentials trybit, PlategaCredentials platega) {
        this(heleket, trybit, platega, null);
    }
}
