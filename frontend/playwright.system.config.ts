import { defineConfig, devices } from "@playwright/test";
import {
  BACKEND_PORT,
  BACKEND_URL,
  WEB_PORT,
  WEB_URL,
} from "./e2e-system/constants";

// システム E2E（docs/ci-test-policy.md）の設定。モックを使わず、本物を全部つないで動かす:
//   ブラウザ → Next.js（next build 済みを next start） → Spring Boot（bootJar） → PostgreSQL / Redis（docker compose）
// 事前に ./gradlew :backend:bootJar が必要。実行は npm run test:e2e:system。

export default defineConfig({
  testDir: "./e2e-system",
  // DB を全テストで共有するため直列で実行する（各テストは自分で作ったデータだけを前提にする）
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [["list"], ["html", { open: "never" }]] : "list",
  globalSetup: "./e2e-system/global-setup.ts",
  timeout: 60_000,
  use: {
    baseURL: WEB_URL,
    trace: "on-first-retry",
  },
  projects: [
    {
      name: "chromium",
      use: {
        ...devices["Desktop Chrome"],
        launchOptions: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH
          ? { executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH }
          : undefined,
      },
    },
  ],
  webServer: [
    {
      command: "./e2e-system/start-backend.sh",
      url: `${BACKEND_URL}/actuator/health`,
      env: { BACKEND_PORT: String(BACKEND_PORT), WEB_URL },
      reuseExistingServer: !process.env.CI,
      timeout: 180_000,
    },
    {
      command: `npx next build && npx next start --port ${WEB_PORT}`,
      url: WEB_URL,
      env: { NEXT_PUBLIC_API_BASE_URL: BACKEND_URL },
      reuseExistingServer: !process.env.CI,
      timeout: 300_000,
    },
  ],
});
