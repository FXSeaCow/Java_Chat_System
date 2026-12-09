# Giao tiếp và chat

## HTTP và TCP

Ứng dụng desktop dùng HTTP API cho nghiệp vụ chat, bạn bè và nhóm. Khi gửi
tin nhắn ở chế độ thật, client POST `/api/messages`; server chèn vào
`public.messages`, commit rồi phát event tới các thành viên hội thoại. Bản
snapshot lấy tin nhắn từ bảng này.

Người dùng offline nhận lại tin qua snapshot khi đăng nhập. Sau mỗi lần TCP
kết nối hoặc kết nối lại thành công, client tải snapshot lần nữa trước khi xử
lý event đang chờ trên socket. Tin từ snapshot và event được hợp nhất theo
`message.id` để không bỏ sót hoặc hiển thị trùng; danh sách hội thoại và số tin
chưa đọc được cập nhật cùng lúc.

Snapshot trả tối đa 30 tin gần nhất cho mỗi hội thoại, cùng tổng số tin và số
chưa đọc. Nút **Tải tin nhắn cũ** gọi `GET /api/messages/history` với
`conversationId`, `beforeId` (ID tin cũ nhất đang có) và `limit`. Server cho
phép tối đa 100 tin mỗi trang, sắp xếp bằng `(created_at, id)` để các tin cùng
thời điểm không bị lặp giữa hai trang. Client giữ vị trí cuộn khi thêm trang cũ.

Server cũng lắng nghe TCP tại `127.0.0.1:9090` theo mặc định, cấu hình bằng
`server.tcp.port` hoặc `JAVA_CHAT_TCP_PORT`. Mỗi frame gồm 4 byte độ dài
big-endian và JSON UTF-8 theo [giao thức](../docs/protocol/json-message-types.md).
TCP listener xử lý `SYSTEM_HELLO_REQUEST`, `AUTH_LOGIN_REQUEST`,
`AUTH_LOGOUT_REQUEST` và `SYSTEM_PING`; các request khác nhận `ERROR_RESPONSE`.
`AUTH_LOGIN_REQUEST` dùng `payload.login` và `payload.password` để lấy token.
Kết nối mới có thể gửi token trong `authToken` của `SYSTEM_HELLO_REQUEST`.
Request được bảo vệ cần phiên xác thực; server kiểm tra token với cơ sở dữ liệu
sau mỗi request, kể cả sau logout hoặc hết hạn.

## Presence

Đăng nhập thật trả `onlineFriendIds` cùng token. Snapshot xác thực cũng chứa
danh sách này; client gọi `GET /api/presence` mỗi 15 giây để đồng bộ. Presence
theo dõi hoạt động gần đây theo phiên: offline sau 45 giây không hoạt động
hoặc ngay sau logout.

Client desktop giữ kết nối TCP để nhận `USER_PRESENCE_CHANGED_EVENT` khi bạn
bè online, logout, mất kết nối hoặc hết hạn. `UserClientApp` chuyển event vào
`MainFrame.applyPresence(...)` trên Swing event thread; lần tải HTTP định kỳ
giúp phục hồi event bị bỏ lỡ. Presence không có bảng riêng trong schema.

Gợi ý trả lời và chỉnh bản nháp bằng AI dùng `POST /api/ai/chat` trong chế độ thật.
Server kiểm tra phiên đăng nhập và tư cách thành viên hội thoại, gọi endpoint Chat
Completions được cấu hình bằng `ai.api_url`, `ai.api_key`, `ai.model`, rồi ghi trạng
thái và số token vào `public.ai_requests`. Client chỉ chèn kết quả vào ô soạn khi
người dùng chọn; tính năng không tự gửi tin nhắn.
