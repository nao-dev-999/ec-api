import {
  test,
  expect,
  loginAsCustomer,
  addToCartAndOpenCart,
} from "./fixtures";

test.describe("注文", () => {
  test("カートから購入すると注文完了画面が表示され、注文履歴に載り、カートは空になる", async ({
    page,
  }) => {
    await loginAsCustomer(page);
    await addToCartAndOpenCart(page, 1, 2);

    await page.getByRole("button", { name: "購入する" }).click();

    await expect(page).toHaveURL(/\/orders\/\d+$/);
    await expect(
      page.getByRole("heading", { name: "ご注文ありがとうございました" }),
    ).toBeVisible();
    const orderNumber = await page.getByText(/^注文番号: #\d+$/).textContent();
    const row = page.getByRole("row", { name: /ワイヤレスイヤホン/ });
    await expect(row).toContainText("2");
    await expect(row).toContainText("¥25,600");
    await expect(page.getByText("山田 太郎 様")).toBeVisible();

    // 注文履歴に今の注文が出る
    await page.getByRole("link", { name: "注文履歴に戻る" }).click();
    await expect(page).toHaveURL(/\/orders$/);
    const id = orderNumber!.replace("注文番号: ", "");
    await expect(
      page.getByRole("link", { name: new RegExp(`注文番号 ${id}`) }),
    ).toBeVisible();

    // カートは空になり、在庫が減っている
    await page.goto("/cart");
    await expect(page.getByText("カートは空です")).toBeVisible();
    await page.goto("/products/1");
    await expect(page.getByText("在庫: 8")).toBeVisible();
  });

  test("クーポンを確認すると割引後の合計が表示され、注文にも割引が反映される", async ({
    page,
  }) => {
    await loginAsCustomer(page);
    await addToCartAndOpenCart(page, 1, 1);

    await page.getByLabel("クーポンコード（任意）:").fill("E2E-500OFF");
    await page.getByRole("button", { name: "確認" }).click();
    await expect(
      page.getByText("クーポン「E2E-500OFF」適用: -¥500"),
    ).toBeVisible();
    await expect(page.getByText("合計:")).toContainText("¥12,300");

    await page.getByRole("button", { name: "購入する" }).click();

    await expect(page).toHaveURL(/\/orders\/\d+$/);
    await expect(
      page.getByRole("row", { name: /クーポン割引（E2E-500OFF）/ }),
    ).toContainText("-¥500");
    await expect(page.getByRole("row", { name: /^合計/ })).toContainText(
      "¥12,300",
    );
  });

  test("存在しないクーポンはエラーメッセージを表示する", async ({ page }) => {
    await loginAsCustomer(page);
    await addToCartAndOpenCart(page, 1, 1);

    await page.getByLabel("クーポンコード（任意）:").fill("NO-SUCH-CODE");
    await page.getByRole("button", { name: "確認" }).click();

    await expect(page.getByText("クーポンが見つかりません")).toBeVisible();
  });

  test("在庫を超える数量で購入するとエラーになり、カートは残る", async ({
    page,
  }) => {
    await loginAsCustomer(page);
    // スマートウォッチの在庫は 3
    await addToCartAndOpenCart(page, 2, 4);

    await page.getByRole("button", { name: "購入する" }).click();

    await expect(page.getByText("注文の作成に失敗しました")).toBeVisible();
    await expect(page).toHaveURL(/\/cart$/);
    await page.reload();
    await expect(
      page.getByRole("listitem").filter({ hasText: "スマートウォッチ" }),
    ).toBeVisible();
  });

  test("未ログインで注文履歴を開くとログイン画面へ遷移する", async ({
    page,
  }) => {
    await page.goto("/orders");
    await expect(page).toHaveURL(/\/login$/);
  });
});
