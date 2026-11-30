# Java Chat System

Hướng dẫn chạy trên Windows PowerShell. Chạy các lệnh từ thư mục gốc của repository.

## Yêu cầu

- JDK 21 trở lên (`java` và `javac` trong `PATH`).
- Maven (`mvn` trong `PATH`).
- PostgreSQL/Supabase đã chạy `database/schema.sql` để dùng chế độ thật.

## Cấu hình cơ sở dữ liệu

Tạo file cấu hình từ mẫu và điền `database.url`, `database.username`,
`database.password` bằng thông tin kết nối PostgreSQL/Supabase:

```powershell
Copy-Item .\config.properties.example .\config.properties
```

URL phải bắt đầu bằng `jdbc:postgresql://`. Nếu dùng cơ sở dữ liệu đã tạo từ
trước, áp dụng các file trong `database/migrations/` trước khi khởi động server.
Chỉ chạy `database/seed.sql` trên cơ sở dữ liệu mới, trống để thêm dữ liệu mẫu.
Để dùng OTP đăng ký hoặc đặt lại mật khẩu, điền thêm `email.smtp.username` và
`email.smtp.app_password` trong cùng file cấu hình.

Kiểm tra kết nối khi cần:

```powershell
mvn -pl server -am install -DskipTests
mvn -pl server exec:java -Dexec.mainClass=com.javachat.server.database.DatabaseCheck
```

## Chạy backend và frontend

Mở hai cửa sổ PowerShell tại thư mục gốc. Chạy backend trước:

```powershell
.\run-server.ps1
```

Trong cửa sổ còn lại, chạy ứng dụng chat:

```powershell
.\run-client.ps1
```

Client kết nối đến `http://127.0.0.1:8080` theo mặc định. Nếu đổi `server.port`
trong `config.properties`, đặt `JAVA_CHAT_API_URL` cho client trước khi chạy,
ví dụ `$env:JAVA_CHAT_API_URL = 'http://127.0.0.1:8081'`.

Để chạy giao diện quản trị thật, giữ backend hoạt động và mở PowerShell thứ ba:

```powershell
mvn -pl admin-client -am package '-DskipTests'
java -cp 'admin-client/target/classes;common/target/classes' com.javachat.admin.AdminClientApp
```

## Chạy giao diện chat demo

Để xem giao diện chat với dữ liệu trong bộ nhớ mà không cần server hoặc cơ sở dữ liệu:

```powershell
mvn -pl user-client -am package '-DskipTests'
java -cp 'user-client/target/classes;common/target/classes' com.javachat.user.UserClientApp --demo
```

Dữ liệu thay đổi trong demo sẽ mất khi đóng ứng dụng.

## Build

```powershell
mvn verify
```

Tài liệu kiến trúc, tính năng và giới hạn hiện tại nằm trong [AI_docs](AI_docs/README.md).
Nhật ký AI theo task Jira nằm trong [docs/ai-log](docs/ai-log/README.md).
