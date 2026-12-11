package cs.youtrade.payment.finance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FinanceSchemaContractTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path CONTRACTS = Path.of("docs", "PS-001", "api");
    private static final Map<String, String> SHARED_SCHEMAS = Map.of(
            "PositiveDecimal", "positiveDecimal", "FinanceMoney", "money", "PaymentFinance", "finance"
    );

    @Test
    void standaloneHttpAndRedisContractsHaveIdenticalFinancialFields() throws Exception {
        JsonNode http = JSON.readTree(CONTRACTS.resolve("finance.openapi.json").toFile()).at("/components/schemas");
        JsonNode redis = JSON.readTree(CONTRACTS.resolve("payment-event.schema.json").toFile()).path("$defs");
        for (var schema : SHARED_SCHEMAS.entrySet()) {
            var httpDefinition = http.path(schema.getKey());
            var redisDefinition = redis.path(schema.getValue());
            assertFalse(httpDefinition.isMissingNode(), schema.getKey());
            assertFalse(redisDefinition.isMissingNode(), schema.getValue());
            String normalized = httpDefinition.toString();
            for (var reference : SHARED_SCHEMAS.entrySet()) {
                normalized = normalized.replace("#/components/schemas/" + reference.getKey(),
                        "#/$defs/" + reference.getValue());
            }
            assertEquals(redisDefinition, JSON.readTree(normalized), schema.getKey());
        }
    }

    @Test
    void streamSchemaAcceptsExistingTelegramStarsAndRejectsUsdOrFinanceInThatVariant() throws Exception {
        var schema = redisSchema();
        assertValid(schema, """
                {"id":"qa-order","amount":37,"type":"TELEGRAM","status":"COMPLETED"}
                """);
        assertInvalid(schema, """
                {"id":"qa-order","amount":37.25,"type":"TELEGRAM","status":"COMPLETED"}
                """);
        assertInvalid(schema, """
                {"id":"qa-order","amount":37,"type":"TELEGRAM","status":"COMPLETED","receivedAmountUsd":37}
                """);
    }

    @Test
    void streamSchemaAcceptsLegacyAndEnrichedProviderPaymentsWithTheirOwnConstraints() throws Exception {
        var schema = redisSchema();
        assertValid(schema, """
                {"id":"legacy-order","amount":10.01,"type":"HELEKET","status":"COMPLETED"}
                """);
        assertValid(schema, """
                {"project":"lis-tm","id":"order","amount":10,"type":"TRYBIT","status":"COMPLETED",
                 "receivedAmountUsd":12,"paidAt":"2026-12-01T10:10:00Z",
                 "finance":{"schemaVersion":1,"observedAt":"2026-12-01T10:11:00Z","fees":null,
                            "merchantAmount":{"amount":"0.11","currency":"LTC","amountUsd":"11","valuationSource":"TRYBIT.received_usd"}}}
                """);
        assertInvalid(schema, """
                {"id":"order","amount":10,"type":"TRYBIT","status":"COMPLETED","receivedAmountUsd":12}
                """);
        assertInvalid(schema, """
                {"project":"lis-tm","id":"order","amount":10,"type":"TRYBIT","status":"PENDING","receivedAmountUsd":12}
                """);
    }

    private static JsonSchema redisSchema() throws Exception {
        var schema = JSON.readTree(CONTRACTS.resolve("payment-event.schema.json").toFile());
        return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(schema);
    }

    private static void assertValid(JsonSchema schema, String example) throws Exception {
        var issues = schema.validate(JSON.readTree(example));
        assertTrue(issues.isEmpty(), issues::toString);
    }

    private static void assertInvalid(JsonSchema schema, String example) throws Exception {
        assertFalse(schema.validate(JSON.readTree(example)).isEmpty(), example);
    }
}
