package cs.youtrade.payment.controller;

import cs.youtrade.payment.finance.FinanceAccess;
import cs.youtrade.payment.finance.FinanceHistory;
import cs.youtrade.payment.finance.FinanceWindow;
import cs.youtrade.payment.finance.dto.FinancePage;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class FinanceController {
    private final FinanceAccess access;
    private final FinanceHistory history;

    @GetMapping("/payment/finance/movements")
    public ResponseEntity<FinancePage> movements(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam(name = "project", required = false) String project,
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to,
            @RequestParam(name = "limit", required = false) String limit,
            @RequestParam(name = "cursor", required = false) String cursor
    ) {
        access.authorize(authorization, project);
        var window = FinanceWindow.parse(from, to, limit);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(history.read(project, window, cursor));
    }
}
