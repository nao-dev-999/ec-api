package com.example.ecapi.integration.security;

import static com.example.ecapi.support.IntegrationApi.clientIp;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ecapi.support.IntegrationApi;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SecurityConfig で {@code new} して登録している自前フィルタ（RateLimitingFilter・RequestTracingFilter）が、
 * 本番と同じフィルタチェーンに組み込まれていることを確かめる。
 *
 * <p>フィルタ単体のロジックは {@code RateLimitingFilterTest} が確かめている。ここでは「チェーンのどこに登録されているか」を見る
 * （SecurityContextHolderFilter より後に置かないと、ログイン済みでも未認証に見える）。
 */
@IntegrationTest
@DisplayName("フィルタチェーン")
class FilterChainIntegrationTest {

    private static final int LOGIN_LIMIT_PER_MINUTE = 10;

    @Autowired private MockMvc mockMvc;
    @Autowired private IntegrationApi api;
    @Autowired private RedisConnectionFactory redisConnectionFactory;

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

    @Test
    @DisplayName("ログイン済みのリクエストは、IP ではなくユーザー単位でレート制限のバケットが作られる")
    @TestData("testdata/integration/base.yml")
    void authenticatedRequestIsRateLimitedPerUser() throws Exception {
        MockHttpSession session = api.loginCustomer(IntegrationApi.CUSTOMER);

        mockMvc.perform(get("/api/customer/me").session(session).with(clientIp("198.51.100.30")))
                .andExpect(status().isOk());

        // RateLimitingFilter が SecurityContextHolderFilter より前にあると、ここは常に "GENERAL:ip:..." になる
        assertThat(redisKeys("GENERAL:*"))
                .contains("GENERAL:user:2001")
                .doesNotContain("GENERAL:ip:198.51.100.30");
    }

    private Set<String> redisKeys(String pattern) {
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            Set<byte[]> keys =
                    connection.keyCommands().keys(pattern.getBytes(StandardCharsets.UTF_8));
            return keys.stream()
                    .map(k -> new String(k, StandardCharsets.UTF_8))
                    .collect(Collectors.toSet());
        }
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
