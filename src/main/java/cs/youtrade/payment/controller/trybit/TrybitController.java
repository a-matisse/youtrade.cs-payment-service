package cs.youtrade.payment.controller.trybit;

import cs.youtrade.payment.controller.trybit.dto.TrybitNotificationDto;
import cs.youtrade.payment.service.trybit.TrybitPaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RestController
@RequestMapping("/webhook/trybit")
public class TrybitController {
    private final TrybitPaymentService paymentService;

    @PostMapping(value = {"/notification", "/notification/", "/{project}/notification", "/{project}/notification/"},
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> notification(
            @PathVariable(value = "project", required = false) String project,
            @RequestBody TrybitNotificationDto notification
    ) {
        return switch (paymentService.proceed(project, notification)) {
            case PROCESSED -> ResponseEntity.ok(true);
            case EMPTY_ORDER_ID -> ResponseEntity.ok().build();
        };
    }

    @PostMapping(value = {"/notification", "/notification/", "/{project}/notification", "/{project}/notification/"},
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<?> formNotification(
            @PathVariable(value = "project", required = false) String project,
            @RequestParam String status,
            @RequestParam("invoice_id") String invoiceId,
            @RequestParam(value = "order_id", required = false) String orderId,
            @RequestParam String token
    ) {
        return notification(project, new TrybitNotificationDto(status, invoiceId, orderId, token));
    }
}
