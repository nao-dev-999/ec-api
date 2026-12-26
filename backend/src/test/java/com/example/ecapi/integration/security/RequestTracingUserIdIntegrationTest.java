package com.example.ecapi.integration.security;

import static com.example.ecapi.support.IntegrationApi.randomClientIp;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ecapi.support.IntegrationApi;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * RequestTracingFilter が、ログイン済みのリクエストで MDC に userId を入れることを確かめる。
 *
 * <p>Controller の中で見える MDC の値を返すテスト用エンドポイント（顧客ログインが必要なパス）を足して確かめる。 テスト用の Bean を足すぶん
 * ApplicationContext が他の統合テストと分かれるため、クラスを分けている。
 */
@IntegrationTest
@DisplayName("フィルタチェーン: MDC の userId")
class RequestTracingUserIdIntegrationTest {

    private static final String MDC_PROBE = "/api/customer/me/__test-mdc";

    @Autowired private MockMvc mockMvc;
    @Autowired private IntegrationApi api;

    @Test
    @DisplayName("ログイン済みなら MDC に顧客の ID が入る（SecurityContextHolderFilter より後で読んでいる）")
    @TestData("testdata/integration/base.yml")
    void userIdIsPutIntoMdcForAuthenticatedRequest() throws Exception {
        MockHttpSession session = api.loginCustomer(IntegrationApi.CUSTOMER);

        mockMvc.perform(get(MDC_PROBE).session(session).with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(content().string("userId=2001"));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class MdcProbeConfig {
        @Bean
        MdcProbeController mdcProbeController() {
            return new MdcProbeController();
        }
    }

    @RestController
    static class MdcProbeController {
        @GetMapping(MDC_PROBE)
        String mdc() {
            return "userId=" + MDC.get("userId");
        }
    }
}
