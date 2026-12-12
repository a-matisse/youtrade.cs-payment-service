package cs.youtrade.payment.trybit;

import cs.youtrade.payment.config.HeleketCredentials;
import cs.youtrade.payment.config.PaymentProject;
import cs.youtrade.payment.config.PaymentProjectProperties;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.config.TrybitCredentials;

final class TrybitTestProjects {
    static final String LIS_TM = PaymentProjectProperties.LIS_TM;
    static final String TWISTER_PAY = PaymentProjectProperties.TWISTER_PAY;
    static final TrybitCredentials PRIMARY = new TrybitCredentials("test-shop", "test-api-key", TrybitTestToken.SECRET);
    static final TrybitCredentials OTHER = new TrybitCredentials("second-shop", "second-api-key", "second-secret");
    static final HeleketCredentials PRIMARY_HELEKET = new HeleketCredentials("test-merchant", "test-heleket-key");
    static final HeleketCredentials OTHER_HELEKET = new HeleketCredentials("second-merchant", "second-heleket-key");

    static PaymentProjects create(PaymentProject twisterPay, String sharedHeleketKey) {
        return new PaymentProjects(
                new PaymentProjectProperties(new PaymentProject(PRIMARY_HELEKET, PRIMARY, null), twisterPay), sharedHeleketKey);
    }

    static PaymentProjects single() {
        return create(null, "");
    }

    static PaymentProjects multiple() {
        return create(new PaymentProject(OTHER_HELEKET, OTHER, null), "");
    }
}
