package cs.youtrade.payment.controller;

import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.controller.dto.UserPaymentCreateDto;
import cs.youtrade.payment.service.trybit.TrybitPaymentService;
import cs.youtrade.payment.util.finance.MoneyMath;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@RequiredArgsConstructor
@RestController
@RequestMapping("/payment")
public class InnerPaymentController {
    private final HeleketCommunicationEndpoint endpoint;
    private final TrybitPaymentService trybitPaymentService;
    private final PaymentProjects projects;

    private static void validateAmount(BigDecimal amount) {
        if (!MoneyMath.fits(amount) || amount.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment amount");
        }
    }

    @GetMapping("/methods")
    public List<TopUpType> methods(@RequestParam("project") String project) {
        return projects.methods(project);
    }

    @PostMapping("/create/trybit")
    public ResponseEntity<UserPaymentCreateDto> createTrybitPayment(
            @RequestParam String id,
            @RequestParam BigDecimal amount,
            @RequestParam("project") String project,
            @RequestParam(name = "method", required = false) String method
    ) {
        PaymentMethodParameter.requireCrypto(method);
        return ResponseEntity.ok(trybitPaymentService.createPayment(project, id, amount));
    }

    @PostMapping("/create/heleket")
    public ResponseEntity<?> createHeleketPayment(
            @RequestParam String id,
            @RequestParam BigDecimal amount,
            @RequestParam("project") String project,
            @RequestParam(name = "method", required = false) String method
    ) {
        PaymentMethodParameter.requireCrypto(method);
        validateAmount(amount);
        var ans = endpoint.createPayment(project, id, amount);
        if (ans.getStatus() >= 300)
            return ResponseEntity
                    .badRequest()
                    .body("Error occured on payment creation");

        var result = ans.getResponse().getResult();
        if (!MoneyMath.fits(result.getAmount()) || amount.compareTo(result.getAmount()) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid Heleket invoice amount");
        }
        UserPaymentCreateDto dto = UserPaymentCreateDto
                .builder()
                .id(result.getOrderId())
                .amount(result.getAmount())
                .type(TopUpType.HELEKET)
                .url(result.getUrl())
                .build();
        return ResponseEntity.ok(dto);
    }
}
