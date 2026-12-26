#!/usr/bin/env bash
# システム E2E 用にバックエンドを起動する（playwright.system.config.ts の webServer から呼ばれる）。
#   1. PostgreSQL・Redis を docker compose で起動し、healthy になるまで待つ
#   2. ビルド済みの bootJar（./gradlew :backend:bootJar）を本番と同じ設定で起動する
#      （Flyway のマイグレーションは起動時に流れる。テストデータは global-setup.ts が入れる）
set -euo pipefail
cd "$(dirname "$0")"

docker compose up -d --wait

jar=$(ls ../../backend/build/libs/*.jar 2>/dev/null | grep -v -- '-plain\.jar$' | head -n 1 || true)
if [[ -z "${jar}" ]]; then
  echo "backend の bootJar がありません。リポジトリルートで ./gradlew :backend:bootJar を実行してください" >&2
  exit 1
fi

exec java -jar "${jar}" \
  --server.port="${BACKEND_PORT:?}" \
  --spring.datasource.url=jdbc:postgresql://localhost:55432/ec_e2e \
  --spring.datasource.username=postgres \
  --spring.datasource.password=postgres \
  --spring.data.redis.port=56379 \
  --app.cors.allowed-origins="${WEB_URL:?}"
