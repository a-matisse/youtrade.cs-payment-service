package cs.youtrade.payment.finance;

import com.google.gson.JsonParser;
import cs.youtrade.payment.api.PaymentStatus;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.api.event.UserPaymentProcedureDto;
import cs.youtrade.payment.finance.provider.HeleketFinanceMapper;
import cs.youtrade.payment.finance.provider.TrybitFinanceMapper;
import cs.youtrade.payment.util.gson.GsonConfig;
import cs.youtrade.payment.util.finance.PaymentAmounts;
import cs.youtrade.payment.util.gson.PaymentEventJson;
import cs.youtrade.payment.util.trybit.dto.TrybitInvoice;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

public class PaymentFinanceEventTest {
    private static final Instant OBSERVED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    void malformedOptionalHeleketValuesPreserveTheLegacyPaymentAndDoNotGuessAConversion() {
        var payload = JsonParser.parseString("""
                {"uuid":"payment-id","order_id":"order","status":"paid","payment_amount_usd":{},
                 "merchant_amount":"9.7","payer_currency":"USDT","convert":{"amount":"broken","to_currency":"USDC"},
                 "from":"private address","email":"customer@example.test"}
                """).getAsJsonObject();
        var snapshot = HeleketFinanceMapper.map("lis-tm", "merchant-reference", payload, OBSERVED_AT);
        var event = UserPaymentProcedureDto.builder().project("lis-tm").id("order").type(TopUpType.HELEKET)
                .amount(BigDecimal.TEN).status(PaymentStatus.COMPLETED)
                .receivedAmountUsd(snapshot.receivedAmountUsd()).finance(snapshot.details()).build();
        var json = JsonParser.parseString(PaymentEventJson.serialize(event)).getAsJsonObject();
        assertEquals("COMPLETED", json.get("status").getAsString());
        assertEquals(BigDecimal.TEN, json.get("amount").getAsBigDecimal());
        assertFalse(json.has("receivedAmountUsd"));
        assertFalse(json.has("paidAt"));
        var finance = json.getAsJsonObject("finance");
        assertTrue(finance.get("fees").isJsonNull());
        assertFalse(finance.has("merchantAmount"));
        assertFalse(finance.has("movementId"));
        assertFalse(finance.has("from"));
        assertFalse(finance.has("email"));
    }

    @Test
    void optionalCreditCanBeNullButCannotContainAnUnparseableNumber() {
        var payment = JsonParser.parseString("""
                {"status":"paid","merchant_amount":null,"payer_currency":"USDT"}
                """).getAsJsonObject();
        assertTrue(HeleketFinanceMapper.supportsEvent(payment));
        payment.addProperty("merchant_amount", "1E-2147483648");
        assertFalse(HeleketFinanceMapper.supportsEvent(payment));
        assertNull(HeleketFinanceMapper.map("lis-tm", "account", payment, OBSERVED_AT).details().merchantAmount());
    }

    @Test
    void keepsHeleketHistoryExactButRejectsUnrepresentableCreditForPayment() {
        var payload = JsonParser.parseString("""
                {"uuid":"payment-id","order_id":"order","status":"paid",
                 "merchant_amount":"9.700000000000000000001","payer_currency":"USDT"}
                """).getAsJsonObject();
        var snapshot = HeleketFinanceMapper.map("lis-tm", "account", payload, OBSERVED_AT);
        assertEquals("9.700000000000000000001", snapshot.details().merchantAmount().amount());
        assertFalse(PaymentAmounts.supported(BigDecimal.TEN, snapshot.details()));
    }

    @Test
    void preservesTrybitCreditAtTheSmallestAccountingUnit() {
        var invoice = GsonConfig.createGson().fromJson("""
                {"uuid":"invoice","order_id":"order","status":"paid","amount_usd":10,
                 "received":"0.00000000000000000001","currency":{"code":"USDT"}}
                """, TrybitInvoice.class);
        var snapshot = TrybitFinanceMapper.map("lis-tm", "account", invoice, OBSERVED_AT);
        assertTrue(PaymentAmounts.supported(invoice.amountUsd(), snapshot.details()));
        assertEquals("0.00000000000000000001", snapshot.details().merchantAmount().amount());
    }

    @Test
    void trybitTestInvoiceDoesNotExposeASimulatedAmountAsConfirmedMoney() {
        var invoice = GsonConfig.createGson().fromJson("""
                {"uuid":"INV-EXAMPLE","order_id":"order","status":"paid","amount_usd":10,"test_mode":true,
                 "amount_paid_usd":10,"amount_paid":10,"received":9.7,"currency":{"code":"USDT"}}
                """, TrybitInvoice.class);
        var snapshot = TrybitFinanceMapper.map("lis-tm", "shop-reference", invoice, OBSERVED_AT);
        assertNull(snapshot.receivedAmountUsd());
        assertNull(snapshot.details().customerAmount());
        assertNull(snapshot.details().merchantAmount());
        assertNull(snapshot.details().movementId());
    }
}
