package com.example.ecapi.integration.product;

import static com.example.ecapi.support.IntegrationApi.randomClientIp;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 顧客向けの商品検索（GET /api/customer/products → ProductSpecification）を、HTTP から DB まで通して確かめる。
 *
 * <p>単体テストは {@code any(Specification.class)} で受けているため、検索条件の中身は確かめていない。
 */
@IntegrationTest
@DisplayName("商品検索")
class ProductSearchIntegrationTest {

    @Autowired private MockMvc mockMvc;

    @Test
    @DisplayName("商品名は部分一致・大文字小文字を区別せず、論理削除済みの商品は含まない")
    @TestData("testdata/integration/product-search.yml")
    void searchByName_isPartialCaseInsensitiveAndExcludesDeleted() throws Exception {
        mockMvc.perform(get("/api/customer/products").param("name", "mouse").with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", contains("Gaming MOUSE")));

        mockMvc.perform(get("/api/customer/products").param("name", "マウス").with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", contains("ワイヤレスマウス")));
    }

    @Test
    @DisplayName("商品説明で部分一致検索できる")
    @TestData("testdata/integration/product-search.yml")
    void searchByDescription() throws Exception {
        mockMvc.perform(
                        get("/api/customer/products")
                                .param("description", "マウス")
                                .with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                "$.content[*].name",
                                containsInAnyOrder("ワイヤレスマウス", "Gaming MOUSE")));
    }

    @Test
    @DisplayName("価格は指定値以下で絞り込み、条件を複数指定すると AND になる")
    @TestData("testdata/integration/product-search.yml")
    void searchByPriceAndCombinedConditions() throws Exception {
        mockMvc.perform(get("/api/customer/products").param("price", "8000").with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                "$.content[*].name",
                                containsInAnyOrder("ワイヤレスマウス", "Gaming MOUSE")));

        mockMvc.perform(
                        get("/api/customer/products")
                                .param("description", "マウス")
                                .param("price", "5000")
                                .with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", contains("ワイヤレスマウス")));
    }

    @Test
    @DisplayName("page・size がページングに反映され、商品名の昇順で並ぶ")
    @TestData("testdata/integration/product-search.yml")
    void paging_isAppliedAndSortedByName() throws Exception {
        // 名前の昇順: "Gaming MOUSE" < "メカニカルキーボード" < "ワイヤレスマウス"
        mockMvc.perform(
                        get("/api/customer/products")
                                .param("page", "1")
                                .param("size", "1")
                                .with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.content[*].name", contains("メカニカルキーボード")));
    }
}
