package cs.youtrade.payment.controller;

import cs.youtrade.payment.api.finance.FinanceDirection;
import cs.youtrade.payment.api.finance.FinanceKind;
import cs.youtrade.payment.finance.FinanceAccess;
import cs.youtrade.payment.finance.FinanceGateway;
import cs.youtrade.payment.finance.FinanceWindow;
import cs.youtrade.payment.finance.dto.BalanceSnapshot;
import cs.youtrade.payment.finance.dto.Capability;
import cs.youtrade.payment.finance.dto.MovementPage;
import cs.youtrade.payment.util.communication.ReadFailure;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/payment/finance")
@RequiredArgsConstructor
public class FinanceV2Controller {
    private final FinanceAccess access;
    private final FinanceGateway gateway;

    @GetMapping("/capabilities")
    public ResponseEntity<List<Capability>> capabilities(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String token,
            @RequestParam MultiValueMap<String, String> params) {
        var project = authorize(token, params, Set.of("project"));
        return ok(gateway.capabilities(project));
    }

    @GetMapping("/balances")
    public ResponseEntity<List<BalanceSnapshot>> balances(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String token,
            @RequestParam MultiValueMap<String, String> params) {
        var project = authorize(token, params, Set.of("project", "provider"));
        return ok(gateway.balances(project, params.getFirst("provider")));
    }

    @GetMapping("/v2/movements")
    public ResponseEntity<MovementPage> history(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String token,
            @RequestParam MultiValueMap<String, String> params) {
        var project = authorize(token, params, Set.of("project", "provider", "accountId", "from", "to",
                "limit", "direction", "kind", "cursor"));
        var window = FinanceWindow.parse(params.getFirst("from"), params.getFirst("to"), params.getFirst("limit"));
        return ok(gateway.history(project, params.getFirst("provider"), params.getFirst("accountId"), window,
                filter(params.getFirst("direction"), FinanceDirection.class),
                filter(params.getFirst("kind"), FinanceKind.class), params.getFirst("cursor")));
    }

    private String authorize(String token, MultiValueMap<String, String> params, Set<String> allowed) {
        String project = params.getFirst("project");
        access.authorize(token, project);
        if (!allowed.containsAll(params.keySet()) || params.values().stream().anyMatch(v -> v.size() != 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid parameters");
        }
        return project;
    }

    private <T extends Enum<T>> T filter(String value, Class<T> type) {
        try {
            return value == null ? null : Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid filter");
        }
    }

    private <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @ExceptionHandler(ReadFailure.class)
    public ResponseEntity<Map<String, String>> failed(ReadFailure failure) {
        int status = failure.getUpstreamStatus() == 429 ? 429 : 503;
        String reason = failure.getUpstreamStatus() == 401 || failure.getUpstreamStatus() == 403 ? "RESTRICTED" : "TEMPORARILY_UNAVAILABLE";
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.RETRY_AFTER, Long.toString(failure.getDelay())).body(Map.of("status", reason));
    }
}
