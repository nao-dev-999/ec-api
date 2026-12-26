package com.example.ecapi.integration.security;

import static com.example.ecapi.support.IntegrationApi.clientIp;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ecapi.support.IntegrationApi;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SecurityConfig で {@code new} して登録している自前フィルタ（RateLimitingFilter・RequestTracingFilter）が、
 * 本番と同じフィルタチェーンに組み込まれていることを確かめる。
 *
 * <p>フィルタ単体のロジックは {@code RateLimitingFilterTest} が確かめている。ここでは「チェーンに登録されているか」だけを見る。
 */
@IntegrationTest
@DisplayName("フィルタチェーン")
class FilterChainIntegrationTest {

    private static final int LOGIN_LIMIT_PER_MINUTE = 10;

    @Autowired private MockMvc mockMvc;
    @Autowired private IntegrationApi api;

    @Test
    @DisplayName("同じIPからのログインは1分あたり10回までで、11回目は 429 になる。別のIPは影響を受けない")
    @TestData("testdata/integration/base.yml")
    void loginIsRateLimitedPerIp() throws Exception {
        for (int i = 0; i < LOGIN_LIMIT_PER_MINUTE; i++) {
            wrongLogin("198.51.100.10").andExpect(status().isUnauthorized());
        }

        wrongLogin("198.51.100.10")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));

        wrongLogin("198.51.100.11").andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("レスポンスに X-Request-Id が付き、リクエストで渡した値はそのまま返る")
    void requestIdIsPropagated() throws Exception {
        mockMvc.perform(get("/api/customer/products").with(clientIp("198.51.100.20")))
                .andExpect(header().exists("X-Request-Id"));

        mockMvc.perform(
                        get("/api/customer/products")
                                .header("X-Request-Id", "it-request-123")
                                .with(clientIp("198.51.100.20")))
                .andExpect(header().string("X-Request-Id", "it-request-123"));
    }

    @Test
    @DisplayName("フィルタで 401 になったレスポンスにも X-Request-Id が付く（トレーシングがセキュリティより前にある）")
    void requestIdIsSetEvenWhenSecurityRejects() throws Exception {
        mockMvc.perform(get("/api/admin/products").with(clientIp("198.51.100.21")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("X-Request-Id"));
    }

    private ResultActions wrongLogin(String ip) throws Exception {
        return mockMvc.perform(
                post("/api/auth/login")
                        .with(clientIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                api.json(
                                        Map.of(
                                                "email",
                                                IntegrationApi.ADMIN,
                                                "password",
                                                "wrong-password"))));
    }
}
