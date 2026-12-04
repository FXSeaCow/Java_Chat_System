# Xác thực TCP và trạng thái bạn bè online

Tài liệu này mô tả luồng trạng thái hiện tại giữa `server` và `user-client`.

## Đăng nhập và trạng thái ban đầu

1. Client đăng nhập qua `POST /api/auth/login`.
2. Server tạo phiên đăng nhập, ghi nhận người dùng online và trả `token`, `userId`
   cùng `onlineFriendIds`.
3. `LiveApiClient` lưu danh sách bạn bè online trong phản hồi đăng nhập.
   `UserClientApp` chuyển danh sách này cho `MainFrame.setOnlineUserIds(...)` khi mở
   giao diện để danh sách có trạng thái ban đầu ngay lập tức.
4. Snapshot tiếp theo cũng có `onlineFriendIds`; `FriendListResponse` mang danh sách
   này tới `MainFrame.setFriendList(...)` để đồng bộ lại cùng dữ liệu bạn bè.

`onlineFriendIds` chỉ gồm các ID có quan hệ bạn bè `ACCEPTED` với người đăng nhập
và đang online theo `PresenceTracker`.

## Xác thực và heartbeat TCP

- Client mở kết nối TCP rồi gửi `SYSTEM_HELLO_REQUEST` kèm token phiên.
- Server kiểm tra token với kho phiên đăng nhập. Token hợp lệ nhận
  `SYSTEM_HELLO_RESPONSE` có `authenticated: true`; HELLO không xác thực được sẽ bị
  từ chối và kết nối đóng.
- Client chỉ nhận event sau khi response có đúng phiên bản protocol, đúng
  `requestId`, đúng loại message và xác nhận đã xác thực.
- Client gửi `SYSTEM_PING` khi kết nối rảnh. Hoạt động TCP và các request API xác
  thực cập nhật thời điểm hoạt động của token.
- `PresenceTracker` gộp nhiều token của cùng một người dùng thành một trạng thái.
  Phiên không hoạt động trong 45 giây bị hết hạn; server quét định kỳ mỗi 15 giây.

## Đẩy online/offline

Khi trạng thái tổng hợp của một người dùng đổi:

- Server tìm các bạn bè có quan hệ `ACCEPTED` và hiện đang online.
- `TcpServer.publishPresence(...)` gửi `USER_PRESENCE_CHANGED_EVENT` tới các kết
  nối TCP đã xác thực của những người nhận đó.
- `PresenceSocketClient` đọc event và `UserClientApp` gọi
  `MainFrame.applyPresence(...)` trên Swing event dispatch thread.
- Đăng xuất hoặc ngắt kết nối TCP loại bỏ phiên presence. Nếu không còn phiên nào
  khác của người dùng, server phát trạng thái offline.

Client cũng gọi `GET /api/presence` mỗi 15 giây để khôi phục trạng thái nếu bỏ lỡ
event. Khi nhận snapshot mới, UI giữ nguyên thời điểm online của những người vẫn
online và chỉ đặt thời điểm mới cho người vừa online.

## Phạm vi và kiểm chứng

HTTP API hiện giới hạn ở loopback theo cấu hình server. Các bước trên mô tả luồng
trong code; tích hợp với PostgreSQL thật và nhiều client desktop cần được kiểm tra
trong môi trường chạy của dự án.
