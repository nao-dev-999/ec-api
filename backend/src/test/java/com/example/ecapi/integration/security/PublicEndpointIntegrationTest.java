package com.example.ecapi.integration.security;

import static com.example.ecapi.support.IntegrationApi.randomClientIp;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ecapi.support.IntegrationApi;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

/** SecurityConfig の permitAll ルールと、どのルールにも当たらないパスの denyAll を確かめる。 */
@IntegrationTest
@DisplayName("認可: 認証不要のAPIと denyAll")
class PublicEndpointIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private IntegrationApi api;

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "/api/customer/products",
                "/api/customer/products/3001",
                "/api/customer/products/3001/reviews",
                "/actuator/health",
                "/v3/api-docs"
            })
    @DisplayName("未ログインでも 200 を返す")
    @TestData("testdata/integration/base.yml")
    void publicEndpoints_areAccessibleWithoutLogin(String path) throws Exception {
        mockMvc.perform(get(path).with(randomClientIp())).andExpect(status().isOk());
    }

    @Test
    @DisplayName("どのルールにも当たらないパスは、未ログインなら 401 を返す")
    void unknownPath_anonymous_isUnauthorized() throws Exception {
        mockMvc.perform(get("/api/unknown").with(randomClientIp()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("どのルールにも当たらないパスは、ログイン済みでも 403 を返す（denyAll）")
    @TestData("testdata/integration/base.yml")
    void unknownPath_authenticated_isForbidden() throws Exception {
        MockHttpSession session = api.loginEmployee(IntegrationApi.ADMIN);

        mockMvc.perform(get("/api/unknown").session(session).with(randomClientIp()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }
}
