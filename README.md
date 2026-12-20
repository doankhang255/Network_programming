"The application needs to allow players to play chess against others in an online environment. The required features include:

## Chơi với bạn

1. Mở hai client. Chọn người đang online hoặc nhập ID để gửi lời mời kết bạn. Người nhận chọn **Chấp nhận**. Lời mời gửi lúc offline xuất hiện khi đăng nhập.
2. Nhấn **Tạo phòng**. Mã trên nút **Đóng phòng** là mã phòng chờ của bạn. Chọn **Mời** ở dòng bạn bè đang rảnh.
3. Mỗi người có thể gửi một lời mời chơi và nhận nhiều lời mời. Người nhận chọn một phòng. Server kết thúc các lời mời khác của cả hai và báo lý do cho người liên quan.
4. Trong ván có thể gửi yêu cầu kết bạn với đối thủ, xem danh sách nước đi và đồng hồ. Sau khi server xác nhận nước đi, hai client cập nhật cùng FEN.
5. Chọn **Log message** để xem SEND và RECV. Chỉ dùng tài khoản thử nghiệm khi trình chiếu log gốc vì log có thể chứa mật khẩu.

Dùng [message list](message_list.txt), [protocol](PROTOCOL.md) và [luồng kết bạn, tạo phòng](docs/luong/ket-ban-phong.md) cho phiên bản này. PDF cũ chưa có các lệnh mới. MySQL giữ các dòng friends cũ. Một dòng đơn được hiểu là yêu cầu chờ, hai dòng đối ứng là bạn bè đã xác nhận.


-User login and authentication.

-View a list of online players.

-Match random players (only among those who choose the random match option when logging in).

-Match players by skill level (based on their achieved rating, only among those who choose the skill-based match option when logging in).

-Create game rooms, invite players to join the room, and accept invitations.

-Take turns moving the chess pieces, with validation to ensure legal moves.

-Check and announce the winner or loser for both parties.

-Propose a draw, accept or decline draw proposals.

-Calculate player ratings, with a rating system determined by the
server.

-View player rankings based on their ratings."

---

## Cấu trúc code (client/server)

```
common/   protocol dùng chung: MessageType, Messages, MessageCodec, Values, ErrorCode;
          net/Connection: mọi lần đọc/ghi socket của client và server đều qua đây và được in ra
server/   game server: net (Server, ClientConnection), dispatch (StateTable), lobby (Lobby thread, ghép trận),
          game (GameRoom, Elo, ChessRules/ChesslibRules: luật cờ bằng chesslib), auth + friend (UserStore, FriendStore: bản trong bộ nhớ), session,
          db (MySQL: Database = pool kết nối, PasswordHasher PBKDF2, MySqlUserStore, MySqlFriendStore, Schema)
client/   ServerConnection (kết nối TCP + thread lắng nghe), ConsoleClient (client dòng lệnh để test),
          ui (client Swing: ChessClientApp, LoginPanel, LobbyPanel, GamePanel, BoardView),
          game/LocalBoard (đọc FEN của MOVED bằng chesslib để vẽ bàn cờ và gợi ý nước hợp lệ)
```

Đặc tả protocol: [PROTOCOL.md](PROTOCOL.md) (theo `Message_list_Online_Chess.pdf`, 28/11/2026). Diagram: [diagrams/](diagrams/).

## Build và chạy

Cần JDK 17 trở lên và Maven. Lần build đầu cần mạng để Maven tải thư viện chesslib (từ JitPack, khai báo trong `server/pom.xml` và `client/pom.xml`).

Build và chạy toàn bộ test:

```bash
mvn -q package
```

Cấu hình [MySQL](#mysql) trước khi chạy. Chạy server ở cổng 5050 (không ghi cổng thì dùng 5000):

```bash
java -jar server/target/chess-server.jar 5050
```

Chạy client Swing (mỗi người chơi một cửa sổ; log SEND/RECV vẫn in ra terminal, và xem được trong cửa sổ bằng ô "Hiện log message"):

```bash
java -jar client/target/chess-client.jar localhost 5050
```

Chạy client dòng lệnh để test từng message (gõ dòng nào gửi nguyên dòng đó, kể cả dòng sai):

```bash
java -jar client/target/chess-client.jar --console localhost 5050
```

Hướng dẫn chạy, kịch bản demo từng bước (kèm log thật) và bảng mọi lệnh: [Huong_dan_chay_demo.pdf](Huong_dan_chay_demo.pdf).
Khi demo có thể rút ngắn thời gian chờ: `java -jar server/target/chess-server.jar 5050 --scan=1 --widen=2 --match-timeout=12 --invite-timeout=6 --first-move=120`. Thử hết giờ với đồng hồ ngắn: `--clock=20` (giây mỗi bên).

Server và client dòng lệnh in **mọi message** gửi và nhận, nguyên văn (kể cả mật khẩu, demo dùng mật khẩu giả):

```
15:10:50.022 SEND to   [server] LOGIN|alice|secret1
15:10:50.024 RECV from [server] LOGIN_OK|1200|NQ1M
```

Demo dòng lệnh: chạy server ở một terminal, mở 2 terminal chạy client `--console` (hoặc `nc localhost 5050`) rồi gõ, ví dụ:

```
REGISTER|alice|secret1
LOGIN|alice|secret1
LOGIN|khang|123456
HELLO
```

Trên macOS nếu cổng 5000 bị AirPlay Receiver chiếm, chạy server ở cổng khác, ví dụ `java -jar server/target/chess-server.jar 5050`.

## Tài khoản test

| Username | Mật khẩu | Id | Rating |
|---|---|---|---|
| khang | 123456 | 1001 | 1500 |
| minh | 123456 | 1002 | 1450 |
| lan | 123456 | 1003 | 1200 |
| anh | 123456 | 1004 | 1320 |
| binh | 123456 | 1005 | 1610 |

Server đọc `db.properties` từ thư mục chạy lệnh, hoặc dùng đường dẫn trong `--db=...`. Server dừng nếu thiếu cấu hình hoặc không kết nối được MySQL. Lần đầu chạy, server tạo các bảng và thêm tài khoản demo trong `TestAccounts.java` nếu bảng `users` trống.

## MySQL

### Instance cục bộ của project trên Windows

MySQL riêng lắng nghe ở `127.0.0.1:3307`. Dữ liệu nằm trong `%LOCALAPPDATA%\OnlineChess\mysql3307\data`. Trên máy đã cấu hình, Task Scheduler chạy `OnlineChess-MySQL3307` khi Windows khởi động. Kiểm tra trạng thái bằng `Get-ScheduledTask -TaskName OnlineChess-MySQL3307`. Khi MySQL đang chạy, chỉ cần khởi động server Java từ thư mục có `pom.xml`. Đoạn PowerShell dưới đây có thêm bước khởi động thủ công nếu cổng 3307 chưa mở.

```powershell
$ini = Join-Path $env:LOCALAPPDATA 'OnlineChess\mysql3307\my.ini'
if (-not (Get-NetTCPConnection -State Listen -LocalPort 3307 -ErrorAction SilentlyContinue)) {
    Start-Process 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqld.exe' -WindowStyle Hidden -ArgumentList ('--defaults-file="' + $ini + '"')
    for ($i = 0; $i -lt 30; $i++) {
        if (Get-NetTCPConnection -State Listen -LocalPort 3307 -ErrorAction SilentlyContinue) { break }
        Start-Sleep -Seconds 1
    }
}
java -jar server/target/chess-server.jar 5050
```

Trong MySQL Workbench mở kết nối `Online Chess 3307` hoặc tạo kết nối với host `127.0.0.1`, port `3307`, schema và username `chess`. Lấy mật khẩu từ `db.password` trong `db.properties` trên máy. Không đưa file này lên Git.

### Cài trên máy khác

Tạo database MySQL 8 tên `chess` và user riêng có quyền SELECT, INSERT, UPDATE, DELETE, CREATE và REFERENCES trên schema này. Sao chép `db.properties.example` thành `db.properties`, chỉnh host, port, tên user và mật khẩu. Tạo riêng database `chess_test` và user có quyền tạo, xóa bảng trong database test. Không cấp quyền trên `chess` cho user test.

### Xem lịch sử

`users` lưu tài khoản và Elo, `friends` lưu quan hệ bạn bè, `games` lưu kết quả. Server ghi từng nước hợp lệ vào `game_moves` trước khi phát `MOVED`. `ply` tăng sau mỗi lượt của một bên. Khi ván kết thúc, server gắn `game_id` và cập nhật Elo trong cùng transaction với kết quả. Khi chưa kết thúc, tra cứu bằng `match_uuid`. Ván bị gián đoạn do server dừng có thể còn các nước chưa gắn `game_id`.

```sql
SELECT m.game_id, m.match_uuid, m.ply, u.username, m.uci, m.fen,
       m.white_ms, m.black_ms, m.played_at, g.result, g.reason
FROM chess.game_moves AS m
JOIN chess.users AS u ON u.id = m.player_id
LEFT JOIN chess.games AS g ON g.game_id = m.game_id
ORDER BY m.match_uuid, m.ply;
```

Xem [luồng kiểm tra message và lưu nước đi](docs/luong/message-mysql.md).

### Test với MySQL

`mvn package` không cần MySQL: các test MySQL tự bỏ qua nếu không có biến môi trường `CHESS_TEST_DB`. Muốn chạy:
tạo file `db-test.properties` giống `db.properties` nhưng trỏ tới `chess_test`, rồi (đường dẫn tuyệt đối):

```bash
CHESS_TEST_DB=/duong/dan/db-test.properties mvn package          # macOS / Linux
$env:CHESS_TEST_DB="C:\duong\dan\db-test.properties"; mvn package   # Windows PowerShell
```

Test MySQL gồm: cùng bộ contract test chạy trên cả bản bộ nhớ lẫn bản MySQL (`UserStoreContract`, `FriendStoreContract`),
pool kết nối (dùng lại, kết nối chết bị thay, hết kết nối thì báo lỗi), đăng ký trùng từ 16 thread cùng lúc,
dữ liệu còn sau khi khởi động lại server, và cả phiên mẫu của đặc tả chạy trên MySQL.

### Benchmark

```bash
CHESS_TEST_DB=/duong/dan/db-test.properties mvn -q -pl server -am test -Dtest=StoreBenchmark -Dsurefire.failIfNoSpecifiedTests=false
```

Kết quả in ra và ghi vào `server/target/benchmark.md`. Kết quả đo ngày 30/11: [docs/benchmark.md](docs/benchmark.md).

Benchmark từng message (qua TCP, RAM / MySQL, 0 / 200 người online) và từng lựa chọn tối ưu (ONLINE_LIST, LOGIN,
LEADERBOARD, hàng đợi RANKED, codec):

```bash
CHESS_BENCH=1 CHESS_TEST_DB=/duong/dan/db-test.properties mvn -q -pl server -am test -Dtest=MessageBenchmark -Dsurefire.failIfNoSpecifiedTests=false
```

Kết quả ghi vào `server/target/benchmark-messages.md`. Kết quả đo ngày 01/12 (trước / sau tối ưu):
[docs/benchmark-messages.md](docs/benchmark-messages.md).
