# Live test toàn bộ message

Gửi message thật qua TCP tới server đang chạy và so từng dòng server trả về, theo nhóm A–G
(79 trường hợp: mọi lý do `_FAIL`, mọi lý do `INVITE_EXPIRED`, mọi cách kết thúc ván, lỗi định dạng và trạng thái).

Cần Python 3. Chạy 2 server (một cái thời gian chờ ngắn, một cái đồng hồ ngắn), rồi chạy script:

```
java -jar server/target/chess-server.jar 5301 --invite-timeout=3 --match-timeout=4 --scan=1 --widen=2
java -jar server/target/chess-server.jar 5302 --clock=3 --first-move=3
python tools/live-test/live_test.py 5301 5302
```

Server phải là server mới bật (dùng bộ nhớ, không `--db`), vì script dùng các tài khoản test khang, binh, anh.
Kết quả lần chạy gần nhất: `ket_qua.txt`.
