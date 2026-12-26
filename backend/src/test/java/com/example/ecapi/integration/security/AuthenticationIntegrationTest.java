package com.example.ecapi.integration.security;

import static com.example.ecapi.support.IntegrationApi.randomClientIp;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** ログイン・ログアウトと、従業員用・顧客用の認証が混ざらないことを確かめる。 */
@IntegrationTest
@DisplayName("認証: ログインとログアウト")
class AuthenticationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private IntegrationApi api;

    @Test
    @DisplayName("パスワードが違うと 401（AUTHENTICATION_FAILED）を返す")
    @TestData("testdata/integration/base.yml")
    void wrongPassword_isRejected() throws Exception {
        login("/api/auth/login", IntegrationApi.ADMIN, "wrong-password")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"));
    }

    @Test
    @DisplayName("顧客のアカウントでは管理者ログインできない")
    @TestData("testdata/integration/base.yml")
    void customerCannotLoginAsEmployee() throws Exception {
        login("/api/auth/login", IntegrationApi.CUSTOMER, IntegrationApi.PASSWORD)
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("従業員のアカウントでは顧客ログインできない")
    @TestData("testdata/integration/base.yml")
    void employeeCannotLoginAsCustomer() throws Exception {
        login("/api/customer/auth/login", IntegrationApi.ADMIN, IntegrationApi.PASSWORD)
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("ログイン後は自分の情報を取得でき、ログアウトすると同じセッションでは 401 になる")
    @TestData("testdata/integration/base.yml")
    void logout_invalidatesSession() throws Exception {
        MockHttpSession session = api.loginCustomer(IntegrationApi.CUSTOMER);

        mockMvc.perform(get("/api/customer/me").session(session).with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(IntegrationApi.CUSTOMER));

        mockMvc.perform(post("/api/customer/auth/logout").session(session).with(randomClientIp()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/customer/me").session(session).with(randomClientIp()))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions login(String path, String email, String password) throws Exception {
        return mockMvc.perform(
                post(path)
                        .with(randomClientIp())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(api.json(Map.of("email", email, "password", password))));
    }
}
