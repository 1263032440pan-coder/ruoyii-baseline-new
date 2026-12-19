package com.xzmobile.platform.multiauth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.channel.sms.AliyunSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.CmccMasSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.HttpTemplateSmsSender;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import com.xzmobile.platform.multiauth.http.OutboundAuditClientInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Deterministic Golden Signature & protocol tests for Phase 7 native pure-JDK SMS senders:
 * {@link CmccMasSmsSender}, {@link AliyunSmsSender}, and {@link HttpTemplateSmsSender}.
 */
class Phase7NativeSmsGoldenSignatureTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void cmccMasTemplateModeMatchesGoldenMd5AndBase64() throws Exception {
        MultiAuthProperties props = new MultiAuthProperties();
        MultiAuthProperties.CmccMasSmsProperties mas = props.getChannels().getSms().getCmccMas();
        mas.setEndpoint("https://112.35.1.155:1992/sms/tmpsubmit");
        mas.setEcName("MyCorp");
        mas.setApId("ap1001");
        mas.setSecretKey("mas_secret_xyz");
        mas.setSign("SIGN01");
        mas.setTemplateId("tpl_9988");
        mas.setAddSerial("");
        mas.setMode(MultiAuthProperties.CmccMasMode.TEMPLATE);

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        MultiAuthHttpExecutor executor = new MultiAuthHttpExecutor(builder, new OutboundAuditClientInterceptor(e -> {}));
        CmccMasSmsSender sender = new CmccMasSmsSender(executor, props);

        AtomicReference<String> capturedBody = new AtomicReference<>();
        mockServer.expect(requestTo("https://112.35.1.155:1992/sms/tmpsubmit"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> capturedBody.set(((MockClientHttpRequest) request).getBodyAsString()))
                .andRespond(withSuccess("{\"rspcod\":\"success\",\"mgsGroup\":\"mg1\",\"success\":true}", MediaType.APPLICATION_JSON));

        sender.send("default", "13800138000", "654321", "login");
        mockServer.verify();

        String decodedJson = new String(Base64.getDecoder().decode(capturedBody.get()), StandardCharsets.UTF_8);
        JsonNode node = JSON.readTree(decodedJson);
        assertThat(node.has("secretKey")).isFalse();
        assertThat(node.get("ecName").asText()).isEqualTo("MyCorp");
        assertThat(node.get("apId").asText()).isEqualTo("ap1001");
        assertThat(node.get("templateId").asText()).isEqualTo("tpl_9988");
        assertThat(node.get("mobiles").asText()).isEqualTo("13800138000");
        assertThat(node.get("params").asText()).isEqualTo("[\"654321\"]");
        assertThat(node.get("sign").asText()).isEqualTo("SIGN01");
        assertThat(node.get("addSerial").asText()).isEqualTo("");
        assertThat(node.get("mac").asText()).isEqualTo("39fe9cc8fb5a6bc0211e988d55c4e52b");
    }

    @Test
    void cmccMasNormalModeMatchesGoldenMd5AndBase64() throws Exception {
        MultiAuthProperties props = new MultiAuthProperties();
        props.getSecurity().setCodeTtlSeconds(300);
        MultiAuthProperties.CmccMasSmsProperties mas = props.getChannels().getSms().getCmccMas();
        mas.setEndpoint("https://112.35.1.155:1992/sms/norsubmit");
        mas.setEcName("MyCorp");
        mas.setApId("ap1001");
        mas.setSecretKey("mas_secret_xyz");
        mas.setSign("SIGN01");
        mas.setAddSerial("01");
        mas.setContentTemplate("Code: {code}, valid {ttlMinutes}m");
        mas.setMode(MultiAuthProperties.CmccMasMode.NORMAL);

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        MultiAuthHttpExecutor executor = new MultiAuthHttpExecutor(builder, new OutboundAuditClientInterceptor(e -> {}));
        CmccMasSmsSender sender = new CmccMasSmsSender(executor, props);

        AtomicReference<String> capturedBody = new AtomicReference<>();
        mockServer.expect(requestTo("https://112.35.1.155:1992/sms/norsubmit"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> capturedBody.set(((MockClientHttpRequest) request).getBodyAsString()))
                .andRespond(withSuccess("{\"rspcod\":\"success\",\"mgsGroup\":\"mg2\",\"success\":true}", MediaType.APPLICATION_JSON));

        sender.send("default", "13800138000", "654321", "login");
        mockServer.verify();

        String decodedJson = new String(Base64.getDecoder().decode(capturedBody.get()), StandardCharsets.UTF_8);
        JsonNode node = JSON.readTree(decodedJson);
        assertThat(node.has("secretKey")).isFalse();
        assertThat(node.get("content").asText()).isEqualTo("Code: 654321, valid 5m");
        assertThat(node.get("addSerial").asText()).isEqualTo("01");
        assertThat(node.get("mac").asText()).isEqualTo("fa9befccd951a22c9172d35b01f60462");
    }

    @Test
    void aliyunAcs3HmacSha256MatchesGoldenSignatureByteForByte() {
        MultiAuthProperties props = new MultiAuthProperties();
        MultiAuthProperties.AliyunSmsProperties aliyun = props.getChannels().getSms().getAliyun();
        aliyun.setEndpoint("https://dysmsapi.aliyuncs.com");
        aliyun.setAccessKeyId("LTAI_test_ak_01");
        aliyun.setAccessKeySecret("aliyun_secret_abc");
        aliyun.setSignName("测试签名");
        aliyun.setTemplateCode("SMS_123456");
        aliyun.setCodeParamName("code");

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-08T07:00:00Z"), ZoneOffset.UTC);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        MultiAuthHttpExecutor executor = new MultiAuthHttpExecutor(builder, new OutboundAuditClientInterceptor(e -> {}));
        AliyunSmsSender sender = new AliyunSmsSender(executor, props, fixedClock, () -> "fixed-nonce-001");

        String expectedUrl = "https://dysmsapi.aliyuncs.com/"
                + "?PhoneNumbers=13800138000"
                + "&SignName=%E6%B5%8B%E8%AF%95%E7%AD%BE%E5%90%8D"
                + "&TemplateCode=SMS_123456"
                + "&TemplateParam=%7B%22code%22%3A%22654321%22%7D";
        String expectedAuth = "ACS3-HMAC-SHA256 "
                + "Credential=LTAI_test_ak_01,"
                + "SignedHeaders=host;x-acs-action;x-acs-content-sha256;x-acs-date;x-acs-signature-nonce;x-acs-version,"
                + "Signature=458ad81597d39608116b6b31487cefce2cf1c3715b0ca7d3bc4261df98875f0f";

        mockServer.expect(requestTo(expectedUrl))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("host", "dysmsapi.aliyuncs.com"))
                .andExpect(header("x-acs-action", "SendSms"))
                .andExpect(header("x-acs-version", "2017-05-25"))
                .andExpect(header("x-acs-date", "2026-12-08T07:00:00Z"))
                .andExpect(header("x-acs-signature-nonce", "fixed-nonce-001"))
                .andExpect(header("x-acs-content-sha256", "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"))
                .andExpect(header("Authorization", expectedAuth))
                .andRespond(withSuccess("{\"Code\":\"OK\",\"Message\":\"OK\",\"BizId\":\"biz-1\"}", MediaType.APPLICATION_JSON));

        sender.send("default", "13800138000", "654321", "login");
        mockServer.verify();
    }

    @Test
    void vendorBusinessFailureThrowsThirdPartyApiErrorWithoutSecretLeak() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        MultiAuthHttpExecutor executor = new MultiAuthHttpExecutor(builder, new OutboundAuditClientInterceptor(e -> {}));

        // 1. CMCC MAS business error on HTTP 200
        MultiAuthProperties masProps = new MultiAuthProperties();
        MultiAuthProperties.CmccMasSmsProperties mas = masProps.getChannels().getSms().getCmccMas();
        mas.setEndpoint("https://112.35.1.155:1992/sms/tmpsubmit");
        mas.setEcName("MyCorp");
        mas.setApId("ap1001");
        mas.setSecretKey("SUPER_SECRET_MAS_KEY");
        mas.setSign("SIGN01");
        mas.setTemplateId("tpl_1");

        mockServer.expect(requestTo("https://112.35.1.155:1992/sms/tmpsubmit"))
                .andRespond(withSuccess("{\"rspcod\":\"IllegalMac\",\"success\":false}", MediaType.APPLICATION_JSON));

        CmccMasSmsSender masSender = new CmccMasSmsSender(executor, masProps);
        assertThatThrownBy(() -> masSender.send("default", "13800138000", "123456", "login"))
                .isInstanceOf(MultiAuthException.class)
                .satisfies(ex -> {
                    MultiAuthException mae = (MultiAuthException) ex;
                    assertThat(mae.getErrorCode()).isEqualTo(AuthErrorCode.THIRD_PARTY_API_ERROR);
                    assertThat(mae.getMessage()).doesNotContain("SUPER_SECRET_MAS_KEY");
                });
        mockServer.verify();
        mockServer.reset();

        // 2. Aliyun business error on HTTP 200
        MultiAuthProperties aliProps = new MultiAuthProperties();
        MultiAuthProperties.AliyunSmsProperties aliyun = aliProps.getChannels().getSms().getAliyun();
        aliyun.setAccessKeyId("LTAI_AK");
        aliyun.setAccessKeySecret("SUPER_SECRET_ALI_KEY");
        aliyun.setSignName("Sign");
        aliyun.setTemplateCode("SMS_1");

        mockServer.expect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"Code\":\"isv.MOBILE_NUMBER_ILLEGAL\",\"Message\":\"invalid mobile\"}", MediaType.APPLICATION_JSON));

        AliyunSmsSender aliyunSender = new AliyunSmsSender(executor, aliProps);
        assertThatThrownBy(() -> aliyunSender.send("default", "13800138000", "123456", "login"))
                .isInstanceOf(MultiAuthException.class)
                .satisfies(ex -> {
                    MultiAuthException mae = (MultiAuthException) ex;
                    assertThat(mae.getErrorCode()).isEqualTo(AuthErrorCode.THIRD_PARTY_API_ERROR);
                    assertThat(mae.getMessage())
                            .contains("isv.MOBILE_NUMBER_ILLEGAL")
                            .doesNotContain("SUPER_SECRET_ALI_KEY");
                });
        mockServer.verify();
        mockServer.reset();

        // 3. HTTP template business error on HTTP 200 (Spug)
        MultiAuthProperties httpProps = new MultiAuthProperties();
        MultiAuthProperties.HttpSmsProperties http = httpProps.getChannels().getSms().getHttp();
        http.setMethod("POST");
        http.setUrl("https://push.spug.cc/send/tpl_1");
        http.setContentType("application/json");
        http.setBodyTemplate("{\"code\":\"{code}\",\"targets\":\"{phone}\"}");
        http.setSuccessJsonPath("code");
        http.setSuccessExpectedValue("200");

        mockServer.expect(requestTo("https://push.spug.cc/send/tpl_1"))
                .andRespond(withSuccess("{\"code\":500,\"msg\":\"quota exhausted\"}", MediaType.APPLICATION_JSON));

        HttpTemplateSmsSender httpSender = new HttpTemplateSmsSender(executor, httpProps);
        assertThatThrownBy(() -> httpSender.send("default", "13800138000", "123456", "login"))
                .isInstanceOf(MultiAuthException.class)
                .satisfies(ex -> {
                    MultiAuthException mae = (MultiAuthException) ex;
                    assertThat(mae.getErrorCode()).isEqualTo(AuthErrorCode.THIRD_PARTY_API_ERROR);
                });
        mockServer.verify();
    }

    @Test
    void httpTemplateEscapesJsonQueryAndFormSafely() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        MultiAuthHttpExecutor executor = new MultiAuthHttpExecutor(builder, new OutboundAuditClientInterceptor(e -> {}));

        // 1. JSON body escaping when signName/scene contains quotes & backslashes
        MultiAuthProperties jsonProps = new MultiAuthProperties();
        jsonProps.getChannels().getSms().setSignName("A\"B\\C");
        MultiAuthProperties.HttpSmsProperties jsonHttp = jsonProps.getChannels().getSms().getHttp();
        jsonHttp.setMethod("POST");
        jsonHttp.setUrl("https://gateway.example.com/sms/{scene}");
        jsonHttp.setContentType("application/json");
        jsonHttp.setBodyTemplate("{\"sign\":\"{signName}\",\"code\":\"{code}\",\"phone\":\"{phone}\"}");
        jsonHttp.setSuccessJsonPath("result.ok");
        jsonHttp.setSuccessExpectedValue("true");

        AtomicReference<String> jsonBody = new AtomicReference<>();
        mockServer.expect(requestTo("https://gateway.example.com/sms/login%20web"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> jsonBody.set(((MockClientHttpRequest) request).getBodyAsString()))
                .andRespond(withSuccess("{\"result\":{\"ok\":true}}", MediaType.APPLICATION_JSON));

        HttpTemplateSmsSender sender = new HttpTemplateSmsSender(executor, jsonProps);
        sender.send("default", "+8613800138000", "998877", "login web");
        mockServer.verify();
        assertThat(jsonBody.get()).isEqualTo("{\"sign\":\"A\\\"B\\\\C\",\"code\":\"998877\",\"phone\":\"+8613800138000\"}");
        mockServer.reset();

        // 2. GET query encoding (+ encoded as %2B) & nested path assertion
        MultiAuthProperties getProps = new MultiAuthProperties();
        MultiAuthProperties.HttpSmsProperties getHttp = getProps.getChannels().getSms().getHttp();
        getHttp.setMethod("GET");
        getHttp.setUrl("https://v.juhe.cn/sms/send?mobile={phone}&vars={scene}&key=JUHE_TEST_KEY");
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("X-Trace", "scene-{scene}");
        getHttp.setHeaders(headers);
        getHttp.setSuccessJsonPath("error_code");
        getHttp.setSuccessExpectedValue("0");

        mockServer.expect(requestTo("https://v.juhe.cn/sms/send?mobile=%2B8613800138000&vars=login+web&key=JUHE_TEST_KEY"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Trace", "scene-login web"))
                .andRespond(withSuccess("{\"error_code\":0,\"reason\":\"ok\"}", MediaType.APPLICATION_JSON));

        new HttpTemplateSmsSender(executor, getProps).send("default", "+8613800138000", "998877", "login web");
        mockServer.verify();
        mockServer.reset();

        // 3. Form-urlencoded body encoding
        MultiAuthProperties formProps = new MultiAuthProperties();
        MultiAuthProperties.HttpSmsProperties formHttp = formProps.getChannels().getSms().getHttp();
        formHttp.setMethod("POST");
        formHttp.setUrl("https://eolink.o.apispace.com/sms/send");
        formHttp.setContentType("application/x-www-form-urlencoded");
        formHttp.setBodyTemplate("mobile={phone}&param={code},{ttlMinutes}");
        formHttp.setSuccessJsonPath("code");
        formHttp.setSuccessExpectedValue("000000");

        AtomicReference<String> formBody = new AtomicReference<>();
        mockServer.expect(requestTo("https://eolink.o.apispace.com/sms/send"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> formBody.set(((MockClientHttpRequest) request).getBodyAsString()))
                .andRespond(withSuccess("{\"code\":\"000000\"}", MediaType.APPLICATION_JSON));

        new HttpTemplateSmsSender(executor, formProps).send("default", "+8613800138000", "123456", "login");
        mockServer.verify();
        assertThat(formBody.get()).isEqualTo("mobile=%2B8613800138000&param=123456,5");
    }
}
