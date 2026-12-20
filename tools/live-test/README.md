# Live test toàn bộ message (phía server)

Gửi message thật qua TCP tới server đang chạy và so từng dòng server trả về, theo nhóm A–G
(86 trường hợp: mọi lý do `_FAIL`, mọi lý do `INVITE_EXPIRED`, mọi cách kết thúc ván gồm chiếu hết,
hết nước đi, lặp thế cờ, không đủ quân, luật 50 nước, hết giờ, không đi nước đầu, mất kết nối;
lỗi định dạng và trạng thái, hủy và nhận đồng thời, chọn giữa hai phòng, cách ly ba ván song song).

Cần Python 3. Chạy 2 server (một cái thời gian chờ ngắn, một cái đồng hồ ngắn), rồi chạy script:

```
java -jar server/target/chess-server.jar 5301 --db=chess_live.properties --invite-timeout=3 --match-timeout=4 --scan=1 --widen=2
java -jar server/target/chess-server.jar 5302 --db=chess_clock.properties --clock=3 --first-move=3
uv run tools/live-test/live_test.py 5301 5302
```

Hai file cấu hình cần trỏ tới hai schema MySQL test riêng, mới tạo, mỗi schema có tài khoản demo ban đầu. Trên máy đã cấu hình cổng 3307, các file này nằm trong `%LOCALAPPDATA%\OnlineChess\mysql3307`. Dùng đường dẫn đầy đủ cho `--db`. Không chạy bộ này trên database `chess` đang sử dụng.
