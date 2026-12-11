package cs.youtrade.payment.finance;

import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;

@Component
@EnableConfigurationProperties(FinanceProperties.class)
public class FinanceAccess {
    private static final String BEARER_PREFIX = "Bearer ";
    private static final int MAX_TOKEN_LENGTH = 4096;
    private final PaymentProjects projects;
    private final Map<String, byte[]> configuredTokens;

    public FinanceAccess(PaymentProjects projects, FinanceProperties properties) {
        this.projects = projects;
        var tokens = new HashMap<String, byte[]>();
        properties.tokens().forEach((project, token) -> {
            if (projects.names().contains(project) && validToken(token)) {
                tokens.put(project, FinanceIdentity.sha256(token));
            }
        });
        configuredTokens = Map.copyOf(tokens);
    }

    public void authorize(String authorization, String project) {
        if (authorization == null || authorization.length() <= BEARER_PREFIX.length()
                || authorization.length() > BEARER_PREFIX.length() + MAX_TOKEN_LENGTH
                || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            throw unauthorized();
        }
        String token = authorization.substring(BEARER_PREFIX.length());
        if (!validToken(token)) {
            throw unauthorized();
        }
        byte[] digest = FinanceIdentity.sha256(token);
        String owner = null;
        int matches = 0;
        for (var entry : configuredTokens.entrySet()) {
            if (MessageDigest.isEqual(digest, entry.getValue())) {
                owner = entry.getKey();
                matches++;
            }
        }
        if (matches != 1) {
            throw unauthorized();
        }
        if (project == null || !projects.names().contains(project)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown or missing payment project");
        }
        if (!project.equals(owner)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Finance access denied for payment project");
        }
    }

    private static boolean validToken(String token) {
        return token != null && !token.isBlank() && token.length() <= MAX_TOKEN_LENGTH
                && token.chars().noneMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c) || c == ',');
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid finance service token");
    }
}
