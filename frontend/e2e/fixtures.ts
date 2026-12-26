import { test as base, expect } from "@playwright/test";
import { MOCK_API_URL } from "./constants";

export const CUSTOMER = { email: "customer@example.com", password: "password" };
export const ADMIN = { email: "admin@example.com", password: "password" };

// 各テストの前にモックAPIの状態(カートなど)を初期化する
export const test = base.extend<{ resetMockApi: void }>({
  resetMockApi: [
    async ({ request }, use) => {
      const res = await request.post(`${MOCK_API_URL}/__reset`);
      expect(res.ok()).toBeTruthy();
      await use();
    },
    { auto: true },
  ],
});

export { expect };

export async function loginAsCustomer(
  page: import("@playwright/test").Page,
): Promise<void> {
  await page.goto("/login");
  await page.getByLabel("メールアドレス").fill(CUSTOMER.email);
  await page.getByLabel("パスワード").fill(CUSTOMER.password);
  await page.getByRole("button", { name: "ログイン" }).click();
  await expect(page).toHaveURL(/\/products$/);
}

export async function loginAsAdmin(
  page: import("@playwright/test").Page,
): Promise<void> {
  await page.goto("/admin/login");
  await page.getByLabel("メールアドレス").fill(ADMIN.email);
  await page.getByLabel("パスワード").fill(ADMIN.password);
  await page.getByRole("button", { name: "ログイン" }).click();
  await expect(page).toHaveURL(/\/admin$/);
}

/** 商品詳細から指定数量をカートに入れ、カート画面を開く */
export async function addToCartAndOpenCart(
  page: import("@playwright/test").Page,
  productId: number,
  quantity: number,
): Promise<void> {
  await page.goto(`/products/${productId}`);
  await page.getByLabel("数量:").fill(String(quantity));
  await page.getByRole("button", { name: "カートに追加" }).click();
  await expect(page.getByText("カートに追加しました")).toBeVisible();
  await page
    .getByRole("navigation")
    .getByRole("link", { name: "カート" })
    .click();
  await expect(page).toHaveURL(/\/cart$/);
}
