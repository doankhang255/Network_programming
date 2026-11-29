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
          game (GameRoom, Elo, ChessRules/ChesslibRules: luật cờ bằng chesslib), auth + friend (UserStore, FriendStore: bản trong bộ nhớ), session
client/   ServerConnection (kết nối TCP + thread lắng nghe), ConsoleClient (client dòng lệnh để test)
```

Đặc tả protocol: [PROTOCOL.md](PROTOCOL.md) (theo `Message_list_Online_Chess_ban_ngan.pdf`, 29/11/2026). Diagram: [diagrams/](diagrams/).

## Build và chạy

Cần JDK 17 trở lên và Maven. Lần build đầu cần mạng để Maven tải thư viện chesslib (từ JitPack, khai báo trong `server/pom.xml`).

Build và chạy toàn bộ test:

```bash
mvn -q package
```

Chạy server ở cổng 5050 (không ghi cổng thì dùng 5000):

```bash
java -jar server/target/chess-server.jar 5050
```

Chạy client dòng lệnh (mỗi người chơi một terminal):

```bash
java -jar client/target/chess-client.jar localhost 5050
```

Hướng dẫn chạy, kịch bản demo từng bước (kèm log thật) và bảng mọi lệnh: [Huong_dan_chay_demo.pdf](Huong_dan_chay_demo.pdf).
Khi demo có thể rút ngắn thời gian chờ: `java -jar server/target/chess-server.jar 5050 --scan=1 --widen=2 --match-timeout=12 --invite-timeout=6`.

Server và client dòng lệnh in **mọi message** gửi và nhận, nguyên văn (kể cả mật khẩu, demo dùng mật khẩu giả):

```
15:10:50.022 [server] SEND LOGIN|alice|secret1
15:10:50.024 [server] RECV LOGIN_OK|1200|1009
```

Demo: chạy server ở một terminal, mở 2 terminal chạy client (hoặc `nc localhost 5050`) rồi gõ, ví dụ:

```
REGISTER|alice|secret1|1009
LOGIN|alice|secret1
LOGIN|khang|123456
HELLO
```

Trên macOS nếu cổng 5000 bị AirPlay Receiver chiếm, chạy server ở cổng khác, ví dụ `java -jar server/target/chess-server.jar 5050`.

## Tài khoản test (tạm thời, chưa có MySQL)

| Username | Mật khẩu | Id | Rating |
|---|---|---|---|
| khang | 123456 | 1001 | 1500 |
| minh | 123456 | 1002 | 1450 |
| lan | 123456 | 1003 | 1200 |
| anh | 123456 | 1004 | 1320 |
| binh | 123456 | 1005 | 1610 |

Các tài khoản này nằm trong `server/.../auth/InMemoryUserStore.java`, sẽ được thay bằng `UserDao` đọc MySQL. Tài khoản tạo bằng `REGISTER` chỉ sống tới khi tắt server.
