# Deploy miễn phí: Render + Neon

Một Docker image duy nhất ([Dockerfile](../Dockerfile)): React được build rồi do Spring Boot phục vụ, **cùng địa chỉ với `/api`**. Nhờ vậy không cần CORS, và cookie đăng nhập dùng `SameSite=Lax`.

| Thành phần | Dịch vụ | Gói free |
|---|---|---|
| Web (frontend + API) | [Render](https://render.com) Web Service, Docker | 512 MB RAM. **Tự ngủ sau 15 phút không có truy cập**, lần mở đầu tiên sau đó mất khoảng 1 phút để khởi động |
| PostgreSQL | [Neon](https://neon.tech) | 0.5 GB lưu trữ, không hết hạn. **Compute tính theo giờ chạy: 100 CU-giờ/tháng** (xem mục "Giữ Neon trong hạn mức") |

## 1. Tạo database trên Neon
1. Đăng nhập neon.tech bằng GitHub → **Create project**, chọn region **Singapore** (gần Render Singapore).
2. Bấm **Connect**, lấy các thông tin: host (`ep-…aws.neon.tech`), database (`neondb`), user, password.
3. Ghép thành `DB_URL`: `jdbc:postgresql://<host>/neondb?sslmode=require`

## 2. Tạo web service trên Render
1. Đăng nhập render.com bằng GitHub → **New → Blueprint** → chọn repo `ecommerce-web`. Render sẽ đọc file [render.yaml](../render.yaml).
2. Điền các biến Render hỏi:
   - `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`: lấy từ Neon.
   - `FRONTEND_URL`: địa chỉ của chính service, ví dụ `https://hat-lanh.onrender.com`. Nếu chưa biết, điền tạm, deploy xong sửa lại cho đúng rồi bấm **Manual Deploy**.
   - `RESEND_API_KEY`, `GOOGLE_CLIENT_ID`: để trống cũng được. `GOOGLE_CLIENT_ID` (OAuth client loại Web application,
     origin `https://<tên miền>`) bật nút Google cho cả frontend: không có biến `VITE_` riêng, không cần Client Secret.
   - `SITE_URL`: địa chỉ công khai dùng cho canonical, Open Graph, robots.txt và sitemap. Để trống thì lấy
     `FRONTEND_URL`. Khi chuyển sang tên miền riêng chỉ cần đổi biến này (và `FRONTEND_URL`).
   - `BUSINESS_OWNER_NAME`, `BUSINESS_ADDRESS`, `BUSINESS_REGISTRATION_NUMBER`, `BUSINESS_HOTLINE`, `BUSINESS_EMAIL`,
     `BUSINESS_MOIT_URL` (link thông báo Bộ Công Thương, phải bắt đầu bằng `https://`): hiện ở footer và trang
     `/lien-he`. Trường nào trống thì bị ẩn.
3. **Apply.** Lần build đầu mất khoảng 5–10 phút. Flyway tự tạo bảng và 13 sản phẩm mẫu trên Neon.

`JWT_SECRET` do Render tự sinh ngẫu nhiên, không nằm trong git.

Render kiểm tra sức khoẻ service qua `GET /api/health` (public, trả chữ `ok`, **không truy vấn database**). Không có
endpoint actuator nào được mở ra ngoài.

## 3. Giữ Neon trong hạn mức (gói free)
Neon tính compute theo **số giờ compute chạy** (100 CU-giờ/tháng), và chỉ tự tắt compute sau vài phút không còn
kết nối nào. Một compute chạy 24/7 tiêu khoảng 180 CU-giờ/tháng ở mức 0.25 CU, nên sẽ hết hạn mức giữa tháng. Vì vậy
ứng dụng chỉ chạm database khi có người dùng thật:

- **Giữ Render thức bằng UptimeRobot** (monitor HTTP, 5 phút một lần) ping đúng
  `https://<tên miền>/api/health`. Endpoint này không truy vấn database. **Không ping trang chủ, `/api/products`,
  `/sitemap.xml` hay trang sản phẩm**: các trang đó đọc database và sẽ giữ Neon thức suốt ngày.
- **Tự huỷ đơn PENDING quá hạn đang TẮT** (`app.orders.expiry-sweep-enabled=false`): trước đây chạy 15 phút một lần,
  đủ để Neon không bao giờ tắt. Chủ shop tự xác nhận hoặc huỷ đơn và quản lý kho trong trang admin. Giới hạn 10 đơn
  chờ trên mỗi số điện thoại vẫn giữ nguyên.
  - Bật lại: trên Render đặt biến `APP_ORDERS_EXPIRY_SWEEP_ENABLED=true` rồi deploy lại. Đơn chờ quá 7 ngày
    (`app.orders.pending-expiry=PT168H`) sẽ bị huỷ và trả lại hàng giữ chỗ; tác vụ chạy 15 phút một lần
    (`app.orders.expiry-sweep-ms`), nên khi bật thì Neon sẽ lại chạy gần như liên tục.
- **Không giữ kết nối thừa:** HikariCP `minimum-idle=0`, `idle-timeout=60000`, `keepalive-time=0`, tối đa 5 kết nối
  (`DB_POOL_SIZE`). Không có request thì sau khoảng 1–2 phút không còn kết nối nào, Neon tắt compute sau thời gian
  chờ của nó (mặc định 5 phút). Request đầu tiên sau đó chậm thêm khoảng 1 giây để Neon khởi động lại.
- **Trang admin** hỏi đơn mới 2 phút một lần, chỉ khi tab đang hiện và có người thao tác trong 10 phút gần nhất; để
  trang admin mở qua đêm thì không còn truy vấn nào.
- **Tác vụ định kỳ còn lại** chạy mỗi ngày một lần lúc ít người dùng (giờ Việt Nam): xoá log đăng nhập cũ và tài khoản
  không hoạt động (03:30, `app.retention.cron`), xoá link xem trước bài viết hết hạn (04:15, `cms.preview.cleanup-cron`).
  Mỗi lần đánh thức Neon khoảng 5 phút.

### SEO và file tĩnh
- Địa chỉ riêng của Render (`*.onrender.com`) chuyển hẳn về `SITE_URL`, giữ nguyên đường dẫn và query
  (`CanonicalHostFilter`: 301 cho GET/HEAD, 308 cho các method khác), để Google chỉ thấy một site. Trừ
  `/api/health`, vì health check của Render và UptimeRobot có thể gọi qua địa chỉ đó. Không làm gì nếu chính
  `SITE_URL` là địa chỉ onrender.
- `/robots.txt` và `/sitemap.xml` (trang chủ, `/san-pham`, các danh mục `/danh-muc/{slug}`, mọi sản phẩm đang bán,
  các trang chính sách) được sinh từ database; sitemap cache 1 giờ.
- Mỗi trang HTML được server chèn sẵn title, description, canonical, Open Graph và JSON-LD (sản phẩm), nên
  công cụ tìm kiếm và link preview không cần chạy JavaScript. Đường dẫn không tồn tại, sản phẩm ẩn → mã 404 thật.
- Trang sản phẩm, danh mục, `/san-pham` và blog còn có **nội dung thật trong `#root`** (tên, ảnh, giá, mô tả, xuất xứ,
  khối lượng; danh sách link tới từng sản phẩm), đọc được bằng `curl`. React thay khối này khi chạy, bắt đầu từ cùng
  dữ liệu (`initial-data`) nên không nháy. Các trang này được giữ trong bộ nhớ 15 phút (`app.public-pages.ttl`) và
  xoá ngay khi admin sửa sản phẩm, danh mục, khuyến mại hoặc blog; bot đọc lại trang không đánh thức Neon.
- `robots.txt` cho phép các API công khai mà trang cần để render (`/api/products`, `/api/categories`, `/api/site`,
  `/api/blog`, `/api/content/pages|menu|fragments`), vẫn chặn `/api/auth`, `/api/cart`, `/api/orders`, `/api/admin`,
  `/api/author`, bản xem trước CMS và các API khác.
- Bundle trong `/assets` có hash trong tên, cache 1 năm; được nén sẵn brotli/gzip lúc build. HTML không cache.
- **Cloudflare Web Analytics** (đếm lượt xem, không cookie): beacon được Vite chèn vào `index.html` lúc build
  (`frontend/src/lib/cfAnalytics.ts`, token `VITE_CF_ANALYTICS_TOKEN`; không đặt = token của shop, để trống = không
  chèn), không có khi `npm run dev`. `"spa": true` nên đổi trang trong React cũng được đếm. Server bỏ beacon khỏi
  `/admin`, `/author`, `/tai-khoan`, `/dat-hang-thanh-cong/…` và các link bí mật (`HtmlPages.renderPrivate`).
  **Mã đơn không bao giờ tới Cloudflare:** đi từ trang có beacon vào trang đơn (`/don-hang/{code}`,
  `/tai-khoan/don-hang/{code}`, `/dat-hang-thanh-cong/{code}`) hay `/admin`, `/author` thì route loader
  `leaveAnalytics` tải hẳn trang mới trước khi React Router đổi URL, nên beacon không thấy địa chỉ đó (banner "Đặt hàng
  thành công" chuyển qua `sessionStorage`, `useJustPlaced`). `/tai-khoan` và `/dat-hang-thanh-cong` trả
  `Referrer-Policy: strict-origin`, `/don-hang` trả `no-referrer`, nên referrer của trang kế tiếp cũng không chứa mã.
  Beacon không gửi query string (token `?t=`). Các trang `/tai-khoan` khác mở bằng link trong app vẫn được đếm. Nếu bật "Automatic setup" của Web Analytics trong Cloudflare thì sẽ đếm hai lần:
  để chế độ cài thủ công (JS snippet).
- Header bảo mật: Content-Security-Policy (cho phép Google Fonts, Cloudinary, Turnstile, Google Sign-In, beacon của
  Cloudflare Web Analytics),
  `frame-ancestors 'none'`, `X-Content-Type-Options`, `Referrer-Policy`. Thêm dịch vụ bên ngoài mới (ví dụ Google
  Analytics) thì phải bổ sung vào `CONTENT_SECURITY_POLICY` trong `SecurityConfig`.

## Trước khi có khách thật
- **Turnstile đang dùng test key của Cloudflare (luôn pass), tức là chưa chống bot thật.** Tạo widget trên Cloudflare cho domain của bạn, rồi đặt `TURNSTILE_SECRET_KEY` (biến runtime) và `VITE_TURNSTILE_SITE_KEY` (biến build) trên Render.
- **Chưa có `RESEND_API_KEY`:** link đặt lại mật khẩu chỉ được ghi vào log của Render.
- **Các trang chính sách** (`/chinh-sach-doi-tra`, `/chinh-sach-van-chuyen`, `/dieu-khoan-giao-dich`,
  `/lien-he`) đã có nội dung chính thức (`frontend/src/pages/PolicyPages.tsx`, thông tin liên hệ trong
  `frontend/src/lib/shopContact.ts`). Còn thiếu tên chủ sở hữu và mã số thuế/ĐKKD: khi có thì đặt
  `BUSINESS_OWNER_NAME`, `BUSINESS_REGISTRATION_NUMBER` (hiện ở chân trang).
- Gói free tự ngủ khi không có truy cập. Muốn chạy liên tục thì nâng cấp gói (Starter khoảng 7 USD/tháng).

## Chạy image trên máy
```bash
docker build -t hat-lanh .
docker run -p 8090:8080 --env-file backend/.env \
  -e DB_URL=jdbc:postgresql://host.docker.internal:5432/nutshop -e FRONTEND_URL=http://localhost:8090 hat-lanh
```
