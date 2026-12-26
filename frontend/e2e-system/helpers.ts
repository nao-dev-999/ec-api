import { expect, type Page } from "@playwright/test";
import { ADMIN_EMAIL, CUSTOMER_EMAIL, PASSWORD } from "./constants";

export async function loginAsCustomer(page: Page, email = CUSTOMER_EMAIL) {
  await page.goto("/login");
  await page.getByLabel("メールアドレス").fill(email);
  await page.getByLabel("パスワード").fill(PASSWORD);
  await page.getByRole("button", { name: "ログイン" }).click();
  await expect(page).toHaveURL(/\/products$/);
}

export async function loginAsEmployee(page: Page, email = ADMIN_EMAIL) {
  await page.goto("/admin/login");
  await page.getByLabel("メールアドレス").fill(email);
  await page.getByLabel("パスワード").fill(PASSWORD);
  await page.getByRole("button", { name: "ログイン" }).click();
  await expect(page).toHaveURL(/\/admin$/);
}
