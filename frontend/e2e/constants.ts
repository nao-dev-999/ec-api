// E2Eテストで使うポート・URL(playwright.config.ts とテストの双方から参照する)
export const WEB_PORT = 3100;
export const MOCK_API_PORT = 3101;
export const WEB_URL = `http://localhost:${WEB_PORT}`;
export const MOCK_API_URL = `http://localhost:${MOCK_API_PORT}`;
