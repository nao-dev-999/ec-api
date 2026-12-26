import { apiFetch } from "./client";
import type { components } from "./schema.d.ts";
import type { Page } from "./page";

/**
 * NOTE: imageUrl はバックエンドに追加済みだが、schema.d.ts はまだ再生成前のため
 * 交差型で補っている。`npm run generate:api-types` 実行後は生成された型に
 * 直接含まれるはずなので、この交差型は不要になる（形は同一）。
 */
export type AdminProduct = components["schemas"]["AdminProductResponse"] & {
  imageUrl?: string | null;
};
export type CreateProductRequest =
  components["schemas"]["CreateProductRequest"] & {
    imageUrl?: string | null;
  };
export type UpdateProductRequest =
  components["schemas"]["UpdateProductRequest"] & {
    imageUrl?: string | null;
  };

/** バックエンドが1ページに返す最大件数（AdminProductController の MAX_PAGE_SIZE） */
const ADMIN_PRODUCTS_PAGE_SIZE = 100;

export function getAdminProductsPage(
  page = 0,
  size = ADMIN_PRODUCTS_PAGE_SIZE,
): Promise<Page<AdminProduct>> {
  return apiFetch<Page<AdminProduct>>(
    `/api/admin/products?page=${page}&size=${size}`,
  );
}

/**
 * 全商品を取得する。API はページ形式なので、最後のページまで順に取得してつなげる。
 * 管理画面の商品一覧は検索・並び替えを画面側で行うため、全件が必要。
 */
export async function getAdminProducts(): Promise<AdminProduct[]> {
  const first = await getAdminProductsPage(0);
  const rest = await Promise.all(
    Array.from({ length: Math.max(0, first.totalPages - 1) }, (_, i) =>
      getAdminProductsPage(i + 1),
    ),
  );
  return [first, ...rest].flatMap((p) => p.content);
}

export function getAdminProduct(id: number): Promise<AdminProduct> {
  return apiFetch<AdminProduct>(`/api/admin/products/${id}`);
}

export function createAdminProduct(
  req: CreateProductRequest,
): Promise<AdminProduct> {
  return apiFetch<AdminProduct>("/api/admin/products", {
    method: "POST",
    body: JSON.stringify(req),
  });
}

export function updateAdminProduct(
  id: number,
  req: UpdateProductRequest,
): Promise<AdminProduct> {
  return apiFetch<AdminProduct>(`/api/admin/products/${id}`, {
    method: "PUT",
    body: JSON.stringify(req),
  });
}

export function deleteAdminProduct(id: number): Promise<void> {
  return apiFetch<void>(`/api/admin/products/${id}`, { method: "DELETE" });
}

export function getLowStockProducts(threshold = 10): Promise<AdminProduct[]> {
  return apiFetch<AdminProduct[]>(
    `/api/admin/products/low-stock?threshold=${threshold}`,
  );
}
