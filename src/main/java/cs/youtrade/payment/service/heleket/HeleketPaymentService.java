package cs.youtrade.payment.service.heleket;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import cs.youtrade.payment.api.event.UserPaymentProcedureDto;
import cs.youtrade.payment.api.PaymentStatus;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.controller.heleket.dto.HeleketPaymentDto;
import cs.youtrade.payment.finance.provider.HeleketFinanceMapper;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import cs.youtrade.payment.util.finance.PaymentAmounts;
import cs.youtrade.payment.util.gson.GsonConfig;
import cs.youtrade.payment.util.gson.PaymentEventJson;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

@Service
public class HeleketPaymentService {
    private static final Gson GSON = GsonConfig.createGson();

    private final RedisTemplate<String, String> redisTemplate;
    private final String redisStreamName;
    private final PaymentProjects projects;

    public HeleketPaymentService(
            RedisTemplate<String, String> redisTemplate,
            @Value("${youtrade.payment.redis.stream.name}") String redisStreamName,
            PaymentProjects projects
    ) {
        this.redisTemplate = redisTemplate;
        this.redisStreamName = redisStreamName;
        this.projects = projects;
    }

    public boolean proceed(String project, String jsonBody) {
        var source = JsonParser.parseString(jsonBody).getAsJsonObject();
        var payment = GSON.fromJson(source, HeleketPaymentDto.class);
        PaymentStatus status = decidePaymentStatus(payment);
        String account = FinanceIdentity.account(TopUpType.HELEKET, projects.heleket(project).merchantId());
        if (!HeleketFinanceMapper.supportsEvent(source)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Heleket source precision");
        }
        var finance = HeleketFinanceMapper.map(project, account, source, Instant.now());
        BigDecimal receivedUsd = null;
        if (status == PaymentStatus.COMPLETED) {
            receivedUsd = finance.receivedAmountUsd();
        }
        if (!PaymentAmounts.supported(payment.getAmount(), finance.details())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Heleket financial precision");
        }
        UserPaymentProcedureDto ans = UserPaymentProcedureDto
                .builder()
                .project(project)
                .id(payment.getOrderId())
                .amount(payment.getAmount())
                .type(TopUpType.HELEKET)
                .status(status)
                .receivedAmountUsd(receivedUsd)
                .finance(finance.details())
                .build();

        String json = PaymentEventJson.serialize(ans);
        MapRecord<String, String, String> record = MapRecord
                .create(redisStreamName, Map.of("payload", json));
        redisTemplate.opsForStream().add(record);

        return true;
    }

    private PaymentStatus decidePaymentStatus(HeleketPaymentDto dto) {
        return switch (dto.getStatus()) {
            case "confirm_check" -> PaymentStatus.PENDING;
            case "paid", "paid_over", "wrong_amount" -> PaymentStatus.COMPLETED;
            case "fail", "cancel", "system_fail" -> PaymentStatus.CANCELLED;
            default -> throw new IllegalStateException("Unexpected value: " + dto.getStatus());
        };
    }
}
