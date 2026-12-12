package cs.youtrade.payment.controller.platega;

import cs.youtrade.payment.api.PaymentMethod;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.controller.PaymentMethodParameter;
import cs.youtrade.payment.controller.dto.UserPaymentCreateDto;
import cs.youtrade.payment.controller.platega.dto.PlategaBuyer;
import cs.youtrade.payment.controller.platega.dto.PlategaNotification;
import cs.youtrade.payment.service.platega.PlategaCallback;
import cs.youtrade.payment.service.platega.PlategaPaymentService;
import cs.youtrade.payment.util.platega.PlategaWebhookAuthenticator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;

@RequiredArgsConstructor
@RestController
public class PlategaController {
    private final PlategaPaymentService payments;
    private final PlategaWebhookAuthenticator authenticator;

    @PostMapping("/payment/create/platega")
    public UserPaymentCreateDto create(@RequestParam("project") String project, @RequestParam("id") String id,
                                       @RequestParam("amountRub") BigDecimal amountRub,
                                       @RequestParam(name = "method", required = false) String method,
                                       @RequestBody PlategaBuyer buyer) {
        var selectedMethod = PaymentMethodParameter.resolve(method, PaymentMethod.SBP);
        var payment = payments.create(project, id, amountRub, selectedMethod, buyer.buyerEmail(), buyer.buyerId());
        return UserPaymentCreateDto.builder().id(id).type(TopUpType.PLATEGA).amount(payment.amountUsd())
                .amountRub(payment.amountRub()).quote(payment.quote()).url(payment.url()).build();
    }

    @PostMapping("/webhook/platega/{project}")
    public ResponseEntity<Void> callback(@PathVariable("project") String project,
                                         @RequestHeader(name = "X-MerchantId", required = false) String merchantId,
                                         @RequestHeader(name = "X-Secret", required = false) String secret,
                                         @RequestBody PlategaNotification notification) {
        var receivedAt = Instant.now();
        var verifiedMerchantId = authenticator.authenticate(project, merchantId, secret);
        boolean directInvoice = notification.paymentLinkId() == null && notification.subscriptionId() == null
                && notification.refundId() == null;
        var callback = new PlategaCallback(notification.id(), notification.amount(), notification.currency(),
                notification.status(), notification.paymentMethod(), notification.payload(), directInvoice);
        payments.processNotification(project, verifiedMerchantId, callback, receivedAt);
        return ResponseEntity.ok().build();
    }
}
