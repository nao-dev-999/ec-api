import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import path from "node:path";

const compose = (args: string[], input?: string) =>
  execFileSync("docker", ["compose", ...args], {
    cwd: __dirname,
    input,
    stdio: [input === undefined ? "ignore" : "pipe", "pipe", "inherit"],
  }).toString();

/**
 * 実行のたびに DB と Redis（セッション・キャッシュ・レート制限）を空にし、seed.sql を入れる。
 * webServer（バックエンド）の起動後に呼ばれるので、Flyway のマイグレーションは済んでいる。
 */
export default function globalSetup(): void {
  const truncate = `
    DO $$
    DECLARE t text;
    BEGIN
      SELECT string_agg(format('%I', tablename), ', ') INTO t
      FROM pg_tables WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history';
      EXECUTE 'TRUNCATE TABLE ' || t || ' RESTART IDENTITY CASCADE';
    END $$;`;
  const seed = readFileSync(path.join(__dirname, "seed.sql"), "utf8");
  compose(
    [
      "exec",
      "-T",
      "postgres",
      "psql",
      "-v",
      "ON_ERROR_STOP=1",
      "-q",
      "-U",
      "postgres",
      "-d",
      "ec_e2e",
    ],
    truncate + "\n" + seed,
  );
  compose(["exec", "-T", "redis", "redis-cli", "FLUSHALL"]);
}
