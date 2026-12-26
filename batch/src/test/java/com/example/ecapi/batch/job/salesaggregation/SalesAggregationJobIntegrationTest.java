package com.example.ecapi.batch.job.salesaggregation;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.ecapi.batch.support.BatchJobIntegrationTestSupport;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

/** salesAggregationJob（パーティション分割した明細の集計 → ステージング → 商品別日次売上への UPSERT）を最初から最後まで動かす。 */
@DisplayName("salesAggregationJob")
class SalesAggregationJobIntegrationTest extends BatchJobIntegrationTestSupport {

    private static final LocalDate TARGET_DATE = LocalDate.of(2026, 12, 24);

    @Autowired
    @Qualifier("salesAggregationJob")
    private Job salesAggregationJob;

    @Test
    @DisplayName("対象日（00:00 を含み翌日 00:00 を含まない）に決済確定（CAPTURED）した注文だけを商品別に集計し、ステージングは片付ける")
    void aggregatesCapturedOrdersOfTargetDateByProduct() throws Exception {
        long customer = insertCustomer("sales-it@example.com");
        long mouse = insertProduct("マウス", 1000);
        long keyboard = insertProduct("キーボード", 500);

        long order1 = insertOrder(customer, "ORD-1", 2500);
        insertOrderDetail(order1, mouse, 2, 1000);
        insertOrderDetail(order1, keyboard, 1, 500);
        insertPayment(order1, "CAPTURED", 2500, at(TARGET_DATE, 10));

        long order2 = insertOrder(customer, "ORD-2", 1000);
        insertOrderDetail(order2, mouse, 1, 1000);
        // 対象期間は [対象日 00:00, 翌日 00:00) の半開区間。対象日 00:00:00 ちょうどは含む
        insertPayment(order2, "CAPTURED", 1000, at(TARGET_DATE, 0));

        // 集計対象外: 前日に確定した注文 / 翌日 00:00:00 ちょうどに確定した注文 / 対象日だが返金済みの注文
        long previousDay = insertOrder(customer, "ORD-3", 1000);
        insertOrderDetail(previousDay, mouse, 1, 1000);
        insertPayment(previousDay, "CAPTURED", 1000, at(TARGET_DATE.minusDays(1), 23));
        long nextDay = insertOrder(customer, "ORD-5", 1000);
        insertOrderDetail(nextDay, mouse, 1, 1000);
        insertPayment(nextDay, "CAPTURED", 1000, at(TARGET_DATE.plusDays(1), 0));
        long refunded = insertOrder(customer, "ORD-4", 500);
        insertOrderDetail(refunded, keyboard, 1, 500);
        insertPayment(refunded, "REFUNDED", 500, at(TARGET_DATE, 12));

        JobExecution execution = run(salesAggregationJob, TARGET_DATE);

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        List<Map<String, Object>> summary =
                jdbc.queryForList(
                        """
                        SELECT product_id, sales_date, total_amount, total_quantity
                        FROM daily_sales_summary_by_product ORDER BY product_id
                        """);
        assertThat(summary).hasSize(2);
        assertRow(summary.get(0), mouse, 3000, 3);
        assertRow(summary.get(1), keyboard, 500, 1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM daily_sales_summary_staging", Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("対象の注文が無い日も COMPLETED で終わり、何も書き込まない")
    void noTargetOrders_completesWithoutRows() throws Exception {
        JobExecution execution = run(salesAggregationJob, TARGET_DATE);

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM daily_sales_summary_by_product",
                                Integer.class))
                .isZero();
    }

    private static void assertRow(
            Map<String, Object> row, long productId, int amount, int quantity) {
        assertThat(((Number) row.get("product_id")).longValue()).isEqualTo(productId);
        assertThat(row.get("sales_date").toString()).isEqualTo(TARGET_DATE.toString());
        assertThat((BigDecimal) row.get("total_amount"))
                .isEqualByComparingTo(BigDecimal.valueOf(amount));
        assertThat(((Number) row.get("total_quantity")).intValue()).isEqualTo(quantity);
    }
}
