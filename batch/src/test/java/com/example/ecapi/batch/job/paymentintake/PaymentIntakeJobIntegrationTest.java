package com.example.ecapi.batch.job.paymentintake;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.ecapi.batch.support.BatchJobIntegrationTestSupport;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

/** paymentIntakeJob（到着フラグ確認 → 決済確定CSVの取込 → 注文との突合と payment への UPSERT）を最初から最後まで動かす。 */
@DisplayName("paymentIntakeJob")
class PaymentIntakeJobIntegrationTest extends BatchJobIntegrationTestSupport {

    private static final LocalDate TARGET_DATE = LocalDate.of(2026, 12, 24);
    private static final String HEADER =
            "order_number,transaction_id,customer_id,payment_method,status,amount,fee,settled_at";

    @Autowired
    @Qualifier("paymentIntakeJob")
    private Job paymentIntakeJob;

    @Test
    @DisplayName("到着フラグが無ければ FAILED で終わり、CSV は取り込まない")
    void withoutArrivalFlag_fails() throws Exception {
        writeCsv(List.of("ORD-A,txn-a,1,CARD,SETTLED,3000,90,2026-12-24T01:00:00Z"));

        JobExecution execution = run(paymentIntakeJob, TARGET_DATE);

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(count("payment_confirmation_staging")).isZero();
        assertThat(count("payment")).isZero();
    }

    @Test
    @DisplayName("CSVのヘッダーが想定と違えば FAILED で終わる")
    void withInvalidHeader_fails() throws Exception {
        writeFlag();
        Files.writeString(
                INPUT_DIR.resolve("payment_confirmed_20261224.csv"), "wrong,header\nORD-A,txn-a\n");

        JobExecution execution = run(paymentIntakeJob, TARGET_DATE);

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(count("payment")).isZero();
    }

    @Test
    @DisplayName("突合できた行は payment と注文の決済状態に反映し、注文が無い行はアラートに記録して完了する")
    void reconcilesPaymentsAndRecordsOrphans() throws Exception {
        long customerId = insertCustomer("batch-it@example.com");
        long settled = insertOrder(customerId, "ORD-A", 3000);
        long refunded = insertOrder(customerId, "ORD-B", 5000);
        writeFlag();
        writeCsv(
                List.of(
                        "ORD-A,txn-a," + customerId + ",CARD,SETTLED,3000,90,2026-12-24T01:00:00Z",
                        "ORD-B,txn-b,"
                                + customerId
                                + ",CARD,REFUNDED,5000,150,2026-12-24T02:00:00Z",
                        "ORD-NOT-EXIST,txn-x,"
                                + customerId
                                + ",CARD,SETTLED,1000,30,2026-12-24T03:00:00Z"));

        JobExecution execution = run(paymentIntakeJob, TARGET_DATE);

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(execution.getExitStatus().getExitCode())
                .isEqualTo(
                        PaymentReconciliationAlertJobListener
                                .EXIT_STATUS_PARTIAL_SUCCESS_WITH_ALERTS)
                .isNotEqualTo(ExitStatus.COMPLETED.getExitCode());

        Map<String, Object> capturedPayment =
                jdbc.queryForMap("SELECT * FROM payment WHERE customer_order_id = ?", settled);
        assertThat(capturedPayment.get("status")).isEqualTo("CAPTURED");
        assertThat(((java.sql.Timestamp) capturedPayment.get("captured_at")).toInstant())
                .isEqualTo(Instant.parse("2026-12-24T01:00:00Z"));
        assertThat(paymentStatusOf(settled)).isEqualTo("CAPTURED");

        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM payment WHERE customer_order_id = ?",
                                String.class,
                                refunded))
                .isEqualTo("REFUNDED");
        assertThat(paymentStatusOf(refunded)).isEqualTo("REFUNDED");

        assertThat(count("payment")).isEqualTo(2);
        assertThat(
                        jdbc.queryForList(
                                "SELECT order_number FROM payment_reconciliation_alerts",
                                String.class))
                .containsExactly("ORD-NOT-EXIST");
    }

    private void writeFlag() throws Exception {
        Files.createFile(INPUT_DIR.resolve("payment_confirmed_20261224.done"));
    }

    private void writeCsv(List<String> lines) throws Exception {
        Files.writeString(
                INPUT_DIR.resolve("payment_confirmed_20261224.csv"),
                HEADER + "\n" + String.join("\n", lines) + "\n");
    }

    private String paymentStatusOf(long orderId) {
        return jdbc.queryForObject(
                "SELECT payment_status FROM customer_order WHERE id = ?", String.class, orderId);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
