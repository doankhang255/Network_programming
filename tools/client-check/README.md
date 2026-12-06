# Test kiểm tra lỗi phía client (GUI thật)

`ClientCheck.java` mở client Swing thật (`ChessClientApp`) và cho nó nối tới một server giả nằm ngay trong
chương trình. Server giả gửi cả dòng đúng lẫn dòng sai (phòng khác, message không hợp trạng thái, dòng hỏng)
và ghi lại mọi dòng client gửi lên. Thao tác là bấm nút, bấm dòng trong bảng, bấm ô trên bàn cờ thật.

46 trường hợp: kiểm tra ô nhập ở màn đăng nhập/đăng ký, chỉ mời được bạn bè đang rảnh, một lời mời gửi đi
một lúc, nhận nhiều lời mời, khóa bàn cờ khi chờ server, bàn cờ chỉ đổi theo FEN của MOVED, bỏ qua message
của phòng khác, giới hạn 3 lần đề nghị hòa, hỏi lại trước khi xin thua, mất kết nối.

Chạy (sau `mvn package`, đứng trong thư mục này; Windows dùng `;` thay `:`):

```
javac -encoding UTF-8 -cp ../../client/target/chess-client.jar ClientCheck.java
java -cp ../../client/target/chess-client.jar:. ClientCheck
```

Một cửa sổ client tự mở và tự chạy khoảng 1 phút. Ảnh chụp lưu ở `shots/`, log message ở `client_log.txt`.
Kết quả lần chạy gần nhất: `ket_qua.txt`.
