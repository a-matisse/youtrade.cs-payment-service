package cs.youtrade.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("youtrade.payment")
public record PaymentProjectProperties(
        PaymentProject lisTm,
        PaymentProject twisterPay
) {
    public static final String LIS_TM = "lis-tm";
    public static final String TWISTER_PAY = "twister-pay";
}
