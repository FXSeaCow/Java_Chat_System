# Nhật ký sử dụng AI

Thư mục này ghi lại phần việc AI hỗ trợ trong từng task Jira (project **JC**).

## Quy ước

- Mỗi sprint trên Jira là một thư mục `sprint-<số>-<tên-không-dấu>/`.
- **Mỗi task cha là một file** `JC-<số>-<tên>.md`. Các subtask là các mục `##`
  bên trong file đó.
- Làm xong subtask nào thì thêm mục của subtask đó vào file và commit cùng code.
- Tên file và thư mục viết không dấu, không có khoảng trắng.

## Mẫu

```markdown
# JC-xx – Tên task

## JC-yy – Tên subtask

### Yêu cầu
### Kế hoạch của AI
### AI đã làm gì
```

## Mục lục

| Sprint | Task |
|---|---|
| Sprint 0 – Khởi động | [JC-5 Cấu trúc project Maven multi-module](sprint-0-khoi-dong/JC-5-maven-multi-module.md) |
| Sprint 0 – Khởi động | [JC-11 Thiết kế cơ sở dữ liệu](sprint-0-khoi-dong/JC-11-thiet-ke-co-so-du-lieu.md) |
| Sprint 1 – Giao diện (V1) | [JC-18 Giao diện người dùng – Tài khoản](sprint-1-giao-dien-v1/JC-18-giao-dien-tai-khoan.md) |
| Sprint 1 – Giao diện (V1) | [JC-24 Giao diện người dùng – Chat](sprint-1-giao-dien-v1/JC-24-giao-dien-chat.md) |
| Sprint 1 – Giao diện (V1) | [JC-36 Giao diện phân hệ quản trị](sprint-1-giao-dien-v1/JC-36-giao-dien-phan-he-quan-tri.md) |
| Sprint 2 – Lõi hệ thống | [JC-53 Chat server](sprint-2-loi-he-thong/JC-53-chat-server.md) |
| Sprint 2 – Lõi hệ thống | [JC-58 Chat 1-1](sprint-2-loi-he-thong/JC-58-chat-1-1.md) |
| Sprint 3 – Xã hội và nhóm | |
| Sprint 4 – Nâng cao (V2) | [Bổ sung chức năng còn thiếu (QT 1.1, 1.5, 4.2, 5.1, 5.2, ND 8.2)](sprint-4-nang-cao-v2/bo-sung-chuc-nang-con-thieu.md) |
