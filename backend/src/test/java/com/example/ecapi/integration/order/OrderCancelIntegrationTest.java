package com.example.ecapi.integration.order;

import static com.example.ecapi.support.IntegrationApi.randomClientIp;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ecapi.support.IntegrationApi;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 注文キャンセル（在庫とクーポンの戻し）と、他人の注文を操作できないことを本物の DB で確かめる。 */
@IntegrationTest
@DisplayName("注文キャンセルと注文の持ち主チェック")
class OrderCancelIntegrationTest {

    private static final long MOUSE = 3001; // 在庫 5

    @Autowired private MockMvc mockMvc;
    @Autowired private IntegrationApi api;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JsonMapper jsonMapper;

    private MockHttpSession customer;
    private long orderId;
    private int orderVersion;

    @BeforeEach
    void placeOrderWithCoupon() throws Exception {
        customer = api.loginCustomer(IntegrationApi.CUSTOMER);
        String body =
                mockMvc.perform(
                                post("/api/orders")
                                        .session(customer)
                                        .with(randomClientIp())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                api.json(
                                                        Map.of(
                                                                "items",
                                                                List.of(
                                                                        Map.of(
                                                                                "productId",
                                                                                MOUSE,
                                                                                "quantity",
                                                                                2)),
                                                                "couponCode",
                                                                "IT-500OFF",
                                                                "shippingAddressId",
                                                                4001))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode order = jsonMapper.readTree(body);
        orderId = order.get("id").asLong();
        orderVersion = order.get("version").asInt();
    }

    @Test
    @DisplayName("キャンセルすると在庫とクーポンの利用回数が元に戻る")
    @TestData("testdata/integration/base.yml")
    void cancel_restoresStockAndCoupon() throws Exception {
        assertThat(stockOf(MOUSE)).isEqualTo(3);

        mockMvc.perform(
                        post("/api/orders/{id}/cancel", orderId)
                                .param("version", String.valueOf(orderVersion))
                                .session(customer)
                                .with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(stockOf(MOUSE)).isEqualTo(5);
        assertThat(couponUsageCount()).isZero();
    }

    @Test
    @DisplayName("古い version でキャンセルすると 409 を返し、在庫は戻らない")
    @TestData("testdata/integration/base.yml")
    void cancel_withStaleVersion_isConflict() throws Exception {
        mockMvc.perform(
                        post("/api/orders/{id}/cancel", orderId)
                                .param("version", String.valueOf(orderVersion + 1))
                                .session(customer)
                                .with(randomClientIp()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        assertThat(stockOf(MOUSE)).isEqualTo(3);
    }

    @Test
    @DisplayName("キャンセル済みの注文をもう一度キャンセルすると 409 を返し、在庫は二重に戻らない")
    @TestData("testdata/integration/base.yml")
    void cancelTwice_isConflict() throws Exception {
        String cancelled =
                mockMvc.perform(
                                post("/api/orders/{id}/cancel", orderId)
                                        .param("version", String.valueOf(orderVersion))
                                        .session(customer)
                                        .with(randomClientIp()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        int newVersion = jsonMapper.readTree(cancelled).get("version").asInt();

        mockMvc.perform(
                        post("/api/orders/{id}/cancel", orderId)
                                .param("version", String.valueOf(newVersion))
                                .session(customer)
                                .with(randomClientIp()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_CANNOT_BE_CANCELLED"));

        assertThat(stockOf(MOUSE)).isEqualTo(5);
    }

    @Test
    @DisplayName("他の顧客の注文は参照もキャンセルもできず 404 を返す")
    @TestData("testdata/integration/base.yml")
    void otherCustomer_cannotSeeOrCancel() throws Exception {
        MockHttpSession other = api.loginCustomer(IntegrationApi.OTHER_CUSTOMER);

        mockMvc.perform(get("/api/orders/{id}", orderId).session(other).with(randomClientIp()))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        post("/api/orders/{id}/cancel", orderId)
                                .param("version", String.valueOf(orderVersion))
                                .session(other)
                                .with(randomClientIp()))
                .andExpect(status().isNotFound());

        assertThat(stockOf(MOUSE)).isEqualTo(3);
        mockMvc.perform(get("/api/orders").session(other).with(randomClientIp()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    private int stockOf(long productId) {
        return jdbc.queryForObject(
                "SELECT stock FROM product WHERE id = ?", Integer.class, productId);
    }

    private int couponUsageCount() {
        return jdbc.queryForObject(
                "SELECT usage_count FROM coupon WHERE code = 'IT-500OFF'", Integer.class);
    }
}
