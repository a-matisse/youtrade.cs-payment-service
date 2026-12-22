package cs.youtrade.payment.controller;

import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.service.platega.PlategaRates;
import cs.youtrade.payment.service.dmpay.DmpayRates;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RequiredArgsConstructor
@RestController
public class PaymentRatesController {
    private final PaymentProjects projects;
    private final PlategaRates rates;
    private final DmpayRates dmpay;

    @GetMapping("/payment/rates")
    public ResponseEntity<?> rates(@RequestParam("project") String project,
                                   @RequestParam("provider") TopUpType provider,
                                   @RequestParam("method") String method) {
        var selectedMethod = PaymentMethodParameter.resolve(method, null);
        if (provider == TopUpType.DMPAY) {
            return ResponseEntity.ok(dmpay.list(project, selectedMethod));
        }
        if (provider != TopUpType.PLATEGA) {
            projects.validateProject(project);
            return ResponseEntity.badRequest().body(Map.of("message", "Получение курсов для этого провайдера не поддерживается"));
        }
        return ResponseEntity.ok(rates.list(project, selectedMethod));
    }
}
