# Tổng quan hệ thống

## Cấu trúc

Repository là Maven multi-module dùng Java 21:

- `common`: protocol, DTO và model dùng chung. Package Java vẫn là `com.javachat.shared`.
- `server`: HTTP API, TCP listener và truy cập PostgreSQL.
- `user-client`: ứng dụng Swing cho người dùng.
- `admin-client`: ứng dụng Swing cho quản trị viên.

## Cơ sở dữ liệu và cấu hình

Server đọc `config.properties` tại thư mục làm việc. Có thể dùng `JAVA_CHAT_CONFIG`
để trỏ đến file khác. `JAVA_CHAT_DATABASE_URL`, `JAVA_CHAT_DATABASE_USERNAME`
và `JAVA_CHAT_DATABASE_PASSWORD` ghi đè giá trị trong file. Chỉ server giữ thông
tin đăng nhập cơ sở dữ liệu.

Schema nằm trong `database/schema.sql`. Dữ liệu mẫu nằm trong `database/seed.sql`
và chỉ dành cho cơ sở dữ liệu trống. Với cơ sở dữ liệu đã tồn tại, áp dụng các
file SQL trong `database/migrations/` trước khi chạy server mới.

HTTP API mặc định ở `127.0.0.1:8080`; client dùng `JAVA_CHAT_API_URL` nếu đổi
cổng. Server đọc và ghi hội thoại, tin nhắn, lời mời kết bạn và nhóm vào
PostgreSQL. Desktop ở chế độ thật tải snapshot từ server và báo lỗi kết nối nếu
server hoặc cơ sở dữ liệu không sẵn sàng.

## Chế độ demo

`user-client` với tham số `--demo` dùng `MockChatStore` trong bộ nhớ, khởi tạo
từ dữ liệu mẫu tương ứng `database/seed.sql`. Demo không truy vấn Supabase và
mọi thay đổi biến mất khi đóng ứng dụng. Hướng dẫn chạy nằm trong README gốc.
