# Online Chess

Bài tập lớn môn Lập trình mạng (HUST, Topic 1). Nhóm: Bùi Doãn Khang, Hồ Nhật Triều.

Chơi cờ vua qua mạng: một server Java và nhiều client (giao diện Swing hoặc dòng lệnh). Client và server
nói chuyện bằng giao thức text theo dòng qua TCP: `TYPE|trường|trường\n`. Server và client in ra mọi message gửi và nhận.

## Đề bài và trạng thái

| # | Yêu cầu của đề | Trạng thái | Message / chỗ trong code |
|---|---|:-:|---|
| 1 | Đăng nhập, xác thực | ✅ | `REGISTER`, `LOGIN`; mật khẩu băm PBKDF2 (`server/.../db/PasswordHasher.java`) |
| 2 | Xem danh sách người chơi online | ✅ | `ONLINE_LIST` (server tự gửi mỗi khi có thay đổi) |
| 3 | Ghép ngẫu nhiên | ✅ | `FIND_MATCH\|RANDOM` (`lobby/Matchmaker.java`) |
| 4 | Ghép theo trình độ (rating) | ✅ | `FIND_MATCH\|RANKED`: lệch tối đa 100 điểm, cứ 10 giây nới thêm 50 |
| 5 | Tạo phòng, mời người chơi, nhận lời mời | ✅ | `INVITE`, `ACCEPT_INVITE`, `DECLINE_INVITE`, `CANCEL_INVITE`; lời mời hết hạn sau 30 giây |
| 6 | Đi quân lần lượt, kiểm tra nước hợp lệ | ✅ | `MOVE` → `MOVED` / `MOVE_REJECTED`; luật cờ bằng thư viện chesslib (`game/ChesslibRules.java`) |
| 7 | Xác định và báo thắng/thua cho hai bên | ✅ | `GAME_OVER`: chiếu hết, hết nước đi, luật hòa, xin thua, hết giờ, mất kết nối |
| 8 | Cầu hòa, đồng ý / từ chối | ✅ | `OFFER_DRAW`, `ACCEPT_DRAW`, `DECLINE_DRAW` (tối đa 3 lần mỗi ván) |
| 9 | Tính rating do server quyết định | ✅ | Elo K = 32, chỉ ván RANKED (`game/Elo.java`) |
| 10 | Xem bảng xếp hạng | ✅ | `LEADERBOARD`: top 20 và hạng của mình |

Làm thêm ngoài đề: client Swing, lưu bằng MySQL (tài khoản, bạn bè, lịch sử ván), bạn bè một chiều, đồng hồ cờ
10 phút mỗi bên, hủy ván nếu trắng không đi nước đầu trong 30 giây, log mọi message ở cả hai đầu.

## Cấu trúc

```
common/   protocol dùng chung cho client và server
          protocol/  MessageType, Messages, MessageCodec (kiểm tra định dạng), FieldKind, Values
          net/       Connection: chỗ duy nhất đọc/ghi socket, in mọi message (SEND / RECV)
server/   game server
          net/       Server (nhận kết nối), ClientConnection (1 thread đọc + 1 thread ghi mỗi client)
          dispatch/  StateTable: message nào được gửi ở trạng thái nào
          lobby/     Lobby (1 thread giữ dữ liệu chung: online, hàng đợi, lời mời), Matchmaker
          game/      GameRoom (mỗi ván một lock), ChesslibRules, Elo
          auth/, friend/, db/   tài khoản và bạn bè: bản trong bộ nhớ và bản MySQL
client/   ClientMain, ConsoleClient, net/ServerConnection
          ui/        ChessClientApp, LoginPanel, LobbyPanel, GamePanel, BoardView
          game/      LocalBoard: đọc FEN của MOVED để vẽ bàn cờ, gợi ý nước hợp lệ
tools/    live-test (83 trường hợp qua TCP, Python), client-check (46 trường hợp trên GUI thật)
docs/     kết quả benchmark
diagrams/ sơ đồ kiến trúc, use case, máy trạng thái, sequence (PlantUML)
```

Trạng thái người chơi: `CONNECTED → IDLE → SEARCHING → PLAYING → IDLE`. Message gửi sai trạng thái nhận
`ERROR|INVALID_STATE|type`, dòng sai định dạng nhận `ERROR|BAD_FORMAT|type`; sau lỗi kết nối vẫn mở.

## Cài đặt

Cần **JDK 17 trở lên** (JDK, không phải JRE, vì phải có `javac`) và **Maven 3.9 trở lên**. Lần build đầu cần
mạng để Maven tải thư viện (chesslib lấy từ JitPack).

Kiểm tra:

```powershell
java -version
mvn -v
```

## Build và chạy

Build và chạy toàn bộ test (khoảng 30 giây):

```powershell
mvn package
```

Kết quả: `server/target/chess-server.jar` và `client/target/chess-client.jar`.

Chạy server ở cổng 5050 (không ghi cổng thì dùng 5000; trên macOS cổng 5000 hay bị AirPlay chiếm):

```powershell
java -jar server/target/chess-server.jar 5050
```

Chạy client giao diện (mỗi người chơi một cửa sổ):

```powershell
java -jar client/target/chess-client.jar localhost 5050
```

Chạy client dòng lệnh để gõ từng message (gửi nguyên dòng đã gõ, kể cả dòng sai):

```powershell
java -jar client/target/chess-client.jar --console localhost 5050
```

Client ở máy khác trong mạng LAN: thay `localhost` bằng IP máy chạy server và mở cổng 5050 trên tường lửa.

### Tùy chọn của server

| Tùy chọn | Ý nghĩa | Mặc định |
|---|---|---|
| `--db=db.properties` | lưu bằng MySQL (không có thì lưu trong bộ nhớ) | bộ nhớ |
| `--invite-timeout=S` | lời mời hết hạn sau S giây | 30 |
| `--match-timeout=S` | tìm trận quá S giây thì `MATCH_TIMEOUT` | 60 |
| `--scan=S` | quét hàng đợi ghép trận mỗi S giây | 5 |
| `--widen=S` | RANKED nới thêm 50 điểm mỗi S giây | 10 |
| `--clock=S` | đồng hồ mỗi bên (giây) | 600 |
| `--first-move=S` | thời gian cho nước đầu của trắng | 30 |

Khi demo nên rút ngắn thời gian chờ:

```powershell
java -jar server/target/chess-server.jar 5050 --scan=1 --widen=2 --match-timeout=12 --invite-timeout=6 --first-move=120
```

## Tài khoản test

| Username | Mật khẩu | Id | Rating |
|---|---|---|---|
| khang | 123456 | 1001 | 1500 |
| minh | 123456 | 1002 | 1450 |
| lan | 123456 | 1003 | 1200 |
| anh | 123456 | 1004 | 1320 |
| binh | 123456 | 1005 | 1610 |

Khai báo ở `server/.../auth/TestAccounts.java`. Không có `--db` thì tài khoản mới, bạn bè và rating mất khi tắt server.

Ví dụ phiên dòng lệnh (2 client, mỗi client một terminal):

```
T1 (khang)> LOGIN|khang|123456
T2 (minh)>  LOGIN|minh|123456
T1 (khang)> ADD_FRIEND|1002
T1 (khang)> INVITE|1002
T2 (minh)>  ACCEPT_INVITE|1001
T1 (khang)> MOVE|1001-1002|e2e4        (nếu khang cầm trắng; room và màu xem trong MATCH_FOUND)
```

## Log message

Mọi message được in ở class `Connection`, nguyên văn (kể cả mật khẩu, theo yêu cầu demo): `SEND` in ngay trước khi ghi
ra socket, `RECV` in ngay sau khi đọc được.

```
15:10:50.023 RECV from [client-2] LOGIN|alice|secret1
15:10:50.024 SEND to   [client-2 1009/alice] LOGIN_OK|1200|1009
```

## MySQL (tùy chọn)

Cần MySQL 8. Tạo database và user một lần (chạy bằng root):

```sql
CREATE DATABASE chess;
CREATE DATABASE chess_test;          -- chỉ để chạy test MySQL
CREATE USER 'chess'@'localhost' IDENTIFIED BY 'chess123';
GRANT ALL ON chess.* TO 'chess'@'localhost';
GRANT ALL ON chess_test.* TO 'chess'@'localhost';
```

Copy `db.properties.example` thành `db.properties` (file này không commit), sửa mật khẩu, rồi chạy server với
`--db=db.properties`. Lần đầu server tự tạo bảng (`server/src/main/resources/db/schema.sql`: `users`, `friends`,
`games`) và thêm 5 tài khoản test nếu bảng `users` trống. Mật khẩu lưu dạng PBKDF2, không lưu mật khẩu gốc.

## Test

| Bộ test | Cách chạy | Kết quả gần nhất |
|---|---|---|
| Unit + tích hợp (JUnit) | `mvn package` | 806 test, 0 lỗi, 47 bỏ qua (test MySQL) |
| Test MySQL | đặt biến `CHESS_TEST_DB` trỏ tới file cấu hình của `chess_test`, rồi `mvn package` | chạy khi có MySQL |
| Live test qua TCP (Python 3) | `tools/live-test/README.md` | 83/83 đạt (`tools/live-test/ket_qua.txt`) |
| Kiểm tra client GUI | `tools/client-check/README.md` | 46/46 đạt (`tools/client-check/ket_qua.txt`) |
| Benchmark | `docs/benchmark.md`, `docs/benchmark-messages.md` | số đo ngày 30/11 và 01/12 |

## Tài liệu

- [PROTOCOL.md](PROTOCOL.md): đặc tả đầy đủ mọi message (A–G), kiểm tra trường, bảng trạng thái, xử lý đồng thời
  trên server, các quyết định cho chỗ đặc tả còn mơ hồ. Đây là tài liệu chuẩn, code theo file này.
- [diagrams/](diagrams/): kiến trúc, use case, máy trạng thái, sequence (PlantUML, ảnh PNG trong các thư mục `png/`).
- [docs/test-giao-dien.md](docs/test-giao-dien.md): các bước test tay trên client Swing cho mọi message A1–G1 và mọi lý do (case nào phải dùng `--console`).
- [docs/](docs/): benchmark.

## Còn lại

- Luật cờ dùng thư viện chesslib, trong khi kế hoạch ban đầu (`REF/`) định tự viết; cần chắc là môn học cho phép.
