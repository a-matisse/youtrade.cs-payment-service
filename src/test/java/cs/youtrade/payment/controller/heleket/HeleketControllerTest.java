package cs.youtrade.payment.controller.heleket;

import cs.youtrade.payment.config.HeleketCredentials;
import cs.youtrade.payment.config.PaymentProject;
import cs.youtrade.payment.config.PaymentProjectProperties;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.service.heleket.HeleketPaymentService;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import cs.youtrade.payment.util.heleket.HeleketSignatureProcessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class HeleketControllerTest {
    private static final String KEY = "test-key";
    private final HeleketPaymentService payments = mock(HeleketPaymentService.class);
    private final PaymentProject project = new PaymentProject(new HeleketCredentials("test-merchant", KEY), null, null);
    private final PaymentProjects projects = new PaymentProjects(new PaymentProjectProperties(project, null), "");
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new HeleketController(payments, projects, mock(HeleketCommunicationEndpoint.class))).build();

    @ParameterizedTest
    @ValueSource(strings = {"91.227.144.71", "31.58.216.51", "104.64.8.57", "136.0.39.183"})
    void acceptsSignedWebhooksOnBothRoutes(String ip) throws Exception {
        String body = signedBody(KEY);
        for (String path : new String[]{"/webhook/heleket", "/webhook/heleket/lis-tm"}) {
            mvc.perform(post(path).header("X-Real-IP", ip).content(body)).andExpect(status().isOk());
        }
        verify(payments, times(2)).proceed("lis-tm", body);
    }

    @Test
    void rejectsUnlistedIpEvenWithValidSignature() throws Exception {
        mvc.perform(post("/webhook/heleket").header("X-Real-IP", "31.58.216.52").content(signedBody(KEY)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(payments);
    }

    @Test
    void rejectsInvalidSignatureFromNewIp() throws Exception {
        mvc.perform(post("/webhook/heleket/lis-tm").header("X-Real-IP", "104.64.8.57").content(signedBody("wrong")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(payments);
    }

    private static String signedBody(String key) {
        String body = "{\"order_id\":\"test-order\",\"status\":\"paid\"}";
        return body.substring(0, body.length() - 1) + ",\"sign\":\""
                + HeleketSignatureProcessor.generateSignature(body, key) + "\"}";
    }
}
