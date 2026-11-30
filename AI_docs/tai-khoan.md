# Tài khoản và quản trị

## Đăng ký, đăng nhập và phiên

Ở chế độ thật, form đăng ký xác thực email bằng OTP rồi tạo hàng trong
`public.users`. Mật khẩu mới được băm bằng BCrypt khi phù hợp, hoặc PBKDF2
với mật khẩu BCrypt không biểu diễn an toàn. Đăng nhập kiểm tra `public.users`,
tạo phiên trong `public.auth_sessions` và trả token; mỗi request dùng ID của
tài khoản đã đăng nhập. Demo không lưu tài khoản.

**Tài khoản > Đăng xuất** đánh dấu phiên đã đăng xuất và xoá token trên desktop.
**Tài khoản > Đổi mật khẩu** xác minh mật khẩu cũ, lưu hash mới, kết thúc các
phiên đang hoạt động rồi yêu cầu đăng nhập lại. Demo không đổi mật khẩu.

Email đặt lại mật khẩu chứa mật khẩu tạm có hiệu lực 30 phút. Mật khẩu cũ vẫn
có hiệu lực đến lần đăng nhập đầu tiên bằng mật khẩu tạm; lúc đó server thay
mật khẩu và kết thúc các phiên trước. Các tài khoản trong `seed.sql` dùng hash
legacy qua `pgcrypto`; hash seed hiện tại không khớp mật khẩu ghi trong file,
vì vậy nên đăng ký tài khoản mới để thử đăng nhập thật.

## Gửi email

Để dùng OTP đăng ký và đặt lại mật khẩu, thêm `email.smtp.username` và
`email.smtp.app_password` vào `config.properties`. Server dùng Gmail SMTP ở
`smtp.gmail.com:587` với STARTTLS; tài khoản Gmail cần bật xác minh hai bước
để tạo App Password.

## Phân hệ quản trị

Admin đăng nhập qua `/api/admin/auth/login` bằng tài khoản `public.users` có
`role = 'ADMIN'` và `status = 'ACTIVE'`. Server kiểm tra vai trò ở mỗi request.
Các màn hình lấy dữ liệu Supabase qua `/api/admin/snapshot`; nút **Làm mới**
tải lại dữ liệu. Danh sách quản trị trả tối đa 500 hàng gần đây mỗi trang.

Để thử tài khoản admin thật, đăng ký tài khoản mới trong user client, sau đó
nâng quyền chính tài khoản đó trong Supabase SQL Editor:

```sql
UPDATE public.users SET role = 'ADMIN'
WHERE email = 'your-registered-email@example.com' AND status = 'ACTIVE';
```

Đăng nhập admin bằng email và mật khẩu đã đăng ký. Dùng tài khoản `USER` riêng
cho chat. `JAVA_CHAT_API_URL` cũng điều khiển địa chỉ HTTP loopback của admin.

Các chức năng quản trị gồm lịch sử đăng nhập, nhóm, báo cáo spam, người dùng,
thống kê bạn bè, người dùng mới, người dùng hoạt động và thống kê đăng ký.
Xử lý hoặc bỏ qua báo cáo đang chờ cập nhật `public.reports`. Màn hình người
dùng tìm và lọc tài khoản `USER`, chặn hoặc bỏ chặn; chặn kết thúc các phiên
đang hoạt động, còn bỏ chặn không khôi phục phiên cũ. Admin không nằm trong
danh sách thao tác này. Các dialog thêm/sửa xác thực dữ liệu trước khi gửi API.

Thống kê bạn bè tính số quan hệ trực tiếp đã chấp nhận và số người có thể đi
đến qua một bạn trực tiếp (tính mỗi người một lần, bỏ chính người dùng). Có
thể sắp xếp theo tên hoặc thời gian tạo, lọc tên và so sánh số bạn trực tiếp.
Màn hình người dùng hoạt động dựa vào phiên chưa hết hạn, không phải presence
thời gian thực.
