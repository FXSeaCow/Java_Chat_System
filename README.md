# Java Chat System

Hướng dẫn chạy trên Windows từ thư mục gốc của repository.

## Tìm tin nhắn trong tất cả hội thoại

Nhập từ khóa vào ô **Tìm hội thoại, tin nhắn** trong danh sách chat. Có thể gõ tiếng Việt
không dấu. Chọn một kết quả để mở hội thoại và làm nổi bật tin nhắn. Nhấn **Esc** để thoát.
Tắt bộ lọc **Chỉ hiện chưa đọc** nếu muốn tìm cả các hội thoại đã đọc.

Ứng dụng tìm trên máy, tải thêm các trang lịch sử cũ khi cần và chỉ tìm trong nội dung
tài khoản đọc được. Nếu kết quả chưa đầy đủ, kiểm tra kết nối và khóa nhóm rồi nhấn **Thử lại**.

## Ảnh đại diện cá nhân

Với database cũ, chạy [profile-avatar.sql](database/migrations/profile-avatar.sql) một lần trước khi tải ảnh.
Trong hồ sơ, chọn **Chọn ảnh từ máy** → **Dùng ảnh này** → **Lưu thay đổi**.
Ảnh JPG hoặc PNG tối đa 10 MB được cắt giữa và thu nhỏ thành JPEG 160 × 160 trước khi gửi.
Ảnh đã lưu bằng URL vẫn hiển thị. Chọn **Xóa ảnh** và lưu để quay về chữ cái đại diện.

## Thông tin nhóm

Với database đã có sẵn, chạy một lần [group-customization.sql](database/migrations/group-customization.sql)
trong SQL Editor trước khi dùng ảnh nhóm và biệt danh. Database mới dùng `database/schema.sql` đã có các cột này.

Trong cuộc trò chuyện nhóm, nhấn **ⓘ** để mở bảng bên phải. Mọi thành viên có thể đổi tên và ảnh nhóm.
Chỉ trưởng nhóm và quản trị viên được thêm hoặc xóa thành viên khác.
Mỗi thành viên có thể mở **•••** cạnh một người
để đổi biệt danh trong nhóm hoặc xóa bằng cách để trống. Chỉ trưởng nhóm được chuyển
quyền cho thành viên khác. Sau khi xác nhận, trưởng nhóm cũ trở thành thành viên thường.

## Yêu cầu

- JDK 21 trở lên (`java` và `javac` trong `PATH`). Backend dùng Spring Boot 4.2.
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

## Đăng nhập Google

Với cơ sở dữ liệu cũ, chạy `database/migrations/google-oauth.sql` để bổ sung
cột liên kết tài khoản. Cơ sở dữ liệu tạo từ `database/schema.sql` mới đã có cột này.
Điền `google.oauth.client_id` của ứng dụng OAuth loại Desktop vào cấu hình của cả
client và server. Nếu Google yêu cầu, điền thêm `google.oauth.client_secret`
trên máy chạy client. Không đưa giá trị thật vào file mẫu hoặc Git.

Đăng nhập Google dùng cùng PIN chat nhóm và tùy chọn ghi nhớ thiết bị với
đăng nhập thông thường. Nếu máy còn khóa cũ gắn với mật khẩu đăng nhập,
hãy đăng nhập bằng tài khoản thông thường và tạo PIN trước khi dùng Google.

## Trợ lý AI cho tin nhắn

Điền ba giá trị sau trong `config.properties` trên máy chạy server:

```properties
ai.api_url=https://api.openai.com/v1/chat/completions
ai.api_key=YOUR_API_KEY
ai.model=YOUR_MODEL
```

Có thể dùng biến môi trường `JAVA_CHAT_AI_API_URL`, `JAVA_CHAT_AI_API_KEY` và
`JAVA_CHAT_AI_MODEL` thay thế. URL phải là endpoint Chat Completions tương thích
OpenAI. Khóa API chỉ nằm trên server; không đưa khóa vào user client. Khởi động
lại server sau khi cấu hình.

Trong cửa sổ chat, mở bảng AI, gõ nội dung trực tiếp vào ô trắng rồi bấm
**Tạo gợi ý** hoặc **Chỉnh bản nháp**. Tạo gợi ý cũng có thể dùng tối đa 6 tin
gần đây làm ngữ cảnh, kể cả khi ô trắng đang trống.
Kết quả thay nội dung trong ô này và có thể sửa tiếp. Bấm **Chèn vào ô nhập**
trước khi gửi. Nội dung dùng cho yêu cầu AI được gửi đến nhà cung cấp và
ghi trong bảng `ai_requests`; kể cả khi đó là tin nhắn nhóm đã giải mã trên client.
Khi mở hội thoại có tin chưa đọc, chọn **Tóm tắt bằng AI** trước khi chuyển
sang hội thoại khác. Ứng dụng giữ mốc chưa đọc lúc mở chat, kể cả khi bộ đếm đã
về 0. Chỉ sau khi bạn xác nhận, tên người gửi và văn bản đã giải mã mới được gửi
đến server và nhà cung cấp AI. Với `SUMMARIZE`, bảng `ai_requests` chỉ lưu dấu
`[SUMMARIZE]` thay cho nội dung đầu vào và đầu ra.

Ứng dụng xét tối đa 200 tin đến gần nhất trong phần chưa đọc, tải thêm tối đa
5 trang lịch sử. Bỏ qua tệp, ảnh, tin hệ thống, tin đã thu hồi và tin chưa giải mã.
Giới hạn mỗi tin là 3.000 ký tự, toàn bộ yêu cầu là 24.000 ký tự. Kiểm tra số tin
trong hộp xác nhận và bấm **Tin gốc** cạnh các ý có nguồn để đối chiếu.
Hãy build lại cả server và client trước khi sử dụng.

API `POST /api/ai/chat` cần Bearer token, nhận `conversationId`, `action`
(`SUGGEST`, `REWRITE` hoặc `SUMMARIZE`) và `prompt`, rồi trả `requestId`, `response`, `model`
và số token. Server chỉ cho phép thành viên hiện tại của hội thoại gọi API này.

Kiểm tra kết nối khi cần:

```powershell
mvn -pl server -am install -DskipTests
mvn -pl server exec:java -Dexec.mainClass=com.javachat.server.database.DatabaseCheck
```

## Chạy backend và frontend

### Mã hóa nhóm chat (JC-112)

Chạy `database/migrations/JC-112-group-encryption.sql` một lần sau khi đã có
schema hiện tại, kể cả khi vừa tạo database bằng `database/schema.sql`.
Migration chỉ thêm cấu trúc lưu khóa và metadata, giữ nguyên nội dung tin nhắn cũ.
Cập nhật cả server và desktop client trước khi gửi tin nhóm.

Mỗi thành viên cần tạo PIN trên client mới để đăng ký khóa công khai trước khi
được thêm vào nhóm mã hóa. Với nhóm có sẵn, chủ nhóm hoặc quản trị viên khởi tạo
khóa khi gửi tin mới đầu tiên hoặc đổi thành viên. Lịch sử nhóm đã rời vẫn có thể
đọc trên thiết bị giữ khóa tương ứng.

Đăng nhập để dùng chat riêng ngay. Chọn **Mở khóa chat nhóm** trong danh sách
tin nhắn để tạo và xác nhận PIN 6 chữ số lần đầu hoặc nhập PIN đã tạo.
Khi chưa mở khóa, ứng dụng chỉ tải chat riêng. Nếu đang dùng máy cá nhân trên
Windows, có thể chọn **Tự mở chat nhóm trên máy này trong 30 ngày**. Lựa chọn
này có hiệu lực cả sau khi đăng xuất và đặt lại mật khẩu. Để tắt cho các lần
đăng nhập sau, vào hồ sơ và chọn **Tắt tự mở chat nhóm**.

Nếu còn dùng phiên bản bảo vệ khóa bằng mật khẩu đăng nhập, hãy tạo PIN trên
máy đang dùng trước khi đổi mật khẩu. Ứng dụng tự chuyển khóa cũ nếu mật khẩu
đăng nhập hiện tại vẫn mở được khóa. Nếu đã đặt lại mật khẩu trước khi chuyển
và không còn phiên nào mở được khóa, ứng dụng giữ nguyên tệp cũ và không thể
tự khôi phục tin nhắn đã mã hóa.

Client lưu khóa riêng trong thư mục `.java-chat/identities` của người dùng hệ điều hành
và dùng thêm DPAPI trên Windows. Nếu chọn tự mở, Windows bảo vệ thêm một bản
khóa riêng có thời hạn trong tệp .trusted. Ứng dụng không lưu mã PIN. PIN chỉ dùng trên máy này. Đổi mật khẩu đăng nhập
không đổi PIN. Tính năng hỗ trợ một thiết bị cho mỗi tài khoản. Chưa có cơ chế
khôi phục lịch sử đã mã hóa nếu quên PIN, mất file khóa hoặc mất quyền truy cập
vào hồ sơ Windows đã lưu khóa.

### CMD trong VS Code

Trong VS Code, chọn **Terminal → New Terminal**, đổi terminal mặc định sang **Command Prompt (CMD)** và mở terminal tại thư mục gốc của dự án. Tạo `config.properties` nếu chưa có, rồi điền thông tin cơ sở dữ liệu theo mục trên:

```cmd
copy config.properties.example config.properties
```

Build một lần trước khi chạy ba ứng dụng:

Đóng các cửa sổ E-Chat đang chạy trước khi build lại; Windows có thể khóa JAR `common` cũ.

```cmd
mvn -q package -DskipTests
```

Mở ba terminal CMD trong VS Code. Chạy backend ở terminal thứ nhất:

```cmd
java -jar server\target\server-1.0-SNAPSHOT-exec.jar
```

Sau khi backend khởi động, chạy user client ở terminal thứ hai:

```cmd
java -cp "user-client\target\classes;common\target\classes;user-client\target\dependency\*;user-client\src\main\resources" com.javachat.user.UserClientApp
```

Chạy admin client ở terminal thứ ba:

```cmd
java -cp "admin-client\target\classes;common\target\classes;server\target\dependency\*" com.javachat.admin.AdminClientApp
```

Giữ cả ba terminal mở trong lúc sử dụng. Nếu đã có `config.properties`, bỏ qua lệnh `copy` để không ghi đè cấu hình.

### PowerShell

Mở hai cửa sổ PowerShell tại thư mục gốc. Chạy backend trước:

```powershell
.\run-server.ps1
```

Trong cửa sổ còn lại, chạy ứng dụng chat:

```powershell
.\run-client.ps1
```

Khi chạy client trực tiếp bằng `java -cp` hoặc cấu hình Run của VS Code, đặt
`common/target/classes` trước `user-client/target/dependency/*`. Maven chỉ sao chép
thư viện bên ngoài vào thư mục dependency của client. Thứ tự này giúp client dùng
đúng mã mới kể cả khi thư mục còn chứa JAR `common` từ lần build cũ.

Client kết nối đến `http://127.0.0.1:8080` theo mặc định. Nếu đổi `server.port`
trong `config.properties`, đặt `JAVA_CHAT_API_URL` cho client trước khi chạy,
ví dụ `$env:JAVA_CHAT_API_URL = 'http://127.0.0.1:8081'`.

Để chạy giao diện quản trị thật, giữ backend hoạt động và mở PowerShell thứ ba:

```powershell
mvn -pl admin-client -am package '-DskipTests'
java -cp 'admin-client/target/classes;common/target/classes;server/target/dependency/*' com.javachat.admin.AdminClientApp
```

## Build

```powershell
mvn verify
```

Tài liệu kiến trúc, tính năng và giới hạn hiện tại nằm trong [AI_docs](AI_docs/README.md).
Nhật ký AI theo task Jira nằm trong [docs/ai-log](docs/ai-log/README.md).
