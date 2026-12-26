// システム E2E で使うポート・URL（playwright.system.config.ts とテストの双方から参照する）。
// フロントエンド E2E（e2e/ のモック API 版）と同時に動かせるよう、ポートを分けている。
export const WEB_PORT = 3200;
export const BACKEND_PORT = 8180;
export const WEB_URL = `http://localhost:${WEB_PORT}`;
export const BACKEND_URL = `http://localhost:${BACKEND_PORT}`;

export const PASSWORD = "password";
export const CUSTOMER_EMAIL = "e2e-customer@example.com";
export const ADMIN_EMAIL = "e2e-admin@example.com";
export const SALES_EMAIL = "e2e-sales@example.com";
