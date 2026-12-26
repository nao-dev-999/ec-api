package com.example.ecapi.integration.product;

import static com.example.ecapi.support.IntegrationApi.randomClientIp;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ecapi.support.IntegrationApi;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 管理者の商品登録・更新・削除が、顧客向けの API にどう反映されるかを HTTP から DB まで通して確かめる。 */
@IntegrationTest
@DisplayName("管理者の商品管理と顧客画面への反映")
class AdminProductIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private IntegrationApi api;
    @Autowired private JsonMapper jsonMapper;

    private MockHttpSession productManager;

    @BeforeEach
    void login() throws Exception {
        productManager = api.loginEmployee(IntegrationApi.PRODUCT_MANAGER);
    }

    @Test
    @DisplayName("登録した商品は、未ログインの顧客向け一覧・詳細に表示される")
    @TestData("testdata/integration/base.yml")
    void createdProduct_isVisibleToCustomers() throws Exception {
        long id = createProduct("4Kモニター", 45000, 3).get("id").asLong();

        mockMvc.perform(get("/api/customer/products").param("name", "4K").with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id));
        mockMvc.perform(get("/api/customer/products/{id}", id).with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(45000))
                .andExpect(jsonPath("$.stock").value(3));
    }

    @Test
    @DisplayName("更新した内容は顧客向け詳細に反映される（キャッシュも消える）")
    @TestData("testdata/integration/base.yml")
    void updatedProduct_isReflected() throws Exception {
        // 顧客が先に詳細を見て、キャッシュに載せておく
        mockMvc.perform(get("/api/customer/products/3001").with(randomClientIp()))
                .andExpect(jsonPath("$.price").value(3000));
        int version =
                jsonMapper
                        .readTree(
                                mockMvc.perform(
                                                get("/api/admin/products/3001")
                                                        .session(productManager)
                                                        .with(randomClientIp()))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("version")
                        .asInt();

        mockMvc.perform(
                        put("/api/admin/products/3001")
                                .session(productManager)
                                .with(randomClientIp())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        api.json(
                                                Map.of(
                                                        "id", 3001, "price", 2500, "version",
                                                        version))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/customer/products/3001").with(randomClientIp()))
                .andExpect(jsonPath("$.price").value(2500));
    }

    @Test
    @DisplayName("古い version で更新すると 409 を返し、内容は変わらない")
    @TestData("testdata/integration/base.yml")
    void update_withStaleVersion_isConflict() throws Exception {
        mockMvc.perform(
                        put("/api/admin/products/3001")
                                .session(productManager)
                                .with(randomClientIp())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(api.json(Map.of("id", 3001, "price", 1, "version", 99))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        mockMvc.perform(get("/api/customer/products/3001").with(randomClientIp()))
                .andExpect(jsonPath("$.price").value(3000));
    }

    @Test
    @DisplayName("削除した商品は顧客向け一覧・詳細から消える（論理削除）")
    @TestData("testdata/integration/base.yml")
    void deletedProduct_disappearsFromCustomerApi() throws Exception {
        mockMvc.perform(
                        delete("/api/admin/products/3001")
                                .session(productManager)
                                .with(randomClientIp()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/customer/products/3001").with(randomClientIp()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/customer/products").param("name", "ワイヤレス").with(randomClientIp()))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    private JsonNode createProduct(String name, int price, int stock) throws Exception {
        String body =
                mockMvc.perform(
                                post("/api/admin/products")
                                        .session(productManager)
                                        .with(randomClientIp())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                api.json(
                                                        Map.of(
                                                                "name", name, "price", price,
                                                                "stock", stock))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return jsonMapper.readTree(body);
    }
}
