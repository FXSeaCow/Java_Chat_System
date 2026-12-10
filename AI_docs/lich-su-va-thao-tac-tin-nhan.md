# Lịch sử và thao tác tin nhắn

## Phạm vi

Các thao tác dưới đây áp dụng cho hội thoại đang mở trong `user-client`:

| Thao tác | Ai thực hiện | Kết quả |
|---|---|---|
| Xóa toàn bộ lịch sử chat | Thành viên hội thoại | Ẩn các tin hiện có chỉ với tài khoản của mình; tin gửi sau đó vẫn hiển thị. |
| Xóa phía tôi | Thành viên hội thoại | Ẩn một hoặc nhiều tin đã chọn chỉ với tài khoản của mình. |
| Thu hồi | Người gửi tin | Xóa nội dung của một hoặc nhiều tin mình đã gửi với mọi thành viên; vị trí tin còn lại với dòng “Tin nhắn đã thu hồi”. |

Menu `⋯` trên hội thoại có nút xóa toàn bộ lịch sử và chế độ chọn nhiều tin.
Menu của từng tin có **Xóa phía tôi**; tin do mình gửi còn có **Thu hồi**.
Chế độ chọn nhiều giới hạn 100 tin mỗi lần. Giao diện yêu cầu xác nhận trước
khi thực hiện và server kiểm tra quyền đối với toàn bộ danh sách tin trong một
giao dịch.

## Dữ liệu và API

- `conversation_members.cleared_through_message_id` lưu ID tin cuối cùng bị
  xóa khỏi lịch sử của từng thành viên. Endpoint
  `POST /api/conversations/clear-history` cập nhật mốc này và thời điểm đọc.
- `message_hidden_for_users` lưu cặp `(user_id, message_id)` cho các tin được
  xóa phía người dùng. Endpoint `POST /api/messages/hide` nhận
  `conversationId` và `messageIds`.
- `POST /api/messages/recall` nhận cùng dữ liệu, chỉ chấp nhận tin do tài khoản
  hiện tại gửi. Server đặt `status = 'DELETED'`, xóa `content` và metadata tệp
  đính kèm, rồi phát `MESSAGE_DELETED_EVENT` cho các thành viên đang tham gia.
- Snapshot và `GET /api/messages/history` lọc tin theo mốc xóa lịch sử và bảng
  tin ẩn của tài khoản. Snapshot còn mang ID tin đã thu hồi để client xóa nội
  dung cũ trong bộ nhớ nếu bỏ lỡ event realtime.

Các thay đổi database nằm trong
[`JC-83-clear-chat-history.sql`](../database/migrations/JC-83-clear-chat-history.sql)
và [`JC-83-message-actions.sql`](../database/migrations/JC-83-message-actions.sql).
Cần áp dụng cả hai migration trước khi chạy bản server này với một database
chưa có các cấu trúc tương ứng. Migration thứ hai chỉ tạo bảng và chỉ mục; file
trong repo không tự áp dụng lên Supabase.

## Tìm và đi tới tin nhắn

Nút tìm trong hội thoại tìm theo chuỗi nội dung trong **toàn bộ lịch sử hội thoại**.
Ứng dụng tải các trang tin cũ khi nhập chuỗi và cập nhật kết quả dần; trạng thái
"đang tìm tiếp" biến mất khi đã duyệt hết lịch sử. Việc so khớp không phân biệt
chữ hoa, chữ thường hoặc dấu tiếng Việt. Tin bị ẩn, đã thu hồi và tin hệ thống
không xuất hiện trong kết quả. Nhấn vào bất kỳ phần nào của kết quả sẽ đóng
khung tìm kiếm, cuộn tới đúng tin và đánh dấu tin đó.

## Kiểm tra

`mvn -q test`, `MockChatStoreSmokeTest` và `HistorySearchPanelSmokeTest` đã chạy
qua trên nhánh `JC83`. Các kiểm tra này bao gồm việc tin bị ẩn không quay lại
qua trang lịch sử, nội dung tin thu hồi không quay lại qua dữ liệu cũ, đồng bộ
snapshot khi bỏ lỡ event và bấm trực tiếp vào chữ trong kết quả tìm kiếm.
Chưa kiểm thử end to end thao tác xóa/thu hồi trên giao diện với Supabase sau
khi áp dụng migration thứ hai.
