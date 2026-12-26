// E2Eテスト用のモックAPIサーバー。
// 商品一覧・詳細は Next.js のサーバーコンポーネントから fetch されるため、
// Playwright の page.route() ではブラウザ外の通信を差し替えられない。
// そこでバックエンド(Spring Boot)の代わりにこのサーバーを立て、
// NEXT_PUBLIC_API_BASE_URL をここへ向けてブラウザ操作のテストを行う。
//
// 状態(商品・カート・注文)はメモリ上に持ち、テストごとに POST /__reset で初期化する。
// 振る舞いはバックエンドの主要な仕様(在庫不足で 409、注文確定でカートを空にする 等)に合わせているが、
// あくまで画面の操作を確かめるための代役であり、API の正しさはバックエンドの統合テストとシステム E2E で確かめる。
import http from "node:http";

const PORT = Number(process.env.MOCK_API_PORT ?? 3101);
const ALLOWED_ORIGIN =
  process.env.MOCK_API_ALLOWED_ORIGIN ?? "http://localhost:3100";

const CUSTOMER = { email: "customer@example.com", password: "password" };
const ADMIN = { email: "admin@example.com", password: "password" };

const CUSTOMER_COOKIE = "e2e_customer_session";
const ADMIN_COOKIE = "e2e_admin_session";

const INITIAL_PRODUCTS = [
  {
    id: 1,
    name: "ワイヤレスイヤホン",
    description: "ノイズキャンセリング対応のワイヤレスイヤホン",
    price: 12800,
    stock: 10,
    imageUrl: null,
  },
  {
    id: 2,
    name: "スマートウォッチ",
    description: "心拍数・睡眠を計測できるスマートウォッチ",
    price: 24800,
    stock: 3,
    imageUrl: null,
  },
];

const SHIPPING_ADDRESS = {
  id: 1,
  recipientName: "山田 太郎",
  postalCode: "1000001",
  prefecture: "東京都",
  city: "千代田区",
  addressLine1: "千代田1-1",
  addressLine2: null,
  phoneNumber: "0312345678",
  isDefault: true,
  version: 0,
};

const COUPONS = [{ code: "E2E-500OFF", discountAmount: 500 }];

let products;
let cart;
let orders;
function reset() {
  products = structuredClone(INITIAL_PRODUCTS);
  cart = new Map(); // productId -> { quantity, version }
  orders = [];
}
reset();

function cartItemResponse(productId) {
  const product = products.find((p) => p.id === productId);
  const { quantity, version } = cart.get(productId);
  return {
    id: productId,
    productId,
    productName: product.name,
    unitPrice: product.price,
    quantity,
    subtotal: product.price * quantity,
    version,
  };
}

function parseCookies(req) {
  return Object.fromEntries(
    (req.headers.cookie ?? "")
      .split(";")
      .map((c) => c.trim().split("="))
      .filter(([k]) => k),
  );
}

async function readJson(req) {
  let body = "";
  for await (const chunk of req) body += chunk;
  return body ? JSON.parse(body) : {};
}

function send(res, status, body, headers = {}) {
  res.writeHead(status, {
    ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
    ...headers,
  });
  res.end(body !== undefined ? JSON.stringify(body) : undefined);
}

const unauthorized = (res) =>
  send(res, 401, { code: "UNAUTHORIZED", message: "Unauthorized" });
const notFound = (res) =>
  send(res, 404, { code: "NOT_FOUND", message: "Not found" });

const now = () => new Date().toISOString();

// バックエンドの PageResponse と同じ形（商品一覧 API は配列ではなくこの形で返す）
function pageOf(list, url) {
  const page = Math.max(0, Number(url.searchParams.get("page") ?? 0));
  const size = Math.min(
    100,
    Math.max(1, Number(url.searchParams.get("size") ?? 20)),
  );
  return {
    content: list.slice(page * size, (page + 1) * size),
    page,
    size,
    totalElements: list.length,
    totalPages: Math.ceil(list.length / size),
  };
}

function adminProductResponse(product) {
  return {
    ...product,
    createdAt: product.createdAt ?? "2026-01-01T00:00:00Z",
    updatedAt: product.updatedAt ?? "2026-01-01T00:00:00Z",
    version: product.version ?? 0,
  };
}

// バックエンドの OrderService.create と同じ順で検証する: 在庫 → クーポン → 確定(在庫を減らしカートを空に)
function createOrder({ items, couponCode, shippingAddressId }) {
  if (shippingAddressId !== SHIPPING_ADDRESS.id) return [404, null];
  for (const { productId, quantity } of items) {
    const product = products.find((p) => p.id === productId);
    if (!product) return [404, null];
    if (product.stock < quantity) {
      return [
        409,
        {
          code: "INSUFFICIENT_STOCK",
          message: `在庫が不足しています: ${product.name}`,
        },
      ];
    }
  }
  let discountAmount = 0;
  if (couponCode) {
    const coupon = COUPONS.find((c) => c.code === couponCode);
    if (!coupon)
      return [404, { code: "COUPON_NOT_FOUND", message: "Coupon not found" }];
    discountAmount = coupon.discountAmount;
  }
  const orderItems = items.map(({ productId, quantity }) => {
    const product = products.find((p) => p.id === productId);
    product.stock -= quantity;
    return {
      productId,
      productName: product.name,
      quantity,
      unitPrice: product.price,
      subtotal: product.price * quantity,
    };
  });
  const subtotal = orderItems.reduce((sum, i) => sum + i.subtotal, 0);
  const order = {
    id: orders.length + 1,
    customerId: 1,
    status: "PENDING",
    totalAmount: subtotal - discountAmount,
    discountAmount,
    couponCode: couponCode ?? null,
    items: orderItems,
    orderedAt: now(),
    updatedAt: now(),
    version: 0,
    shippingRecipientName: SHIPPING_ADDRESS.recipientName,
    shippingPostalCode: SHIPPING_ADDRESS.postalCode,
    shippingPrefecture: SHIPPING_ADDRESS.prefecture,
    shippingCity: SHIPPING_ADDRESS.city,
    shippingAddressLine1: SHIPPING_ADDRESS.addressLine1,
    shippingAddressLine2: SHIPPING_ADDRESS.addressLine2,
    shippingPhoneNumber: SHIPPING_ADDRESS.phoneNumber,
  };
  orders.push(order);
  cart.clear();
  return [201, order];
}

async function handle(req, res) {
  const url = new URL(req.url, `http://localhost:${PORT}`);
  const path = url.pathname;
  const method = req.method;
  const cookies = parseCookies(req);
  const isCustomer = cookies[CUSTOMER_COOKIE] === "1";
  const isAdmin = cookies[ADMIN_COOKIE] === "1";

  if (method === "POST" && path === "/__reset") {
    reset();
    return send(res, 204);
  }

  // --- 顧客認証 ---
  if (method === "POST" && path === "/api/customer/auth/login") {
    const { email, password } = await readJson(req);
    if (email === CUSTOMER.email && password === CUSTOMER.password) {
      return send(
        res,
        200,
        { message: "ok" },
        {
          "Set-Cookie": `${CUSTOMER_COOKIE}=1; Path=/; HttpOnly; SameSite=Lax`,
        },
      );
    }
    return send(res, 401, {
      code: "AUTHENTICATION_FAILED",
      message: "Authentication failed",
    });
  }
  if (method === "POST" && path === "/api/customer/auth/logout") {
    return send(res, 204, undefined, {
      "Set-Cookie": `${CUSTOMER_COOKIE}=; Path=/; Max-Age=0`,
    });
  }
  if (method === "GET" && path === "/api/customer/me") {
    if (!isCustomer) return unauthorized(res);
    return send(res, 200, {
      id: 1,
      email: CUSTOMER.email,
      lastName: "山田",
      firstName: "太郎",
      version: 0,
    });
  }

  // --- 管理者認証 ---
  if (method === "POST" && path === "/api/auth/login") {
    const { email, password } = await readJson(req);
    if (email === ADMIN.email && password === ADMIN.password) {
      return send(
        res,
        200,
        { message: "ok" },
        {
          "Set-Cookie": `${ADMIN_COOKIE}=1; Path=/; HttpOnly; SameSite=Lax`,
        },
      );
    }
    return send(res, 401, {
      code: "AUTHENTICATION_FAILED",
      message: "Authentication failed",
    });
  }
  if (method === "POST" && path === "/api/auth/logout") {
    return send(res, 204, undefined, {
      "Set-Cookie": `${ADMIN_COOKIE}=; Path=/; Max-Age=0`,
    });
  }

  // --- 商品(未ログインでも閲覧可) ---
  if (method === "GET" && path === "/api/customer/products") {
    return send(res, 200, pageOf(products, url));
  }
  let m = path.match(/^\/api\/customer\/products\/(\d+)$/);
  if (method === "GET" && m) {
    const product = products.find((p) => p.id === Number(m[1]));
    if (!product) return notFound(res);
    return send(res, 200, product);
  }
  m = path.match(/^\/api\/customer\/products\/(\d+)\/reviews$/);
  if (method === "GET" && m) {
    return send(res, 200, {
      reviews: {
        content: [],
        page: 0,
        size: 10,
        totalElements: 0,
        totalPages: 0,
      },
      summary: { averageRating: 0, reviewCount: 0 },
    });
  }
  m = path.match(/^\/api\/customer\/wishlist\/items\/(\d+)$/);
  if (method === "GET" && m) {
    if (!isCustomer) return unauthorized(res);
    return send(res, 404, { code: "NOT_FOUND", message: "Not found" });
  }

  // --- 管理画面(従業員ログイン必須) ---
  if (path.startsWith("/api/admin/")) {
    if (!isAdmin) return unauthorized(res);
    if (method === "GET" && path === "/api/admin/categories") {
      return send(res, 200, []);
    }
    if (method === "GET" && path === "/api/admin/products") {
      return send(res, 200, pageOf(products.map(adminProductResponse), url));
    }
    if (method === "POST" && path === "/api/admin/products") {
      const body = await readJson(req);
      const product = {
        id: Math.max(0, ...products.map((p) => p.id)) + 1,
        name: body.name,
        description: body.description ?? null,
        price: body.price,
        stock: body.stock,
        imageUrl: body.imageUrl ?? null,
        createdAt: now(),
        updatedAt: now(),
        version: 0,
      };
      products.push(product);
      return send(res, 201, adminProductResponse(product));
    }
    m = path.match(/^\/api\/admin\/products\/(\d+)\/categories$/);
    if (method === "GET" && m) return send(res, 200, []);
    m = path.match(/^\/api\/admin\/products\/(\d+)$/);
    if (m) {
      const product = products.find((p) => p.id === Number(m[1]));
      if (!product) return notFound(res);
      if (method === "GET")
        return send(res, 200, adminProductResponse(product));
      if (method === "PUT") {
        const body = await readJson(req);
        if (body.version !== (product.version ?? 0)) {
          return send(res, 409, {
            code: "OPTIMISTIC_LOCK_CONFLICT",
            message: "Conflict",
          });
        }
        Object.assign(product, {
          name: body.name ?? product.name,
          description: body.description ?? product.description,
          price: body.price ?? product.price,
          stock: body.stock ?? product.stock,
          imageUrl: body.imageUrl ?? product.imageUrl,
          updatedAt: now(),
          version: (product.version ?? 0) + 1,
        });
        return send(res, 200, adminProductResponse(product));
      }
      if (method === "DELETE") {
        products = products.filter((p) => p.id !== product.id);
        return send(res, 204);
      }
    }
    return notFound(res);
  }

  // --- 注文(顧客ログイン必須) ---
  if (path === "/api/orders" || path.startsWith("/api/orders/")) {
    if (!isCustomer) return unauthorized(res);
    if (method === "POST" && path === "/api/orders") {
      const [status, body] = createOrder(await readJson(req));
      return body ? send(res, status, body) : notFound(res);
    }
    if (method === "GET" && path === "/api/orders") {
      return send(res, 200, pageOf([...orders].reverse(), url));
    }
    m = path.match(/^\/api\/orders\/(\d+)$/);
    if (method === "GET" && m) {
      const order = orders.find((o) => o.id === Number(m[1]));
      return order ? send(res, 200, order) : notFound(res);
    }
    return notFound(res);
  }

  // --- ここから先はログイン必須 ---
  if (path.startsWith("/api/customer/") && !isCustomer)
    return unauthorized(res);

  if (method === "GET" && path === "/api/customer/cart") {
    return send(res, 200, [...cart.keys()].map(cartItemResponse));
  }
  if (method === "POST" && path === "/api/customer/cart/items") {
    const { productId, quantity } = await readJson(req);
    const current = cart.get(productId);
    cart.set(productId, {
      quantity: (current?.quantity ?? 0) + quantity,
      version: (current?.version ?? -1) + 1,
    });
    return send(res, 200, cartItemResponse(productId));
  }
  m = path.match(/^\/api\/customer\/cart\/items\/(\d+)$/);
  if (m) {
    const productId = Number(m[1]);
    if (!cart.has(productId))
      return send(res, 404, { code: "NOT_FOUND", message: "Not found" });
    if (method === "PATCH") {
      const { quantity } = await readJson(req);
      const current = cart.get(productId);
      cart.set(productId, { quantity, version: current.version + 1 });
      return send(res, 200, cartItemResponse(productId));
    }
    if (method === "DELETE") {
      cart.delete(productId);
      return send(res, 204);
    }
  }
  if (method === "GET" && path === "/api/customer/shipping-addresses") {
    return send(res, 200, [SHIPPING_ADDRESS]);
  }
  m = path.match(/^\/api\/customer\/coupons\/([^/]+)\/preview$/);
  if (method === "GET" && m) {
    const coupon = COUPONS.find((c) => c.code === decodeURIComponent(m[1]));
    if (!coupon)
      return send(res, 404, {
        code: "COUPON_NOT_FOUND",
        message: "Coupon not found",
      });
    return send(res, 200, coupon);
  }

  return send(res, 404, {
    code: "NOT_FOUND",
    message: `No mock for ${method} ${path}`,
  });
}

const server = http.createServer((req, res) => {
  res.setHeader("Access-Control-Allow-Origin", ALLOWED_ORIGIN);
  res.setHeader("Access-Control-Allow-Credentials", "true");
  res.setHeader(
    "Access-Control-Allow-Methods",
    "GET,POST,PATCH,PUT,DELETE,OPTIONS",
  );
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");
  if (req.method === "OPTIONS") {
    res.writeHead(204);
    return res.end();
  }
  handle(req, res).catch((err) => {
    console.error(err);
    send(res, 500, { code: "INTERNAL_ERROR", message: String(err) });
  });
});

server.listen(PORT, () => {
  console.log(`mock api listening on http://localhost:${PORT}`);
});
