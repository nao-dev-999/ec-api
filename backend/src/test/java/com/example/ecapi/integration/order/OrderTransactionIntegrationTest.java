package com.example.ecapi.integration.order;

import static com.example.ecapi.support.IntegrationApi.randomClientIp;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ecapi.support.IntegrationApi;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import java.util.HashMap;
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
import org.springframework.test.web.servlet.ResultActions;

/**
 * 注文確定（POST /api/orders → OrderService.create）のトランザクションを、本物の DB で確かめる。
 *
 * <p>OrderService.create は商品ごとに在庫を減らしながらループし、途中で在庫不足・クーポン不正の例外が起きうる。 そのとき先に減らした在庫を元に戻すのは
 * {@code @Transactional} のロールバックだけなので、Mockito の単体テストでは確かめられない。
 */
@IntegrationTest
@DisplayName("注文確定のトランザクション")
class OrderTransactionIntegrationTest {

    private static final long MOUSE = 3001; // 在庫 5・3,000円
    private static final long KEYBOARD = 3002; // 在庫 1・12,000円
    private static final long CUSTOMER_ID = 2001;
    private static final long SHIPPING_ADDRESS = 4001;

    @Autowired private MockMvc mockMvc;
    @Autowired private IntegrationApi api;
    @Autowired private JdbcTemplate jdbc;

    private MockHttpSession customer;

    @BeforeEach
    void loginAndFillCart() throws Exception {
        customer = api.loginCustomer(IntegrationApi.CUSTOMER);
    }

    @Test
    @DisplayName("成功すると在庫が減り、クーポンの利用回数が増え、カートが空になる")
    @TestData("testdata/integration/base.yml")
    void success_commitsAllChanges() throws Exception {
        addToCart(MOUSE, 2);

        placeOrder(List.of(item(MOUSE, 2)), "IT-500OFF")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(5500)) // 3,000円 × 2 − 500円
                .andExpect(jsonPath("$.discountAmount").value(500))
                .andExpect(jsonPath("$.shippingPrefecture").value("東京都"));

        assertThat(stockOf(MOUSE)).isEqualTo(3);
        assertThat(couponUsageCount("IT-500OFF")).isEqualTo(1);
        assertThat(cartItemCount()).isZero();
        assertThat(orderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("2つ目の商品で在庫不足になると 409 を返し、1つ目の商品の在庫も元に戻る")
    @TestData("testdata/integration/base.yml")
    void insufficientStockOnSecondItem_rollsBackFirstItem() throws Exception {
        addToCart(MOUSE, 2);

        placeOrder(List.of(item(MOUSE, 2), item(KEYBOARD, 2)), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        assertThat(stockOf(MOUSE)).isEqualTo(5);
        assertThat(stockOf(KEYBOARD)).isEqualTo(1);
        assertThat(orderCount()).isZero();
        assertThat(cartItemCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("使えないクーポンを指定すると 409 を返し、減らした在庫は元に戻る")
    @TestData("testdata/integration/base.yml")
    void invalidCoupon_rollsBackStock() throws Exception {
        placeOrder(List.of(item(MOUSE, 1)), "IT-INACTIVE")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPON_NOT_ALLOWED"));

        assertThat(stockOf(MOUSE)).isEqualTo(5);
        assertThat(couponUsageCount("IT-INACTIVE")).isZero();
        assertThat(orderCount()).isZero();
    }

    @Test
    @DisplayName("同じ顧客が同じクーポンを2回使うと、2回目は 409 になり在庫は減らない")
    @TestData("testdata/integration/base.yml")
    void couponCannotBeUsedTwiceBySameCustomer() throws Exception {
        placeOrder(List.of(item(MOUSE, 1)), "IT-500OFF").andExpect(status().isCreated());

        placeOrder(List.of(item(MOUSE, 1)), "IT-500OFF")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPON_NOT_ALLOWED"));

        assertThat(stockOf(MOUSE)).isEqualTo(4);
        assertThat(couponUsageCount("IT-500OFF")).isEqualTo(1);
    }

    private void addToCart(long productId, int quantity) throws Exception {
        mockMvc.perform(
                        post("/api/customer/cart/items")
                                .session(customer)
                                .with(randomClientIp())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        api.json(
                                                Map.of(
                                                        "productId",
                                                        productId,
                                                        "quantity",
                                                        quantity))))
                .andExpect(status().is2xxSuccessful());
    }

    private ResultActions placeOrder(List<Map<String, Object>> items, String couponCode)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("items", items);
        body.put("shippingAddressId", SHIPPING_ADDRESS);
        body.put("couponCode", couponCode);
        return mockMvc.perform(
                post("/api/orders")
                        .session(customer)
                        .with(randomClientIp())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(api.json(body)));
    }

    private static Map<String, Object> item(long productId, int quantity) {
        return Map.of("productId", productId, "quantity", quantity);
    }

    private int stockOf(long productId) {
        return jdbc.queryForObject(
                "SELECT stock FROM product WHERE id = ?", Integer.class, productId);
    }

    private int couponUsageCount(String code) {
        return jdbc.queryForObject(
                "SELECT usage_count FROM coupon WHERE code = ?", Integer.class, code);
    }

    private int cartItemCount() {
        return jdbc.queryForObject(
                "SELECT count(*) FROM cart_item WHERE customer_id = ?", Integer.class, CUSTOMER_ID);
    }

    private int orderCount() {
        return jdbc.queryForObject("SELECT count(*) FROM customer_order", Integer.class);
    }
}
