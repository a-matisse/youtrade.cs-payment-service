package cs.youtrade.payment.controller.dmpay;

import cs.youtrade.payment.api.PaymentMethod;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.service.dmpay.DmpayRates;
import cs.youtrade.payment.controller.PaymentMethodParameter;
import cs.youtrade.payment.controller.dmpay.dto.DmpayStatus;
import cs.youtrade.payment.controller.dto.UserPaymentCreateDto;
import cs.youtrade.payment.finance.FinanceAccess;
import cs.youtrade.payment.service.dmpay.DmpayPaymentService;
import cs.youtrade.payment.util.dmpay.DmpayWebhookAuthenticator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import static cs.youtrade.payment.config.PaymentProjectProperties.TWISTER_PAY;

@RestController
@RequiredArgsConstructor
public class DmpayController {
    private final DmpayPaymentService payments;
    private final DmpayWebhookAuthenticator authenticator;
    private final FinanceAccess access;

    @PostMapping("/payment/create/dmpay")
    public UserPaymentCreateDto create(@RequestParam("project") String project, @RequestParam("id") String id,
                                       @RequestParam("amountRub") BigDecimal amount,
                                       @RequestParam(value = "method", required = false) String method) {
        if (PaymentMethodParameter.resolve(method, PaymentMethod.SBP) != PaymentMethod.SBP) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "DMpay supports SBP only");
        }
        var checkout = payments.create(project, id, amount);
        var binding = checkout.binding();
        return UserPaymentCreateDto.builder().id(id).type(TopUpType.DMPAY).amount(binding.usd())
                .amountRub(binding.amount()).quote(DmpayRates.quote(binding.rate(), binding.created()))
                .url(checkout.url()).build();
    }

    @PostMapping("/webhook/dmpay/" + TWISTER_PAY)
    public void webhook(@RequestBody byte[] body,
                        @RequestHeader(value = "X-DMpay-Signature", required = false) String signature,
                        @RequestHeader(value = "X-DMpay-Delivery", required = false) String delivery) {
        var notice = authenticator.verify(TWISTER_PAY, body, signature, delivery);
        payments.notifyPayment(TWISTER_PAY, notice.payment());
    }

    @PostMapping("/payment/refresh/dmpay")
    public DmpayStatus refresh(@RequestParam("project") String project, @RequestParam("id") String id,
                                @RequestHeader(value = "Authorization", required = false) String authorization) {
        access.authorize(authorization, project);
        var result = payments.refresh(project, id);
        return new DmpayStatus(id, TopUpType.DMPAY, result.status(), result.providerStatus());
    }
}
