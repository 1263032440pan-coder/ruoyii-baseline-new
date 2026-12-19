package com.xzmobile.platform.multiauth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import com.xzmobile.platform.multiauth.http.MultiAuthOutboundHttpEvent;
import com.xzmobile.platform.multiauth.http.OutboundAuditClientInterceptor;
import com.xzmobile.platform.multiauth.http.SensitiveDataMasker;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Tests for Aspect 4 ({@link MultiAuthHttpExecutor} + {@link OutboundAuditClientInterceptor}):
 * credential masking, event publication, listener fault isolation, and non-destructive response buffering.
 */
class MultiAuthHttpExecutorTest {

    @Test
    void shouldMaskSecretsInOutboundEventWhilePreservingReadableResponseForCaller() throws Exception {
        List<MultiAuthOutboundHttpEvent> capturedEvents = new ArrayList<>();
        ApplicationEventPublisher publisher = event -> {
            if (event instanceof MultiAuthOutboundHttpEvent outboundEvent) {
                capturedEvents.add(outboundEvent);
            }
        };

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();

        OutboundAuditClientInterceptor interceptor = new OutboundAuditClientInterceptor(publisher);
        MultiAuthHttpExecutor executor = new MultiAuthHttpExecutor(builder, interceptor);

        String targetUrl = "https://api.weixin.qq.com/sns/oauth2/access_token?appid=wx123&secret=REAL_SECRET_999&code=CODE_888";
        String rawResponseJson = "{\"access_token\":\"REAL_AT_777\",\"expires_in\":7200,\"refresh_token\":\"REAL_RT_666\",\"openid\":\"oid_001\"}";

        mockServer.expect(requestTo(targetUrl))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(rawResponseJson, MediaType.TEXT_PLAIN));

        String responseBody = executor.getForString("wechat-mp", targetUrl);
        mockServer.verify();

        // Downstream caller receives intact JSON even after interceptor inspected the body
        JsonNode json = new ObjectMapper().readTree(responseBody);
        assertThat(json.get("access_token").asText()).isEqualTo("REAL_AT_777");
        assertThat(json.get("refresh_token").asText()).isEqualTo("REAL_RT_666");
        assertThat(json.get("openid").asText()).isEqualTo("oid_001");

        // Audit event masks all secrets and tokens
        assertThat(capturedEvents).hasSize(1);
        MultiAuthOutboundHttpEvent event = capturedEvents.get(0);
        assertThat(event.getChannel()).isEqualTo("wechat-mp");
        assertThat(event.getMethod()).isEqualTo("GET");
        assertThat(event.getStatusCode()).isEqualTo(200);
        assertThat(event.getMaskedUrl())
                .contains("appid=wx123")
                .contains("secret=***")
                .contains("code=***")
                .doesNotContain("REAL_SECRET_999")
                .doesNotContain("CODE_888");
        assertThat(event.getMaskedResponseBody())
                .contains("\"access_token\":\"***\"")
                .contains("\"refresh_token\":\"***\"")
                .contains("\"openid\":\"oid_001\"")
                .doesNotContain("REAL_AT_777")
                .doesNotContain("REAL_RT_666");
    }

    @Test
    void shouldIsolateThrowingEventListenerWithoutBreakingOutboundHttpResponse() {
        ApplicationEventPublisher throwingPublisher = event -> {
            throw new IllegalStateException("Simulated downstream listener failure");
        };

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();

        OutboundAuditClientInterceptor interceptor = new OutboundAuditClientInterceptor(throwingPublisher);
        MultiAuthHttpExecutor executor = new MultiAuthHttpExecutor(builder, interceptor);

        String targetUrl = "https://push.spug.cc/send/tpl_1";
        mockServer.expect(requestTo(targetUrl))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"code\":200,\"msg\":\"ok\"}", MediaType.APPLICATION_JSON));

        String responseBody = executor.getForString("sms", targetUrl);
        mockServer.verify();

        assertThat(responseBody).isEqualTo("{\"code\":200,\"msg\":\"ok\"}");
    }

    @Test
    void shouldMaskSmsGatewaySensitiveParametersWhilePreservingNonSecretFields() {
        String url = "https://v.juhe.cn/sms/send?mobile=13800138000&tpl_id=1001&appKey=default&key=JUHE_KEY_999&apikey=AK_123&api_key=AK_456&mac=MAC_789&secretKey=SK_000";
        String maskedUrl = SensitiveDataMasker.maskUrl(url);
        assertThat(maskedUrl)
                .contains("mobile=13800138000")
                .contains("appKey=default")
                .contains("key=***")
                .contains("apikey=***")
                .contains("api_key=***")
                .contains("mac=***")
                .contains("secretKey=***")
                .doesNotContain("JUHE_KEY_999")
                .doesNotContain("AK_123")
                .doesNotContain("AK_456")
                .doesNotContain("MAC_789")
                .doesNotContain("SK_000");

        String formBody = "mobile=13800138000&appKey=default&key=FORM_KEY_1&api_key=FORM_API_2&mac=FORM_MAC_3&secret_key=FORM_SK_4";
        String maskedForm = SensitiveDataMasker.maskBody(formBody);
        assertThat(maskedForm)
                .contains("appKey=default")
                .contains("key=***")
                .contains("api_key=***")
                .contains("mac=***")
                .contains("secret_key=***")
                .doesNotContain("FORM_KEY_1")
                .doesNotContain("FORM_API_2")
                .doesNotContain("FORM_MAC_3")
                .doesNotContain("FORM_SK_4");

        String jsonBody = "{\"appKey\":\"default\",\"mac\":\"JSON_MAC\",\"secretKey\":\"JSON_SK\",\"apikey\":\"JSON_AK\",\"errorUrl\":\"https://v.juhe.cn/sms/send?key=EMBEDDED_KEY&mobile=138\"}";
        String maskedJson = SensitiveDataMasker.maskBody(jsonBody);
        assertThat(maskedJson)
                .contains("\"appKey\":\"default\"")
                .contains("\"mac\":\"***\"")
                .contains("\"secretKey\":\"***\"")
                .contains("\"apikey\":\"***\"")
                .contains("?key=***&mobile=138")
                .doesNotContain("JSON_MAC")
                .doesNotContain("JSON_SK")
                .doesNotContain("JSON_AK")
                .doesNotContain("EMBEDDED_KEY");

        String aliyunUrl = "https://dysmsapi.aliyuncs.com/?PhoneNumbers=13800138000&SignName=TestSign&TemplateCode=SMS_1&TemplateParam=%7B%22code%22%3A%22654321%22%7D";
        assertThat(SensitiveDataMasker.maskUrl(aliyunUrl))
                .contains("PhoneNumbers=13800138000")
                .contains("TemplateCode=SMS_1")
                .contains("TemplateParam=***")
                .doesNotContain("654321");
    }
}
