package cs.youtrade.payment.trybit;

import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.api.TopUpType;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static cs.youtrade.payment.config.PaymentProjectProperties.LIS_TM;
import static cs.youtrade.payment.config.PaymentProjectProperties.TWISTER_PAY;
import static org.assertj.core.api.Assertions.assertThat;

class PaymentProjectsTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(PaymentProjects.class)
            .withPropertyValues(
                    "TWISTER_PAY_DMPAY_ENABLED=false",
                    "TWISTER_PAY_DMPAY_API_KEY=local",
                    "TWISTER_PAY_DMPAY_WEBHOOK_SECRET=fixture",
                    "HELEKET_UUID=legacy-merchant",
                    "HELEKET_API=legacy-heleket",
                    "HELEKET_SHARED_API_KEY=shared-heleket",
                    "TRYBIT_SHOP_ID=legacy-shop",
                    "TRYBIT_API_KEY=legacy-trybit",
                    "TRYBIT_SECRET_KEY=legacy-secret",
                    "TWISTER_PAY_HELEKET_UUID=new-merchant",
                    "TWISTER_PAY_HELEKET_API=",
                    "TWISTER_PAY_TRYBIT_SHOP_ID=new-shop",
                    "TWISTER_PAY_TRYBIT_API_KEY=new-trybit",
                    "TWISTER_PAY_TRYBIT_SECRET_KEY=");

    @Test
    void enablesDmpayOnlyForTwisterWithBothSecrets() {
        var enabled = context.withPropertyValues("TWISTER_PAY_DMPAY_ENABLED=true");
        enabled.run(app -> {
            var projects = app.getBean(PaymentProjects.class);
            assertThat(projects.methods(TWISTER_PAY)).contains(TopUpType.DMPAY);
            assertThat(projects.methods(LIS_TM)).doesNotContain(TopUpType.DMPAY);
        });
        enabled.withPropertyValues("TWISTER_PAY_DMPAY_WEBHOOK_SECRET=")
                .run(app -> assertThat(app.getBean(PaymentProjects.class).methods(TWISTER_PAY))
                        .doesNotContain(TopUpType.DMPAY));
    }

    @Test
    void bindsFixedProjectsAndEnablesOnlyProvidersWithCompleteCredentials() {
        context.run(app -> {
            var projects = app.getBean(PaymentProjects.class);
            assertThat(projects.names()).containsExactlyInAnyOrder(LIS_TM, TWISTER_PAY);
            assertThat(projects.heleket(LIS_TM).merchantId()).isEqualTo("legacy-merchant");
            assertThat(projects.heleket(LIS_TM).apiKey()).isEqualTo("legacy-heleket");
            assertThat(projects.trybit(LIS_TM).shopId()).isEqualTo("legacy-shop");
            assertThat(projects.heleket(TWISTER_PAY).merchantId()).isEqualTo("new-merchant");
            assertThat(projects.heleket(TWISTER_PAY).apiKey()).isEqualTo("shared-heleket");
            assertThat(projects.methods(LIS_TM)).containsExactly(TopUpType.HELEKET, TopUpType.TRYBIT);
            assertThat(projects.methods(TWISTER_PAY)).containsExactly(TopUpType.HELEKET);
        });
    }

    @Test
    void rejectsSharedWebhookSecrets() {
        context.withPropertyValues("TWISTER_PAY_TRYBIT_SECRET_KEY=legacy-secret")
                .run(app -> assertThat(app).hasFailed());
    }

    @Test
    void rejectsSharedPlategaSecretsWithDistinctMerchantIds() {
        context.withPropertyValues(
                        "PLATEGA_MERCHANT_ID=42b9bbf8-7fce-42d0-a334-9cdec5e3dda9",
                        "TWISTER_PAY_PLATEGA_MERCHANT_ID=80848137-8df4-498c-9ac9-5092a6121dbd",
                        "PLATEGA_SECRET=shared-fixture-key",
                        "TWISTER_PAY_PLATEGA_SECRET=shared-fixture-key")
                .run(app -> {
                    assertThat(app).hasFailed();
                    assertThat(app.getStartupFailure())
                            .hasRootCauseMessage("Platega API secrets must be distinct for each payment project");
                });
    }
}
