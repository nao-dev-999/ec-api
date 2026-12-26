package com.example.ecapi.batch.job.settlementexport;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.ecapi.batch.support.BatchJobIntegrationTestSupport;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

/** settlementExportJob（対象日に確定した決済の精算明細CSV出力 → 完了フラグ出力）を最初から最後まで動かす。 */
@DisplayName("settlementExportJob")
class SettlementExportJobIntegrationTest extends BatchJobIntegrationTestSupport {

    private static final LocalDate TARGET_DATE = LocalDate.of(2026, 12, 24);

    @Autowired
    @Qualifier("settlementExportJob")
    private Job settlementExportJob;

    @Test
    @DisplayName("対象日（00:00 を含み翌日 00:00 を含まない）に確定した決済だけを精算明細CSVに出力し、明細の完了フラグを置く")
    void exportsCapturedPaymentsOfTargetDate() throws Exception {
        long customer = insertCustomer("settlement-it@example.com");
        long inRange1 = insertOrder(customer, "ORD-1", 3000);
        insertPayment(inRange1, "CAPTURED", 3000, at(TARGET_DATE, 0));
        long inRange2 = insertOrder(customer, "ORD-2", 10000);
        insertPayment(inRange2, "CAPTURED", 10000, at(TARGET_DATE, 23));
        long nextDay = insertOrder(customer, "ORD-3", 5000);
        // 対象期間は [対象日 00:00, 翌日 00:00) の半開区間。翌日 00:00:00 ちょうどは翌日分なので出力しない
        insertPayment(nextDay, "CAPTURED", 5000, at(TARGET_DATE.plusDays(1), 0));
        long refunded = insertOrder(customer, "ORD-4", 5000);
        insertPayment(refunded, "REFUNDED", 5000, at(TARGET_DATE, 12));

        JobExecution execution = run(settlementExportJob, TARGET_DATE);

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        Path csv = OUTPUT_DIR.resolve("settlement_detail_20261224.csv");
        List<String> lines = Files.readAllLines(csv);
        assertThat(lines.getFirst())
                .isEqualTo(
                        "order_id,payment_id,captured_at,amount,fee,net_amount,settlement_cycle");
        assertThat(lines.subList(1, lines.size()))
                .hasSize(2)
                .anySatisfy(
                        line -> assertThat(line).startsWith(inRange1 + ",").endsWith(",20261224"))
                .anySatisfy(
                        line ->
                                assertThat(line)
                                        .startsWith(inRange2 + ",")
                                        .contains(",10000.00,300.00,9700.00,"));
        assertThat(OUTPUT_DIR.resolve("settlement_detail_20261224.done")).exists();
    }

    @Test
    @DisplayName("対象の決済が無い日もヘッダーだけのCSVを出力して COMPLETED で終わる")
    void noPayments_writesHeaderOnly() throws Exception {
        JobExecution execution = run(settlementExportJob, TARGET_DATE);

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(Files.readAllLines(OUTPUT_DIR.resolve("settlement_detail_20261224.csv")))
                .hasSize(1);
    }
}
