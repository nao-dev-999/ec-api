import { test, expect } from "@playwright/test";
import { loginAsCustomer } from "./helpers";

// 顧客の主要導線: ログイン → 商品を探す → カート → クーポン → 注文確定 → 注文履歴。
// セッションは本物の SESSION クッキー（Redis）、在庫・クーポンの更新は本物の DB トランザクションで動く。
test("顧客がクーポンを使って注文し、注文履歴で確認できる", async ({ page }) => {
  await loginAsCustomer(page);

  await page.getByRole("link", { name: "E2Eワイヤレスイヤホン" }).click();
  await expect(page.getByText("在庫: 10")).toBeVisible();
  await page.getByLabel("数量:").fill("2");
  await page.getByRole("button", { name: "カートに追加" }).click();
  await expect(page.getByText("カートに追加しました")).toBeVisible();

  await page
    .getByRole("navigation")
    .getByRole("link", { name: "カート" })
    .click();
  await expect(page.getByText("合計:")).toContainText("¥25600");
  await page.getByLabel("クーポンコード（任意）:").fill("E2E-500OFF");
  await page.getByRole("button", { name: "確認" }).click();
  await expect(
    page.getByText("クーポン「E2E-500OFF」適用: -¥500"),
  ).toBeVisible();

  await page.getByRole("button", { name: "購入する" }).click();

  await expect(page).toHaveURL(/\/orders\/\d+$/);
  await expect(
    page.getByRole("heading", { name: "ご注文ありがとうございました" }),
  ).toBeVisible();
  await expect(page.getByRole("row", { name: /^合計/ })).toContainText(
    "¥25,100",
  );
  await expect(page.getByText("山田 太郎 様")).toBeVisible();
  const orderId = page.url().match(/(\d+)$/)![1];

  await page.getByRole("link", { name: "注文履歴に戻る" }).click();
  await expect(
    page.getByRole("link", { name: new RegExp(`注文番号 #${orderId}`) }),
  ).toBeVisible();

  await page.goto("/cart");
  await expect(page.getByText("カートは空です")).toBeVisible();

  // 注文が DB に残っていることを、注文詳細の再取得で確かめる
  await page.goto(`/orders/${orderId}`);
  await expect(
    page.getByRole("row", { name: /E2Eワイヤレスイヤホン/ }),
  ).toContainText("2");
});
