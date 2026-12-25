import { defineConfig, devices } from "@playwright/test";
import {
  MOCK_API_PORT,
  MOCK_API_URL,
  WEB_PORT,
  WEB_URL,
} from "./e2e/constants";

// E2E(ブラウザ操作)テストの設定。
// バックエンドの代わりに e2e/mock-api/server.mjs を起動し、
// Next.js の開発サーバーをそのモックAPIへ向けて動かす。

export default defineConfig({
  testDir: "./e2e",
  // モックAPIの状態(カート等)を全テストで共有するため直列で実行する
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [["list"], ["html", { open: "never" }]] : "list",
  use: {
    baseURL: WEB_URL,
    trace: "on-first-retry",
  },
  projects: [
    {
      name: "chromium",
      use: {
        ...devices["Desktop Chrome"],
        // プリインストール済みの Chromium を使う場合に指定(未指定なら npx playwright install したもの)
        launchOptions: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH
          ? { executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH }
          : undefined,
      },
    },
  ],
  webServer: [
    {
      command: "node e2e/mock-api/server.mjs",
      url: `${MOCK_API_URL}/api/customer/products`,
      env: {
        MOCK_API_PORT: String(MOCK_API_PORT),
        MOCK_API_ALLOWED_ORIGIN: WEB_URL,
      },
      reuseExistingServer: !process.env.CI,
    },
    {
      command: `npx next dev --port ${WEB_PORT}`,
      url: WEB_URL,
      env: {
        NEXT_PUBLIC_API_BASE_URL: MOCK_API_URL,
      },
      reuseExistingServer: !process.env.CI,
      timeout: 180_000,
    },
  ],
});
