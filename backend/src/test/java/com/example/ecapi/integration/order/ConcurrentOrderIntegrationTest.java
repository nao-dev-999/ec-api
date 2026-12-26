package com.example.ecapi.integration.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.ecapi.exception.InsufficientStockException;
import com.example.ecapi.service.order.OrderService;
import com.example.ecapi.service.order.dto.CreateOrder;
import com.example.ecapi.service.order.dto.CreateOrderItem;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 同じ商品に注文が同時に集中したとき、在庫がマイナスにならず、売れた数と在庫の減りが一致することを確かめる。
 *
 * <p>在庫の整合性は Product の {@code @Version}（楽観ロック）が守る。同時に更新した側はコミット時に {@link
 * OptimisticLockingFailureException} になる（HTTP では GlobalExceptionHandler が 409 に変換する）。
 */
@IntegrationTest
@DisplayName("同時注文と在庫の整合性")
class ConcurrentOrderIntegrationTest {

    private static final long MOUSE = 3001;
    private static final int INITIAL_STOCK = 3;
    private static final int CONCURRENT_ORDERS = 8;

    @Autowired private OrderService orderService;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("在庫3の商品に8件の注文が同時に来ても、在庫は0未満にならず、成功件数ぶんだけ減る")
    @TestData("testdata/integration/base.yml")
    void concurrentOrders_neverOversell() throws Exception {
        jdbc.update("UPDATE product SET stock = ? WHERE id = ?", INITIAL_STOCK, MOUSE);

        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(CONCURRENT_ORDERS)) {
            for (int i = 0; i < CONCURRENT_ORDERS; i++) {
                results.add(
                        pool.submit(
                                () -> {
                                    start.await();
                                    return tryOrder();
                                }));
            }
            start.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();
        }

        int succeeded = 0;
        for (Future<Boolean> result : results) {
            if (result.get()) {
                succeeded++;
            }
        }
        int stock =
                jdbc.queryForObject("SELECT stock FROM product WHERE id = ?", Integer.class, MOUSE);
        int orders = jdbc.queryForObject("SELECT count(*) FROM customer_order", Integer.class);

        assertThat(succeeded).isBetween(1, INITIAL_STOCK);
        assertThat(stock).isEqualTo(INITIAL_STOCK - succeeded).isNotNegative();
        assertThat(orders).isEqualTo(succeeded);
    }

    /** 成功なら true。在庫不足・楽観ロックの競合なら false。それ以外の例外はテスト失敗にする。 */
    private boolean tryOrder() {
        try {
            orderService.create(
                    new CreateOrder(2001L, List.of(new CreateOrderItem(MOUSE, 1)), null, 4001L));
            return true;
        } catch (InsufficientStockException | OptimisticLockingFailureException e) {
            return false;
        }
    }
}
