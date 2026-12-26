package com.example.ecapi.integration.security;

import static com.example.ecapi.support.IntegrationApi.randomClientIp;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ecapi.support.IntegrationApi;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SecurityConfig の顧客向けルール（{@code hasRole("CUSTOMER")}）を、本物のログイン・セッション・フィルタを通して確かめる。
 *
 * <p>対象: {@code /api/customer/cart/**}・{@code /me/**}・{@code /reviews/**}・{@code
 * /wishlist/**}・{@code /coupons/**}・{@code /shipping-addresses/**}・{@code /api/orders/**}
 */
@IntegrationTest
@DisplayName("認可: 顧客向けAPI")
class CustomerAuthorizationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private IntegrationApi api;

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
        "GET, /api/customer/cart",
        "GET, /api/customer/me",
        "POST, /api/customer/reviews",
        "GET, /api/customer/wishlist",
        "GET, /api/customer/coupons/IT-500OFF/preview?subtotal=1000",
        "GET, /api/customer/shipping-addresses",
        "GET, /api/orders"
    })
    @DisplayName("未ログインなら 401 を返す")
    @TestData("testdata/integration/base.yml")
    void anonymous_isUnauthorized(HttpMethod method, String path) throws Exception {
        mockMvc.perform(requestTo(method, path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
        "GET, /api/customer/cart",
        "GET, /api/customer/me",
        "POST, /api/customer/reviews",
        "GET, /api/customer/wishlist",
        "GET, /api/customer/coupons/IT-500OFF/preview?subtotal=1000",
        "GET, /api/customer/shipping-addresses",
        "GET, /api/orders"
    })
    @DisplayName("従業員（ADMIN）でログインしていても 403 を返す")
    @TestData("testdata/integration/base.yml")
    void employee_isForbidden(HttpMethod method, String path) throws Exception {
        MockHttpSession session = api.loginEmployee(IntegrationApi.ADMIN);

        mockMvc.perform(requestTo(method, path).session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
        "GET, /api/customer/cart",
        "GET, /api/customer/me",
        "POST, /api/customer/reviews",
        "GET, /api/customer/wishlist",
        "GET, /api/customer/coupons/IT-500OFF/preview?subtotal=1000",
        "GET, /api/customer/shipping-addresses",
        "GET, /api/orders"
    })
    @DisplayName("顧客でログインしていれば認可を通過する（401・403 にならない）")
    @TestData("testdata/integration/base.yml")
    void customer_passesAuthorization(HttpMethod method, String path) throws Exception {
        MockHttpSession session = api.loginCustomer(IntegrationApi.CUSTOMER);

        // 認可の確認が目的のため、業務上の結果（400 のバリデーションエラーなど）は問わない
        int status =
                mockMvc.perform(requestTo(method, path).session(session))
                        .andReturn()
                        .getResponse()
                        .getStatus();
        assertThat(status).isNotIn(401, 403).isLessThan(500);
    }

    private static MockHttpServletRequestBuilder requestTo(HttpMethod method, String path) {
        MockHttpServletRequestBuilder builder = request(method, path).with(randomClientIp());
        if (method == HttpMethod.POST) {
            builder.contentType(MediaType.APPLICATION_JSON).content("{}");
        }
        return builder;
    }
}
