package cs.youtrade.payment.config;

import cs.youtrade.payment.controller.TopUpType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static cs.youtrade.payment.config.PaymentProjectProperties.LIS_TM;
import static cs.youtrade.payment.config.PaymentProjectProperties.TWISTER_PAY;

@Component
@EnableConfigurationProperties(PaymentProjectProperties.class)
public class PaymentProjects {
    private final Map<String, PaymentProject> projects;

    public PaymentProjects(PaymentProjectProperties properties,
                           @Value("${youtrade.payment.heleket.api-key:}") String sharedHeleketKey) {
        projects = Map.of(
                LIS_TM, enabledProviders(properties.lisTm(), sharedHeleketKey),
                TWISTER_PAY, enabledProviders(properties.twisterPay(), sharedHeleketKey)
        );
        validateAccounts();
    }

    private static PaymentProject enabledProviders(PaymentProject project, String sharedHeleketKey) {
        if (project == null) {
            return new PaymentProject(null, null);
        }
        var heleket = project.heleket();
        if (heleket != null && (heleket.apiKey() == null || heleket.apiKey().isBlank())) {
            heleket = new HeleketCredentials(heleket.merchantId(), sharedHeleketKey);
        }
        return new PaymentProject(
                heleket != null && heleket.configured() ? heleket : null,
                project.trybit() != null && project.trybit().configured() ? project.trybit() : null);
    }

    public HeleketCredentials heleket(String project) {
        var credentials = requireProject(project).heleket();
        if (credentials == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Heleket is not configured for this project");
        }
        return credentials;
    }

    public TrybitCredentials trybit(String project) {
        var credentials = requireProject(project).trybit();
        if (credentials == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "TryBit is not configured for this project");
        }
        return credentials;
    }

    public List<TopUpType> methods(String project) {
        var configured = requireProject(project);
        List<TopUpType> methods = new ArrayList<>();
        if (configured.heleket() != null) {
            methods.add(TopUpType.HELEKET);
        }
        if (configured.trybit() != null) {
            methods.add(TopUpType.TRYBIT);
        }
        return List.copyOf(methods);
    }

    public Set<String> names() {
        return projects.keySet();
    }

    public boolean hasHeleket(String project) {
        return requireProject(project).heleket() != null;
    }

    public boolean hasTrybit(String project) {
        return requireProject(project).trybit() != null;
    }

    public boolean sharesHeleketKey(String name) {
        var key = heleket(name).apiKey();
        return projects.entrySet().stream().anyMatch(entry ->
                !entry.getKey().equals(name) && entry.getValue().heleket() != null
                        && key.equals(entry.getValue().heleket().apiKey()));
    }

    private PaymentProject requireProject(String name) {
        var project = name == null ? null : projects.get(name);
        if (project == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown or missing payment project");
        }
        return project;
    }

    private void validateAccounts() {
        Set<String> merchantIds = new HashSet<>();
        Set<String> shopIds = new HashSet<>();
        Set<String> trybitKeys = new HashSet<>();
        Set<String> trybitSecrets = new HashSet<>();
        for (var project : projects.values()) {
            var heleket = project.heleket();
            if (heleket != null && !merchantIds.add(heleket.merchantId().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Heleket merchant UUIDs must be distinct for each payment project");
            }
            var trybit = project.trybit();
            if (trybit != null && (!shopIds.add(trybit.shopId()) || !trybitKeys.add(trybit.apiKey())
                    || !trybitSecrets.add(trybit.secretKey()))) {
                throw new IllegalArgumentException("TryBit credentials must be distinct for each payment project");
            }
        }
    }
}
