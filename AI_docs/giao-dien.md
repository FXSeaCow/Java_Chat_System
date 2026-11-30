# Giao diện người dùng

## Các màn hình

`user-client` gồm cửa sổ chính và danh sách hội thoại (JC-25), khung chat
(JC-26), tìm kiếm lịch sử (JC-27), bảng gợi ý AI (JC-28), bạn bè (JC-30),
lời mời kết bạn (JC-31), bạn bè online (JC-32) và tài khoản (JC-22).

## Dữ liệu và tương tác

- **Bạn bè:** `FRIEND_LIST_RESPONSE` được đưa vào `MainFrame.setFriendList(...)`
  trên Swing event thread. `setOpenFriendConversationListener(...)` nhận người
  được chọn khi nhấn **Nhắn tin** hoặc nhấp đúp để mở hội thoại. Demo có hai
  bạn bè mẫu và hội thoại mẫu.
- **Lời mời kết bạn:** dùng cùng `FriendListResponse`. Khi có hồ sơ người dùng,
  gọi `setFriendRequestUsers(...)`; nếu không, giao diện hiển thị ID. Listener
  `setRespondFriendRequestListener(...)` nhận quyết định chấp nhận/từ chối.
  Sau phản hồi server, tải lại danh sách hoặc gọi
  `setFriendRequestResponseError(friendshipId)` để cho phép thử lại. Tài khoản
  seed ID 1 không có lời mời đang chờ.
- **Đang online:** truyền ID ban đầu qua `setOnlineUserIds(...)`, rồi chuyển
  event TCP vào `applyPresence(...)` trên Swing event thread. Nút **Nhắn tin**
  dùng chung listener với trang bạn bè. Demo mô phỏng user ID 2 đổi trạng thái
  mỗi 10 giây.
- **Tài khoản:** truyền người dùng hiện tại qua `setCurrentUser(...)`. Form
  gọi `setProfileUpdateListener(...)`; cập nhật kết quả bằng
  `setProfileUpdateSucceeded(...)` hoặc `setProfileUpdateFailed(...)` trên
  Swing event thread. Demo lưu trong bộ nhớ; chế độ thật gọi
  `/api/profile/update`.
