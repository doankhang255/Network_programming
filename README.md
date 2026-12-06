"The application needs to allow players to play chess against others in an online environment. The required features include:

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

Chạy server ở cổng 5050 (không ghi cổng thì dùng 5000):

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

Danh sách nằm ở `server/.../auth/TestAccounts.java`, dùng chung cho cả hai cách lưu:

- **Không có `--db`**: lưu trong bộ nhớ (`InMemoryUserStore`, `InMemoryFriendStore`). Tắt server là mất tài khoản mới, bạn bè và rating.
- **Có `--db=db.properties`**: lưu trong MySQL. Lần đầu chạy, server tự tạo bảng và thêm 5 tài khoản trên nếu bảng `users` trống.

## MySQL

Cần MySQL 8. Tạo database và user một lần (chạy bằng tài khoản root):

```sql
CREATE DATABASE chess;
CREATE DATABASE chess_test;          -- chỉ để chạy test, test sẽ xóa và tạo lại bảng
CREATE USER 'chess'@'localhost' IDENTIFIED BY 'chess123';
GRANT ALL ON chess.* TO 'chess'@'localhost';
GRANT ALL ON chess_test.* TO 'chess'@'localhost';
```

Copy `db.properties.example` thành `db.properties`, sửa mật khẩu, rồi chạy:

```bash
java -jar server/target/chess-server.jar 5050 --db=db.properties
```

Dòng đầu server in ra cho biết đang dùng MySQL hay bộ nhớ. Bảng: `server/src/main/resources/db/schema.sql`
(`users`: id, username, password_hash, rating, rating_updated_at; `friends`: user_id, friend_id). Mật khẩu lưu dạng
PBKDF2 (`pbkdf2-sha256$<số vòng>$<salt>$<hash>`), không lưu mật khẩu gốc.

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
