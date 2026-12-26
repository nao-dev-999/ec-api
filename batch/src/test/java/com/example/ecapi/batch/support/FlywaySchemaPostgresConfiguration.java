package com.example.ecapi.batch.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * ジョブ単位の統合テスト用の PostgreSQL。スキーマは backend が所有する Flyway マイグレーション（本番と同じ DDL）で作る。
 *
 * <p>batch は Flyway を依存に持たないため、マイグレーションの SQL をバージョン順に番号を振ってコンテナの {@code
 * /docker-entrypoint-initdb.d/} にコピーし、PostgreSQL の初期化処理で順に流す。{@link TestcontainersConfiguration}
 * （Hibernate の create-drop）と違い、Spring Batch のメタデータ表やステージング表も本番と同じ定義になる。
 */
@TestConfiguration(proxyBeanMethods = false)
public class FlywaySchemaPostgresConfiguration {

    /** Gradle のテストは batch/ をカレントディレクトリにして動く。 */
    private static final Path MIGRATION_DIR =
            Paths.get("../backend/src/main/resources/db/migration");

    private static final Pattern VERSIONED = Pattern.compile("^V([0-9_]+)__.+\\.sql$");

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        PostgreSQLContainer container =
                new PostgreSQLContainer(DockerImageName.parse("postgres:17"));
        List<Path> migrations = migrationsInVersionOrder();
        for (int i = 0; i < migrations.size(); i++) {
            Path migration = migrations.get(i);
            container.withCopyFileToContainer(
                    MountableFile.forHostPath(migration),
                    "/docker-entrypoint-initdb.d/%03d_%s".formatted(i, migration.getFileName()));
        }
        return container;
    }

    static List<Path> migrationsInVersionOrder() {
        try (Stream<Path> files = Files.list(MIGRATION_DIR)) {
            List<Path> migrations =
                    files.filter(p -> VERSIONED.matcher(p.getFileName().toString()).matches())
                            .sorted(
                                    Comparator.comparing(
                                            FlywaySchemaPostgresConfiguration::version,
                                            VERSION_ORDER))
                            .toList();
            if (migrations.isEmpty()) {
                throw new IllegalStateException(
                        "マイグレーションが見つかりません: " + MIGRATION_DIR.toAbsolutePath());
            }
            return migrations;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** V8_1__xxx.sql → [8, 1]（Flyway と同じく "_" 区切りの数値として比べる）。 */
    private static int[] version(Path migration) {
        Matcher m = VERSIONED.matcher(migration.getFileName().toString());
        if (!m.matches()) {
            throw new IllegalArgumentException(migration.toString());
        }
        return Arrays.stream(m.group(1).split("_")).mapToInt(Integer::parseInt).toArray();
    }

    private static final Comparator<int[]> VERSION_ORDER = Arrays::compare;
}
