import Link from "next/link";
import type { Metadata } from "next";
import { getProducts } from "@/lib/api/products";

export const dynamic = "force-dynamic";

export const metadata: Metadata = {
  title: "商品一覧",
};

const PAGE_SIZE = 20;

function parsePage(value: string | undefined): number {
  const n = Number(value);
  return Number.isInteger(n) && n >= 1 ? n : 1;
}

export default async function ProductsPage({
  searchParams,
}: {
  searchParams: Promise<{ page?: string }>;
}) {
  // URL の page は 1 始まり、API の page は 0 始まり
  const page = parsePage((await searchParams).page);
  const result = await getProducts({ page: page - 1, size: PAGE_SIZE });
  const products = result.content;
  const totalPages = Math.max(1, result.totalPages);

  return (
    <main>
      <h1>商品一覧</h1>
      <ul>
        {products.map((product) => (
          <li key={product.id}>
            <Link
              href={`/products/${product.id}`}
              style={{
                display: "flex",
                alignItems: "center",
                gap: 12,
                flex: 1,
              }}
            >
              {product.imageUrl && (
                // eslint-disable-next-line @next/next/no-img-element
                <img
                  src={product.imageUrl}
                  alt=""
                  style={{
                    width: 48,
                    height: 48,
                    objectFit: "cover",
                    borderRadius: 6,
                    flexShrink: 0,
                  }}
                />
              )}
              <span style={{ display: "block", fontWeight: 600 }}>
                {product.name}
              </span>
            </Link>
            <span className="badge">在庫: {product.stock}</span>
            <span className="price price-lg">¥{product.price}</span>
          </li>
        ))}
      </ul>
      {products.length === 0 && <p>商品がありません</p>}
      {totalPages > 1 && (
        <nav
          aria-label="ページ送り"
          style={{
            display: "flex",
            justifyContent: "center",
            alignItems: "center",
            gap: 16,
            marginTop: 20,
          }}
        >
          {page > 1 ? (
            <Link href={`/products?page=${page - 1}`}>前へ</Link>
          ) : (
            <span aria-disabled="true">前へ</span>
          )}
          <span>
            {page} / {totalPages}
          </span>
          {page < totalPages ? (
            <Link href={`/products?page=${page + 1}`}>次へ</Link>
          ) : (
            <span aria-disabled="true">次へ</span>
          )}
        </nav>
      )}
    </main>
  );
}
