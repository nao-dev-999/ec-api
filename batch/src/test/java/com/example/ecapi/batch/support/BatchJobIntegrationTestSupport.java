package com.example.ecapi.batch.support;

import com.example.ecapi.batch.BatchRunner;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * ジョブを最初から最後まで動かす統合テスト（docs/ci-test-policy.md の「batch 統合」）の共通設定。
 *
 * <ul>
 *   <li>本番と同じ Bean 構成（{@code @SpringBootTest}）で、Flyway のスキーマを持つ PostgreSQL に対してジョブを起動する
 *   <li>入出力ディレクトリはテスト用の一時ディレクトリに差し替える
 *   <li>{@link BatchRunner} は起動引数が無いと例外を投げるため、テストではモックにして起動時の実行を止める
 *   <li>各テストの後に全テーブルを TRUNCATE し、入出力ファイルを消す（同じ JobParameters でも再実行できるようにする）
 * </ul>
 *
 * <p>設定をこの基底クラスにまとめることで、ジョブごとのテストクラスが同じ ApplicationContext（とコンテナ）を共有する。
 */
@SpringBootTest
@Import(FlywaySchemaPostgresConfiguration.class)
public abstract class BatchJobIntegrationTestSupport {

    protected static final ZoneId JST = ZoneId.of("Asia/Tokyo");

    protected static final Path INPUT_DIR;
    protected static final Path OUTPUT_DIR;

    static {
        try {
            Path root = Files.createTempDirectory("batch-it-");
            INPUT_DIR = Files.createDirectories(root.resolve("input"));
            OUTPUT_DIR = Files.createDirectories(root.resolve("output"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void batchDirectories(DynamicPropertyRegistry registry) {
        registry.add(
                "batch.input.flag-file-template",
                () -> INPUT_DIR.resolve("payment_confirmed_%s.done").toString());
        registry.add(
                "batch.input.data-file-template",
                () -> INPUT_DIR.resolve("payment_confirmed_%s.csv").toString());
        registry.add("batch.output.dir", OUTPUT_DIR::toString);
    }

    @MockitoBean private BatchRunner batchRunner;

    @Autowired protected JobOperator jobOperator;
    @Autowired protected JdbcTemplate jdbc;

    /** BatchRunner と同じく、対象日（JST）から targetDateFrom/targetDateTo を組み立ててジョブを起動する。 */
    protected JobExecution run(Job job, LocalDate targetDate) throws Exception {
        JobParameters parameters =
                new JobParametersBuilder()
                        .addString(
                                "targetDateFrom",
                                targetDate.atStartOfDay(JST).toInstant().toString())
                        .addString(
                                "targetDateTo",
                                targetDate.plusDays(1).atStartOfDay(JST).toInstant().toString())
                        .toJobParameters();
        return jobOperator.start(job, parameters);
    }

    /** 対象日（JST）の指定時刻。 */
    protected static Instant at(LocalDate date, int hour) {
        return date.atTime(hour, 0).atZone(JST).toInstant();
    }

    @AfterEach
    void cleanUp() throws IOException {
        List<String> tables =
                jdbc.queryForList(
                        "SELECT tablename FROM pg_tables WHERE schemaname = 'public'",
                        String.class);
        jdbc.execute("TRUNCATE TABLE " + String.join(", ", tables) + " RESTART IDENTITY CASCADE");
        for (Path dir : List.of(INPUT_DIR, OUTPUT_DIR)) {
            try (Stream<Path> files = Files.list(dir)) {
                for (Path file : files.toList()) {
                    Files.delete(file);
                }
            }
        }
    }

    // ---- テストデータ（必須カラムだけを埋める） ----

    protected long insertCustomer(String email) {
        return jdbc.queryForObject(
                "INSERT INTO customer (email, password) VALUES (?, 'x') RETURNING id",
                Long.class,
                email);
    }

    protected long insertProduct(String name, int price) {
        return jdbc.queryForObject(
                "INSERT INTO product (name, price, stock) VALUES (?, ?, 10) RETURNING id",
                Long.class,
                name,
                price);
    }

    protected long insertOrder(long customerId, String orderNumber, int totalAmount) {
        return jdbc.queryForObject(
                """
                INSERT INTO customer_order (customer_id, status, total_amount, order_number)
                VALUES (?, 'CONFIRMED', ?, ?) RETURNING id
                """,
                Long.class,
                customerId,
                totalAmount,
                orderNumber);
    }

    protected void insertOrderDetail(long orderId, long productId, int quantity, int unitPrice) {
        jdbc.update(
                """
                INSERT INTO customer_order_detail (customer_order_id, product_id, quantity, unit_price, subtotal)
                VALUES (?, ?, ?, ?, ?)
                """,
                orderId,
                productId,
                quantity,
                unitPrice,
                quantity * unitPrice);
    }

    protected void insertPayment(long orderId, String status, int amount, Instant capturedAt) {
        jdbc.update(
                """
                INSERT INTO payment (customer_order_id, transaction_id, status, amount, fee, net_amount,
                                     authorized_at, captured_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                orderId,
                "txn-" + orderId,
                status,
                amount,
                amount * 3 / 100,
                amount - amount * 3 / 100,
                java.sql.Timestamp.from(capturedAt == null ? Instant.now() : capturedAt),
                capturedAt == null ? null : java.sql.Timestamp.from(capturedAt));
    }
}
