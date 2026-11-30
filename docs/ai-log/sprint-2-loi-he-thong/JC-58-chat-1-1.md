# JC-58 – Chat 1-1

Sprint 2 – Lõi hệ thống · Module `server`, `user-client`

## JC-59 – Gửi và nhận tin nhắn realtime

### Yêu cầu

Người dùng gửi tin trong hội thoại 1-1 và thành viên đang kết nối thấy tin mới
ngay trong danh sách hội thoại và khung chat.

### Kế hoạch của AI

Gửi tin qua HTTP API có xác thực; sau khi lưu thành công, server phát event TCP
cho các phiên của thành viên hội thoại. Client nhận event và cập nhật giao diện
trên Swing event thread.

### AI đã làm gì

- Kết nối thao tác gửi trên client với `POST /api/messages` và hiển thị lỗi gửi
  nếu API thất bại.
- Server trả ID tin đã lưu, sau đó phát `MESSAGE_CREATED_EVENT` tới các phiên
  TCP đã xác thực của thành viên hội thoại.
- Client nhận event, hợp nhất tin theo ID và cập nhật danh sách hội thoại, số
  tin chưa đọc và khung chat. Sau khi gửi, client đồng bộ snapshot để hiện tin
  ngay cả khi kết nối TCP tạm gián đoạn.

### Kiểm tra và giới hạn

- `TcpServerSmokeTest` kiểm tra phiên đã xác thực nhận event.
- Luồng realtime cần backend, database và socket đang hoạt động; thử thủ công
  với hai tài khoản trên desktop vẫn cần thực hiện.

## JC-60 – Lưu tin nhắn vào cơ sở dữ liệu

### Yêu cầu

Tin gửi trong hội thoại phải được lưu bền vững và có thể đọc lại sau khi đăng
nhập lại hoặc mở lịch sử. Người ngoài hội thoại không được gửi tin vào đó.

### Kế hoạch của AI

Kiểm tra tư cách thành viên và nội dung trên server, chèn tin vào
`public.messages` trong transaction, rồi mới thông báo qua TCP. Dùng dữ liệu
trong database làm nguồn cho snapshot và lịch sử.

### AI đã làm gì

- `ChatRepository.sendMessage` kiểm tra nội dung 1–10.000 ký tự, thành viên hội
  thoại và ID tin được trả lời trước khi ghi.
- Chèn tin vào `public.messages`, cập nhật `public.conversations.updated_at`,
  lấy ID và payload tin từ database; commit transaction trước khi phát event.
- Snapshot đọc tin từ `public.messages`; API lịch sử của JC-62 đọc cùng nguồn.

### Kiểm tra và giới hạn

- Đã biên dịch các module liên quan. Truy vấn chỉ đọc trên PostgreSQL thật xác
  nhận snapshot và các trang lịch sử chứa tin đã lưu; chưa thử gửi tin thủ công
  với hai tài khoản trên database thật.

## JC-61 – Gửi tin cho người offline khi đăng nhập lại

### Yêu cầu

Tin nhắn được gửi khi người nhận không kết nối phải xuất hiện sau khi người đó
đăng nhập lại. Không bỏ sót hoặc hiển thị trùng tin ở khoảng chuyển giữa tải
dữ liệu ban đầu và nhận event realtime.

### Kế hoạch của AI

Dùng tin nhắn đã lưu trong `public.messages` làm nguồn dữ liệu. Sau khi socket
xác thực thành công, tải lại snapshot để bù phần tin không nhận qua event.
Lặp bước này sau mỗi lần socket kết nối lại; hợp nhất snapshot và event theo ID
tin nhắn trên Swing event thread.

### AI đã làm gì

- Thêm callback sau khi TCP xác thực. Callback đồng bộ snapshot trước khi xử lý
  các event đang chờ trên socket; lỗi đồng bộ khiến socket thử kết nối lại.
- Chỉ phát event cho phiên TCP sau khi response xác thực đã gửi xong.
- Hợp nhất tin nhắn từ snapshot với event nhận được trong lúc tải, loại trùng
  bằng `message.id`. Cập nhật danh sách hội thoại, số tin chưa đọc và khung chat.
- Nếu event thuộc hội thoại chưa có trong bộ nhớ, tải lại snapshot. Sau khi gửi
  tin qua HTTP, cũng tải lại để người gửi vẫn thấy tin khi socket tạm gián đoạn.
- Giữ lựa chọn hội thoại khi danh sách được cập nhật, tránh chuyển màn hình
  ngoài ý muốn khi nhận tin.

### Kiểm tra và giới hạn

- `LiveMessageRecoverySmokeTest` mô phỏng tin gửi offline, event đến trong khi
  đồng bộ và snapshot chứa lại cùng tin; kiểm tra đủ tin, đúng thứ tự, không trùng.
- `PresenceSocketClientRecoverySmokeTest` mô phỏng socket ngắt rồi kết nối lại,
  xác nhận đồng bộ được gọi trước khi xử lý event đang chờ.
- `ConversationListRefreshSmokeTest` kiểm tra tải lại danh sách không làm mất
  lựa chọn hội thoại hoặc chuyển khỏi màn hình đang xem.
- `TcpServerSmokeTest` xác nhận phiên đã xác thực nhận event tin nhắn.
- Đã biên dịch các module liên quan. Chưa thử thủ công với hai tài khoản trên
  PostgreSQL thật. Phân trang lịch sử được triển khai trong JC-62 dưới đây.

## JC-62 – Xem lịch sử chat (phân trang)

### Yêu cầu

Mở hội thoại chỉ tải các tin gần đây. Người dùng có thể tải lần lượt các tin cũ
mà không thấy tin trùng, mất thứ tự hoặc bị nhảy khỏi vị trí đang đọc.

### Kế hoạch của AI

Giới hạn snapshot ở 30 tin gần nhất mỗi hội thoại. Dùng API lịch sử có cursor
theo `(created_at, id)` để truy vấn các tin trước trang hiện tại; tải thêm khi
người dùng nhấn nút trong khung chat. Giữ tổng số tin chưa đọc từ database để
không phụ thuộc số tin đã tải.

### AI đã làm gì

- Snapshot dùng `ROW_NUMBER` để lấy tối đa 30 tin gần nhất mỗi hội thoại, đồng
  thời trả tổng số tin và số tin chưa đọc. Chỉ tải attachment của các tin thuộc
  trang gần nhất.
- Thêm `GET /api/messages/history?conversationId=...&beforeId=...&limit=...`.
  Server kiểm tra phiên, tư cách thành viên, cursor và giới hạn 1–100; truy vấn
  theo thứ tự `(created_at, id)` và trả `hasMore`, `nextBeforeMessageId`.
- Client hợp nhất các trang theo ID, hiển thị nút **Tải tin nhắn cũ**, vô hiệu
  nút khi đang tải, cho phép thử lại khi lỗi và giữ vị trí cuộn sau khi thêm tin.
- Luồng đồng bộ JC-61 vẫn nhận tin mới và giữ các trang cũ đã tải.

### Kiểm tra và giới hạn

- Biên dịch `server`, `common`, `user-client` thành công.
- `LiveMessageRecoverySmokeTest` kiểm tra trang gần nhất, số chưa đọc lớn hơn
  trang đang tải, hợp nhất trang cũ và kết thúc phân trang.
- `ChatHistoryPagingSmokeTest` kiểm tra nút tải tin cũ và trạng thái trang cuối.
- Truy vấn chỉ đọc trên PostgreSQL thật xác nhận snapshot và hai trang lịch sử
  liên tiếp trả dữ liệu, không trùng ID. Chưa thử thủ công thao tác cuộn trên
  desktop với hội thoại dài.
