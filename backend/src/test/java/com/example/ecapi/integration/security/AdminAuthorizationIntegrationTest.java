package com.example.ecapi.integration.security;

import static com.example.ecapi.support.IntegrationApi.randomClientIp;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ecapi.support.IntegrationApi;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

/**
 * SecurityConfig の {@code /api/admin/**} ルールを、本物のログイン・セッション・フィルタを通して確かめる。
 *
 * <p>ルール: {@code ADMIN}・{@code PRODUCT_MANAGER}・{@code SALES} のいずれかが必須。未ログインは 401、顧客は 403。
 */
@IntegrationTest
@DisplayName("認可: /api/admin/**")
class AdminAuthorizationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private IntegrationApi api;

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "/api/admin/products",
                "/api/admin/categories",
                "/api/admin/customers",
                "/api/admin/employees",
                "/api/admin/orders",
                "/api/admin/coupons",
                "/api/admin/reviews"
            })
    @DisplayName("未ログインなら 401 を返す")
    @TestData("testdata/integration/base.yml")
    void anonymous_isUnauthorized(String path) throws Exception {
        mockMvc.perform(get(path).with(randomClientIp()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/api/admin/products", "/api/admin/employees", "/api/admin/orders"})
    @DisplayName("顧客としてログインしていても 403 を返す")
    @TestData("testdata/integration/base.yml")
    void customer_isForbidden(String path) throws Exception {
        MockHttpSession session = api.loginCustomer(IntegrationApi.CUSTOMER);

        mockMvc.perform(get(path).session(session).with(randomClientIp()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                IntegrationApi.ADMIN,
                IntegrationApi.PRODUCT_MANAGER,
                // SALES は以前 hasAnyRole に含まれておらず、管理APIを一切使えなかった（回帰テスト）
                IntegrationApi.SALES
            })
    @DisplayName("管理者ロール（ADMIN・PRODUCT_MANAGER・SALES）は管理APIを使える")
    @TestData("testdata/integration/base.yml")
    void employeeRoles_canAccessAdminApi(String email) throws Exception {
        MockHttpSession session = api.loginEmployee(email);

        mockMvc.perform(get("/api/admin/products").session(session).with(randomClientIp()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/orders").session(session).with(randomClientIp()))
                .andExpect(status().isOk());
    }
}
