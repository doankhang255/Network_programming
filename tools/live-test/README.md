# Live test toàn bộ message (phía server)

Gửi message thật qua TCP tới server đang chạy và so từng dòng server trả về, theo nhóm A–G
(83 trường hợp: mọi lý do `_FAIL`, mọi lý do `INVITE_EXPIRED`, mọi cách kết thúc ván gồm chiếu hết,
hết nước đi, lặp thế cờ, không đủ quân, luật 50 nước, hết giờ, không đi nước đầu, mất kết nối;
lỗi định dạng và trạng thái).

Cần Python 3. Chạy 2 server (một cái thời gian chờ ngắn, một cái đồng hồ ngắn), rồi chạy script:

```
java -jar server/target/chess-server.jar 5301 --invite-timeout=3 --match-timeout=4 --scan=1 --widen=2
java -jar server/target/chess-server.jar 5302 --clock=3 --first-move=3
python tools/live-test/live_test.py 5301 5302
```

Muốn test với MySQL: thêm `--db=db.properties` vào cả hai lệnh server (database mới tạo, server tự tạo bảng
và 5 tài khoản test). Script dùng các tài khoản test khang, binh, anh nên database phải mới hoặc chưa đổi
rating của các tài khoản đó.

Kết quả lần chạy gần nhất: `ket_qua.txt` (lưu trong bộ nhớ), `ket_qua_mysql.txt` (MySQL 8.0).
