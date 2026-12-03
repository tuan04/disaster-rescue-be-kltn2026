# Facebook Collector

API Express dùng Playwright để lấy bài viết từ các group Facebook đã cấu hình.

## Cấu trúc

```
config/groups.json              Danh sách group cần đọc
src/
  server.js                     Khởi động HTTP server
  app.js                        Khởi tạo Express và gắn router
  routes/
    index.js                    Gắn các nhóm route và health check
    facebook.routes.js          Route GET /api/facebook/posts
  controllers/
    facebook.controller.js      Gọi service, trả JSON thành công hoặc lỗi
    health.controller.js        Trả trạng thái hoạt động
  services/
    facebook.service.js         Quản lý browser, context, batch và crawl group
  config/
    facebook.config.js          Giới hạn crawl, selector và đường dẫn dữ liệu
  utils/
    facebook-post.util.js       Trích xuất postId và tạo ID từ nội dung
  login.js                      Đăng nhập thủ công và lưu phiên
test/
  api.test.js                   Kiểm thử HTTP và đóng browser khi có lỗi
```

## Chạy ứng dụng

Tại thư mục facebook-collector:

```powershell
npm run login
npm start
```

Chỉ cần chạy login khi chưa có phiên hoặc phiên không còn dùng được. Đăng nhập
Facebook trong cửa sổ trình duyệt, sau đó nhấn Enter ở terminal để lưu phiên.
Server và login cùng dùng đường dẫn .auth/facebook.json tính từ gốc dự án.

## API

- GET /health: trả { "status": "ok" }.
- GET /api/facebook/posts: trả { "total": 2, "posts": [...] } khi lấy được bài.
- Khi crawl thất bại: HTTP 500 với error = FACEBOOK_COLLECT_FAILED và message.

Luồng xử lý: routes/index.js -> facebook.routes.js -> getPosts() trong
facebook.controller.js -> collectPosts()/collectGroup() trong facebook.service.js.
Service luôn đóng browser trong finally; controller chuyển lỗi thành JSON.

Giữ cấu hình hiện tại: cổng 3000, tối đa 2 bài/group, 30 lần cuộn, 2 group song song,
trình duyệt hiển thị khi crawl. Sửa các hằng số trong src/config/facebook.config.js
để thay đổi giới hạn; sửa config/groups.json để thay danh sách group.

Với bài đọc được thời gian đăng, chỉ lấy bài trong **3 tiếng gần nhất** tại thời
điểm kiểm tra bài. Bài không đọc được thời gian vẫn được lấy. Giới hạn
bài/group trong config được tính sau khi lọc thời gian; collector tiếp tục cuộn khi gặp bài
cũ, vì thứ tự feed không bảo đảm theo thời gian.

- Đọc thời gian từ metadata hoặc nhãn thời gian ở phần đầu bài viết, không lấy
  thời gian trong nội dung hay bình luận. Không đọc được thời gian thì vẫn lấy,
  trả `postedAt: null`, `postedAtEstimated: null`, không dùng giờ cào thay giờ đăng.
- Trả thêm `postedAt` (ISO-8601 UTC) và `postedAtEstimated`. Giá trị estimated
  là true khi suy ra từ nhãn tương đối như `30 phút`, `2 giờ`, `2h`.
- Nhãn tương đối được kiểm tra theo giới hạn bảo thủ: `3 giờ` có thể đã gần
  4 tiếng nên bị bỏ qua; timestamp chính xác đúng 3 tiếng vẫn được nhận.
- Đọc được bài nhưng không bài nào đạt điều kiện sẽ trả thành công với mảng
  rỗng. Lỗi truy cập group hoặc không đọc được nội dung vẫn trả lỗi.
- Mốc 3 tiếng được định nghĩa bởi `MAX_POST_AGE_MS` trong
  `src/utils/facebook-time.util.js`.

## Kiểm thử

```powershell
npm test
```

Các test dùng dữ liệu giả, không gọi Facebook và không cần đăng nhập.
Test DOM dùng Chromium của Playwright (`npx playwright install chromium`).
Có thể đặt `TEST_BROWSER_CHANNEL=msedge` để dùng Edge đã cài khi chạy test.
