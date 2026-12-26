package com.example.ecapi.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

/**
 * 統合テストで本物のログイン API を呼び、ログイン済みのセッションを取り出すヘルパー。
 *
 * <p>{@code @WithMockUser} などで SecurityContext を差し込まず、本番と同じログイン API（AuthenticationManager・
 * パスワード照合・SecurityContext のセッション保存）を通す。MockMvc ではセッションは {@link MockHttpSession} に保存されるため、
 * 以降のリクエストには {@code .session(session)} で渡す。Cookie・Redis 上のセッションまで含めた確認はシステム E2E が担当する。
 *
 * <p>{@link IntegrationTest} の {@code @Import} で Bean になる。{@code @Component} にすると、MockMvc を持たない他の
 * {@code @SpringBootTest} にもコンポーネントスキャンで拾われて起動に失敗するため、付けない。
 */
public class IntegrationApi {

    /**
     * testdata/integration/*.yml のアカウントに共通のパスワード（BCrypt ハッシュは R__init_data.sql と同じ。同ファイルのコメントは
     * password123 だが、ハッシュの実際の値は password）。
     */
    public static final String PASSWORD = "password";

    public static final String ADMIN = "it-admin@example.com";
    public static final String PRODUCT_MANAGER = "it-pm@example.com";
    public static final String SALES = "it-sales@example.com";
    public static final String CUSTOMER = "it-customer@example.com";
    public static final String OTHER_CUSTOMER = "it-customer2@example.com";

    private final MockMvc mockMvc;
    private final JsonMapper jsonMapper;

    public IntegrationApi(MockMvc mockMvc, JsonMapper jsonMapper) {
        this.mockMvc = mockMvc;
        this.jsonMapper = jsonMapper;
    }

    /** 管理者ログイン（/api/auth/login）を行い、ログイン済みのセッションを返す。 */
    public MockHttpSession loginEmployee(String email) throws Exception {
        return login("/api/auth/login", email);
    }

    /** 顧客ログイン（/api/customer/auth/login）を行い、ログイン済みのセッションを返す。 */
    public MockHttpSession loginCustomer(String email) throws Exception {
        return login("/api/customer/auth/login", email);
    }

    private MockHttpSession login(String path, String email) throws Exception {
        MvcResult result =
                mockMvc.perform(
                                post(path)
                                        .with(randomClientIp())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                json(Map.of("email", email, "password", PASSWORD))))
                        .andExpect(status().isOk())
                        .andReturn();
        if (!(result.getRequest().getSession(false) instanceof MockHttpSession session)) {
            throw new IllegalStateException("ログイン後のセッションがありません: " + email);
        }
        return session;
    }

    public String json(Object value) {
        return jsonMapper.writeValueAsString(value);
    }

    /**
     * 未認証リクエストは IP 単位でレート制限される（RateLimitingFilter）。テストが同じ IP を使い続けて 429 にならないよう、 リクエストごとに別の IP
     * に見せる。
     */
    public static RequestPostProcessor randomClientIp() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        return clientIp("10.%d.%d.%d".formatted(r.nextInt(256), r.nextInt(256), r.nextInt(1, 255)));
    }

    public static RequestPostProcessor clientIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
