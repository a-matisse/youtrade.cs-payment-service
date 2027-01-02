package cs.youtrade.payment.controller.heleket;

import com.google.gson.Gson;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.controller.heleket.dto.HeleketPaymentDto;
import cs.youtrade.payment.service.heleket.HeleketPaymentService;
import cs.youtrade.payment.util.gson.GsonConfig;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static cs.youtrade.payment.util.heleket.HeleketSignatureProcessor.validateSignature;

@Log4j2
@RequiredArgsConstructor
@RestController
@RequestMapping("/webhook/heleket")
public class HeleketController {
    private static final Gson GSON = GsonConfig.createGson();
    private final HeleketPaymentService heleketPaymentService;

    private final PaymentProjects projects;
    private final HeleketCommunicationEndpoint endpoint;

    @PostMapping({"", "/", "/{project}", "/{project}/"})
    public ResponseEntity<?> proceedPayment(
            @PathVariable(value = "project", required = false) String project,
            HttpServletRequest request
    ) throws IOException {
        // 1. Проверяем IP-адрес
        String clientIp = getClientIp(request);
        if (!isTrustedIp(clientIp)) {
            log.warn("Access denied from IP: {}", clientIp);
            return ResponseEntity.badRequest().body("Access denied from IP: " + clientIp);
        }

        String jsonBody = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String name = resolveProject(project, jsonBody);

        return ResponseEntity.ok(heleketPaymentService.proceed(name, jsonBody));
    }

    private String resolveProject(String project, String body) {
        if (project != null) {
            var credentials = projects.heleket(project);
            if (!validateSignature(body, credentials.apiKey())
                    || (projects.sharesHeleketKey(project) && !ownsInvoice(project, GSON.fromJson(body, HeleketPaymentDto.class)))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Heleket signature or invoice");
            }
            return project;
        }

        var matches = projects.names().stream()
                .filter(projects::hasHeleket)
                .filter(name -> validateSignature(body, projects.heleket(name).apiKey()))
                .toList();
        if (matches.size() > 1) {
            var invoice = GSON.fromJson(body, HeleketPaymentDto.class);
            matches = matches.stream().filter(name -> ownsInvoice(name, invoice)).toList();
        }
        if (matches.size() != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot identify Heleket project");
        }
        return matches.getFirst();
    }

    private boolean ownsInvoice(String project, HeleketPaymentDto invoice) {
        return invoice.getUuid() != null && !invoice.getUuid().isBlank()
                && invoice.getOrderId() != null && !invoice.getOrderId().isBlank()
                && endpoint.ownsInvoice(projects.heleket(project), invoice.getUuid(), invoice.getOrderId());
    }

    private String getClientIp(HttpServletRequest request) {
        String[] headers = {
                "X-Forwarded-For",
                "X-Real-IP",
                "Proxy-Client-IP",
                "WL-Proxy-Client-IP",
                "HTTP_X_FORWARDED_FOR",
                "HTTP_X_FORWARDED",
                "HTTP_X_CLUSTER_CLIENT_IP",
                "HTTP_CLIENT_IP",
                "HTTP_FORWARDED_FOR",
                "HTTP_FORWARDED",
                "HTTP_VIA",
                "REMOTE_ADDR"
        };

        for (String header : headers) {
            String ip = request.getHeader(header);
            if (ip != null && !ip.isEmpty() && !"unknown".equalsIgnoreCase(ip)) {
                // X-Forwarded-For может содержать несколько IP
                return ip.split(",")[0].trim();
            }
        }

        return request.getRemoteAddr();
    }

    private boolean isTrustedIp(String ip) {
        // Доверенные IP адреса
        Set<String> trustedIps = Set.of(
                "91.227.144.71",
                "31.58.216.51",
                "104.64.8.57",
                "136.0.39.183"
        );

        return trustedIps.contains(ip);
    }
}
