# Bổ sung các chức năng còn thiếu (QT 1.1, 1.5, 4.2, 5.1, 5.2, ND 8.2)

Ngày 19/12/2026 · Module `server`, `admin-client`, `user-client` · Java Swing

## Yêu cầu

Đối chiếu yêu cầu đề bài, các mục sau chưa đạt 100%:

| Mục | Yêu cầu | Tình trạng trước |
|---|---|---|
| QT 1.1 | Lọc người dùng theo trạng thái | Chỉ lọc theo tên, tên đăng nhập |
| QT 1.5 | Admin khởi tạo lại mật khẩu ngẫu nhiên và gửi email | Chưa có |
| QT 4.2 | Lọc báo cáo spam theo email | Chưa lọc theo email |
| QT 5.1 | Sắp xếp người đăng ký mới theo email | Chỉ theo tên, thời gian |
| QT 5.2 | Lọc người đăng ký mới theo email | Chỉ lọc theo tên |
| ND 8.2 | Từ danh sách bạn online: chat, tạo nhóm, chặn | Chỉ có nút "Nhắn tin" |

## Kế hoạch của AI

- Server: thêm email người báo cáo / người bị báo cáo vào truy vấn báo cáo; thêm endpoint `/api/admin/users/reset-password` tạo mật khẩu ngẫu nhiên, đổi mật khẩu trong transaction, gửi email rồi mới commit (gửi lỗi thì rollback để người dùng không bị khóa ngoài).
- Admin client: thêm combo lọc trạng thái và nút "Khởi tạo lại mật khẩu" ở màn quản lý người dùng; thêm ô lọc email ở màn báo cáo spam và người đăng ký mới; thêm lựa chọn sắp xếp theo email.
- User client: thêm nút "Tạo nhóm" và "Chặn" vào màn bạn bè đang online, dùng lại luồng tạo nhóm (chọn sẵn thành viên) và luồng chặn bạn bè có sẵn.

## AI đã làm gì

- `AdminRepository`: thêm `reporter_email`, `target_email` vào snapshot báo cáo; thêm `resetPassword(userId, delivery)` (khóa dòng `FOR UPDATE`, mật khẩu 12 ký tự bằng `SecureRandom`, dùng `AccountRepository.replacePassword` nên các phiên đăng nhập cũ bị kết thúc).
- `ServerApp`: endpoint reset mật khẩu, gửi mail qua `SmtpMailSender`, trả 503 nếu gửi email lỗi; đưa người dùng về offline sau khi đổi.
- `AdminApiClient.resetUserPassword`, `AdminFrame.resetUserPassword` (thông báo thành công rồi tải lại dữ liệu).
- `UserManagementPanel`: combo "Mọi trạng thái / Hoạt động / Bị khóa" kết hợp với ô tìm kiếm; nút "Khởi tạo lại mật khẩu" có hộp thoại xác nhận.
- `SpamReportPanel`: ô "Lọc theo email" (email người bị báo cáo hoặc người báo cáo), ô tìm chung cũng khớp email; hộp thoại bằng chứng hiển thị email.
- `NewUserPanel`: ô "Lọc theo email", sắp xếp "Email A–Z / Z–A".
- `OnlineFriendsPanel` + `MainFrame`: nút "Tạo nhóm" (mở form tạo nhóm với bạn đã chọn sẵn) và "Chặn" (xác nhận rồi gọi cùng listener chặn của màn bạn bè).
- Kiểm tra: `mvn -o test-compile` thành công; chạy `FriendPresenceSmokeTest`, `MainFrameNavigationSmokeTest`, `AdminDialogSmokeTest` đều pass.
