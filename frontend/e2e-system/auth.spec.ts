import { test, expect } from "@playwright/test";
import { loginAsCustomer, loginAsEmployee } from "./helpers";
import { CUSTOMER_EMAIL, PASSWORD, SALES_EMAIL } from "./constants";

test.describe("認証・認可", () => {
  test("ログアウトするとセッションが無効になり、注文履歴を開くとログイン画面へ戻される", async ({
    page,
  }) => {
    await loginAsCustomer(page);
    await page.goto("/orders");
    await expect(page.getByRole("heading", { name: "注文履歴" })).toBeVisible();

    await page
      .getByRole("navigation")
      .getByRole("button", { name: "ログアウト" })
      .click();
    await expect(page).toHaveURL(/\/login$/);

    await page.goto("/orders");
    await expect(page).toHaveURL(/\/login$/);
  });

  test("SALES ロールの従業員は管理画面にログインして商品管理・注文管理を開ける", async ({
    page,
  }) => {
    await loginAsEmployee(page, SALES_EMAIL);

    await page.goto("/admin/products");
    await expect(page.getByRole("heading", { name: "商品管理" })).toBeVisible();
    await expect(
      page.getByRole("link", { name: "E2Eスマートウォッチ" }),
    ).toBeVisible();

    await page.goto("/admin/orders");
    await expect(page.getByRole("heading", { name: /注文管理/ })).toBeVisible();
    await expect(page.getByText(/取得に失敗/)).toHaveCount(0);
  });

  test("顧客のアカウントでは管理画面にログインできず、未ログインで管理画面を開くと管理者ログインへ戻される", async ({
    page,
  }) => {
    await page.goto("/admin/login");
    await page.getByLabel("メールアドレス").fill(CUSTOMER_EMAIL);
    await page.getByLabel("パスワード").fill(PASSWORD);
    await page.getByRole("button", { name: "ログイン" }).click();
    await expect(
      page.getByText("メールアドレスまたはパスワードが正しくありません"),
    ).toBeVisible();

    await page.goto("/admin/products");
    await expect(page).toHaveURL(/\/admin\/login$/);
  });
});
