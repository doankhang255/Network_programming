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
| 5 | Tạo phòng, mời người chơi, nhận lời mời | ✅ | `CREATE_ROOM`, `CLOSE_ROOM`, `INVITE`, `ACCEPT_INVITE`, `DECLINE_INVITE`, `CANCEL_INVITE`; lời mời hết hạn sau 30 giây |
| 6 | Đi quân lần lượt, kiểm tra nước hợp lệ | ✅ | `MOVE` → `MOVED` / `MOVE_REJECTED`; luật cờ bằng thư viện chesslib (`game/ChesslibRules.java`) |
| 7 | Xác định và báo thắng/thua cho hai bên | ✅ | `GAME_OVER`: chiếu hết, hết nước đi, luật hòa, xin thua, hết giờ, mất kết nối |
| 8 | Cầu hòa, đồng ý / từ chối | ✅ | `OFFER_DRAW`, `ACCEPT_DRAW`, `DECLINE_DRAW` (tối đa 3 lần mỗi ván) |
| 9 | Tính rating do server quyết định | ✅ | Elo K = 32, chỉ ván RANKED (`game/Elo.java`) |
| 10 | Xem bảng xếp hạng | ✅ | `LEADERBOARD`: top 20 và hạng của mình |

Làm thêm ngoài đề: client Swing, lưu bằng MySQL (tài khoản, bạn bè, kết quả và từng nước đi), kết bạn hai chiều, đồng hồ cờ
10 phút mỗi bên, hủy ván nếu trắng không đi nước đầu trong 30 giây, log mọi message ở cả hai đầu.

## Chơi với bạn

1. Mở hai client. Chọn người đang online hoặc nhập ID để gửi lời mời kết bạn. Người nhận chọn **Chấp nhận**. Lời mời gửi lúc offline xuất hiện khi đăng nhập.
2. Nhấn **Tạo phòng**. Xem mã ở phần **Phòng chờ**. Chọn **Mời** ở dòng bạn bè đang rảnh.
3. Mỗi người có thể gửi một lời mời chơi và nhận nhiều lời mời. Người nhận chọn một phòng. Server kết thúc các lời mời khác của cả hai và báo lý do cho người liên quan.
4. Trong ván có thể gửi yêu cầu kết bạn với đối thủ, xem danh sách nước đi và đồng hồ. Sau khi server xác nhận nước đi, hai client cập nhật cùng FEN.
5. Bấm biểu tượng **Log message** để xem SEND và RECV. Chỉ dùng tài khoản thử nghiệm khi trình chiếu log gốc vì log có thể chứa mật khẩu.

Dùng [message list](message_list.txt), [protocol](PROTOCOL.md) và [luồng kết bạn, tạo phòng](docs/luong/ket-ban-phong.md) cho phiên bản này. MySQL giữ các dòng friends cũ. Một dòng đơn được hiểu là yêu cầu chờ, hai dòng đối ứng là bạn bè đã xác nhận.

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
tools/    live-test (A–G qua TCP, Python), client-check (giao diện Swing)
docs/     luồng xử lý và kết quả benchmark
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

Cấu hình [MySQL](#mysql) trước khi chạy server. Để chạy cả test MySQL trên Windows, dùng database riêng `chess_test` và file `db-test.properties` trỏ tới đó.

```powershell
$env:CHESS_TEST_DB = (Resolve-Path db-test.properties).Path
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
| `--db=db.properties` | đường dẫn cấu hình MySQL | `db.properties` |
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

Khai báo ở `server/.../auth/TestAccounts.java`. Bảng trên ghi giá trị ban đầu khi khởi tạo database trống.

Ví dụ phiên dòng lệnh (2 client, mỗi client một terminal):

```
T1 (khang)> LOGIN|khang|123456
T2 (minh)>  LOGIN|minh|123456
T1 (khang)> ADD_FRIEND|1002
T2 (minh)>  ACCEPT_FRIEND|1001
T1 (khang)> CREATE_ROOM
T1 (khang)> INVITE|R00000001|1002
T2 (minh)>  ACCEPT_INVITE|R00000001|1001
T1 (khang)> MOVE|R00000001|e2e4
```

Ví dụ giả định hai tài khoản chưa kết bạn và khang cầm Trắng. Dùng mã phòng từ `CREATE_ROOM_OK` và kiểm tra màu quân trong `MATCH_FOUND` trước khi đi.

## Log message

Mọi message được in ở class `Connection`, nguyên văn (kể cả mật khẩu, theo yêu cầu demo): `SEND` in ngay trước khi ghi
ra socket, `RECV` in ngay sau khi đọc được.

```
15:10:50.023 RECV from [client-2] LOGIN|alice|secret1
15:10:50.024 SEND to   [client-2 1009/alice] LOGIN_OK|1200|1009
```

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

## Tài liệu

- [Live test A–G qua TCP](tools/live-test/README.md) và [kiểm tra giao diện](tools/client-check/README.md).
- [PROTOCOL.md](PROTOCOL.md): đặc tả đầy đủ mọi message (A–G), kiểm tra trường, bảng trạng thái, xử lý đồng thời
  trên server, các quyết định cho chỗ đặc tả còn mơ hồ. Đây là tài liệu chuẩn, code theo file này.
- [diagrams/](diagrams/): kiến trúc, use case, máy trạng thái, sequence (PlantUML, ảnh PNG trong các thư mục `png/`).
- [docs/test-giao-dien.md](docs/test-giao-dien.md): các bước test tay trên client Swing cho mọi message A1–G1 và mọi lý do (case nào phải dùng `--console`).
- [docs/](docs/): benchmark.

## Còn lại

- Luật cờ dùng thư viện chesslib, trong khi kế hoạch ban đầu (`REF/`) định tự viết; cần chắc là môn học cho phép.
