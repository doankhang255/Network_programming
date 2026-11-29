# Online Chess – Giao thức message

Nguồn chuẩn: `Message_list_Online_Chess_ban_ngan.pdf` (bản ngắn, sửa 29/11/2026). Chi tiết phần việc của server và ví dụ: `Message_list_Online_Chess.pdf` (bản đầy đủ; riêng nhóm D lấy trường theo bản ngắn).
Diagram: [`diagrams/4_protocol_design/`](diagrams/4_protocol_design) (vẽ trước khi có message list; chỗ nào khác thì theo message list).
Code: `common/src/main/java/hust/chess/common/protocol/` (`MessageType`, `Messages`, `MessageCodec`, `FieldKind`, `Values`) và `common/.../net/Connection.java`.

## 1. Quy ước

```
TYPE|trường|trường|...\n
```

- Mỗi message là một dòng, tách trường bằng `|`, kết thúc bằng `\n`, UTF-8, gửi qua một kết nối TCP (cổng mặc định 5000).
- **Độ dài dòng** (đã chốt 29/11): message **client gửi** tối đa **1024 ký tự**; dòng dài hơn nhận `ERROR|BAD_FORMAT|type`. Message **server gửi** không bị giới hạn 1024: `ONLINE_LIST` (khoảng 30 bạn online trở lên) và `LEADERBOARD` có thể dài hơn. Client phải đọc được dòng tới **64 KB** (65 536 ký tự).
- `TYPE` viết hoa, phân biệt hoa thường. `\r` ở cuối dòng được bỏ qua (telnet gửi `\r\n`).
- Danh sách: các phần tử cách nhau bằng `|`, các trường trong một phần tử cách nhau bằng `:`. Số phần tử nằm trong trường `count` đứng trước.
- **Id người chơi**: 4 ký tự `[A-Z0-9]`, chọn khi đăng ký, không đổi được, không trùng ai. Không phân biệt hoa thường: server đổi sang chữ hoa (`k7x2` = `K7X2`).
- Client chỉ gửi id của **người kia**; riêng `REGISTER` và `LOGIN` dùng username. Server biết ai gửi qua kết nối.
- Server không gửi lại id của chính người nhận; riêng `LOGIN_OK` trả id để client biết id của mình. Server được gửi kèm tên để client hiển thị.
- **Phòng**: `room = <id trắng>-<id đen>`, ví dụ `1001-1002`, dùng cho mọi cách vào ván. Message trong ván phải đúng phòng mình đang chơi.
- **Bạn bè một chiều**: "bạn của X" là những người X đã thêm; "người theo dõi X" là những người đã thêm X.
- **Log (yêu cầu demo)**: client và server in nguyên văn mọi message, ngay trước khi gửi và ngay sau khi đọc được một dòng, không che mật khẩu. Chỉ in ở một chỗ là class `Connection` (mục 7).

## 2. Message server tự gửi

Có những message server tự gửi, không phải trả lời request của người nhận (cột "Client gửi" ghi `—`), ví dụ `ONLINE_LIST`, `MATCH_FOUND`, `INVITED`, `INVITE_EXPIRED`, `DRAW_OFFERED`. Vì vậy client luôn có một thread đọc socket.

## 3. Danh sách message

"Gửi khi" là state được phép gửi (mục 5); `—` là message server tự gửi.

### A. Tài khoản

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| A1 | `REGISTER\|user\|pass\|id` | CONNECTED | `REGISTER_OK` hoặc `REGISTER_FAIL\|reason`, reason: `USERNAME_TAKEN`, `ID_TAKEN`, `INVALID_USERNAME`, `INVALID_PASSWORD`, `INVALID_ID` |
| A2 | `LOGIN\|user\|pass` | CONNECTED | `LOGIN_OK\|rating\|id` hoặc `LOGIN_FAIL\|reason`, reason: `WRONG_CREDENTIALS`, `ALREADY_ONLINE` |

- A1: user 3–16 ký tự `[A-Za-z0-9_]`; pass 4–32 ký tự, không chứa `|` `:` `;`; rating ban đầu 1200. Đăng ký xong vẫn ở CONNECTED, phải `LOGIN`. Server kiểm tra theo thứ tự: username, password, id, username trùng, id trùng.
- A2: thành công thì CONNECTED → IDLE, mọi người online nhận `ONLINE_LIST` mới. Tài khoản đang online ở nơi khác thì **từ chối** (`ALREADY_ONLINE`), không đá phiên cũ.

### B. Online, bạn bè, xếp hạng

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| B1 | — | — | `ONLINE_LIST\|total\|count\|friend\|…`, friend = `id:name:rating:status`, status: `IDLE`, `SEARCHING`, `PLAYING`. Không có bạn online: `ONLINE_LIST\|total\|0` |
| B2 | `ADD_FRIEND\|id` | IDLE | `ADD_FRIEND_OK\|id\|name` hoặc `ADD_FRIEND_FAIL\|reason`, reason: `USER_NOT_FOUND`, `SELF_TARGET`, `ALREADY_FRIEND` |
| B3 | `LEADERBOARD` | IDLE | `LEADERBOARD\|myRank\|count\|row\|…`, row = `rank:id:name:rating` |

- B1: `total` = số người online trên server; danh sách = bạn của người nhận đang online. Gửi khi: người nhận vừa đăng nhập; có người vào hoặc ra (gửi cho tất cả, vì total đổi); một người đổi trạng thái (gửi cho người theo dõi); người nhận vừa thêm một bạn đang online. Luôn gửi cả danh sách.
- B2: thêm bạn một chiều, thêm được cả người đang offline.
- B3: top 20 theo rating giảm dần (`count` ≤ 20), kèm hạng của người gửi (có thể > 20). Mỗi người một hạng; bằng điểm thì ai đạt mức đó trước xếp trên.

Ví dụ: `ONLINE_LIST|12|2|1002:bob:1450:IDLE|K7X2:carol:1500:PLAYING`, `LEADERBOARD|35|3|1:1002:bob:1650|2:K7X2:carol:1500|3:2001:dung:1480`.

### C. Ghép trận

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| C1 | `FIND_MATCH\|mode`, mode: `RANDOM`, `RANKED` | IDLE | `FIND_MATCH_OK\|mode`; sau 60 giây chưa ghép được: `MATCH_TIMEOUT\|mode` |
| C2 | — | — | `MATCH_FOUND\|room\|colour\|opponentName\|opponentRating\|mode`, colour: `WHITE`, `BLACK`; mode: `RANKED`, `RANDOM`, `INVITE` |
| C3 | `CANCEL_MATCH` | SEARCHING | `CANCEL_MATCH_OK` |

- C1: vào hàng đợi → SEARCHING, hủy lời mời đang chờ. RANKED: lúc đầu chỉ ghép người lệch tối đa 100 điểm, mỗi 10 giây chờ nới thêm 50.
- C2: gửi cho cả hai, mỗi người một bản → PLAYING. Màu ngẫu nhiên, trắng đi trước. Id đối thủ là nửa còn lại của `room`. Chỉ RANKED tính Elo.
- C3: rời hàng đợi → IDLE. Nếu server vừa ghép xong hoặc vừa hết giờ: client nhận `MATCH_FOUND` hoặc `MATCH_TIMEOUT`, rồi `ERROR|INVALID_STATE|CANCEL_MATCH` cho lệnh hủy.

Ví dụ: alice (1001, 1200) cầm trắng gặp bob (1002, 1450): alice nhận `MATCH_FOUND|1001-1002|WHITE|bob|1450|RANKED`, bob nhận `MATCH_FOUND|1001-1002|BLACK|alice|1200|RANKED`.

### D. Mời bạn

Mỗi người có tối đa 1 lời mời đang chờ (gửi đi hoặc nhận được). Lời mời tự hủy sau 30 giây.

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| D1 | `INVITE\|inviteeId` | IDLE | Người mời: `INVITE_OK\|inviteeId` hoặc `INVITE_FAIL\|reason`, reason: `USER_NOT_FOUND`, `SELF_TARGET`, `NOT_FRIEND`, `OFFLINE`, `BUSY`, `INVITE_PENDING`. Người được mời: `INVITED\|inviterId\|inviterName` |
| D2 | `ACCEPT_INVITE\|inviterId` | IDLE, đang có lời mời | Cả hai: `MATCH_FOUND` (C2), mode `INVITE` |
| D3 | `DECLINE_INVITE\|inviterId` | IDLE, đang có lời mời | Người mời: `INVITE_DECLINED\|inviteeId`. Người từ chối không nhận gì |
| D4 | — | — | `INVITE_EXPIRED\|otherId`, mỗi người một bản; otherId = id của người kia trong lời mời |

- D4 xảy ra khi: hết 30 giây; một bên `LOGOUT`, `FIND_MATCH` hoặc mất kết nối (bên đã thoát không nhận).
- D2/D3 khi không còn lời mời → `ERROR|INVALID_STATE|<type>`.

### E. Thoát

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| E1 | `LOGOUT` | IDLE, SEARCHING | Không trả lời |

Server: rời hàng đợi, hủy lời mời (người kia nhận `INVITE_EXPIRED`), xóa khỏi danh sách online, đóng kết nối, gửi `ONLINE_LIST` cho tất cả. Đang chơi thì phải `RESIGN` trước (`LOGOUT` khi PLAYING → `ERROR|INVALID_STATE|LOGOUT`).

### F. Ván cờ

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| F1 | `MOVE\|room\|move`, ví dụ `e2e4`; phong cấp `e7e8q` (q, r, b, n); nhập thành ghi nước của vua (`e1g1`) | PLAYING | Cả hai: `MOVED\|room\|move\|board\|turn`, board = FEN, turn: `WHITE`, `BLACK`. Người đi: `MOVE_REJECTED\|room\|reason`, reason: `NOT_YOUR_TURN`, `ILLEGAL_MOVE` |
| F2 | — | — | `GAME_OVER\|room\|result\|reason\|ratingChange`, result: `WHITE_WIN`, `BLACK_WIN`, `DRAW`; reason: `CHECKMATE`, `RESIGN`, `DISCONNECT` (có người thắng), `STALEMATE`, `AGREED`, `DRAW_RULE` (hòa); ratingChange: `+12`, `-12`, `0` |
| F3 | `OFFER_DRAW\|room` | PLAYING | Đối thủ: `DRAW_OFFERED\|room` |
| F4 | `ACCEPT_DRAW\|room` | PLAYING, đối thủ đang đề nghị | Cả hai: `GAME_OVER` (F2), `DRAW`, `AGREED` |
| F5 | `DECLINE_DRAW\|room` | PLAYING, đối thủ đang đề nghị | Người đề nghị: `DRAW_DECLINED\|room` |
| F6 | `RESIGN\|room` | PLAYING | Cả hai: `GAME_OVER` (F2), reason `RESIGN` |

- F1: đi khi đối thủ đang đề nghị hòa = từ chối hòa. Chiếu hết, hết nước đi hoặc gặp luật hòa → `GAME_OVER`.
- F2: cả hai → IDLE. Mỗi người nhận điểm thay đổi của mình (chỉ RANKED khác 0). Mất kết nối khi đang chơi = thua. `DRAW_RULE`: lặp thế cờ 3 lần, không đủ quân chiếu hết, 50 nước không ăn quân và không đi tốt.
- F3: mỗi lúc một đề nghị, mỗi người tối đa 3 lần mỗi ván. F6: đóng cửa sổ ván giữa chừng cũng gửi `RESIGN` (không có `LEAVE_GAME`).
- Message trong ván mà sai phòng, hoặc đến sau khi ván đã kết thúc → `ERROR|INVALID_STATE|<type>`.

Ví dụ: `MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK`, `GAME_OVER|1001-1002|WHITE_WIN|DISCONNECT|+26`.

### G. Lỗi

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| G1 | (dòng sai) | Mọi lúc | `ERROR\|code\|type`, code: `BAD_FORMAT`, `INVALID_STATE` |

- `BAD_FORMAT`: không tách được trường, loại message không tồn tại, sai chiều (client gửi message của server), sai số trường, trường sai mẫu, dòng dài quá 1024 ký tự.
- `INVALID_STATE`: sai trạng thái, sai room, hoặc điều kiện không còn (lời mời, đề nghị hòa đã hết).
- `type` = phần trước dấu `|` đầu tiên của dòng bị lỗi; dòng rỗng thì để trống (`ERROR|BAD_FORMAT|`).
- Sau lỗi, trạng thái không đổi, kết nối vẫn mở.
- Ranh giới: `ERROR` khi server không đọc được message hoặc message không được gửi lúc này; `_FAIL` / `_REJECTED` khi đọc được, được phép gửi, nhưng yêu cầu không thực hiện được.

Ví dụ: `REGISTER|alice` → `ERROR|BAD_FORMAT|REGISTER`; `REGISTER|al|pass1|1001` → `REGISTER_FAIL|INVALID_USERNAME`; `MOVE|1001-1002|z9` → `ERROR|BAD_FORMAT|MOVE`; `MOVE` khi IDLE → `ERROR|INVALID_STATE|MOVE`; `HELLO` → `ERROR|BAD_FORMAT|HELLO`.

## 4. Kiểm tra trường khi parse

`MessageCodec` kiểm tra mọi dòng theo thứ tự dưới đây; sai ở bước nào cũng là `ERROR|BAD_FORMAT|type`. Client cũng dùng cùng bộ kiểm tra cho message nhận từ server.

1. Dòng không rỗng và không quá 1024 ký tự (dòng client gửi; dòng server gửi tối đa 64 KB).
2. `TYPE` tồn tại và được gửi theo chiều này.
3. Đúng số trường. Với danh sách: đúng số phần tử theo `count`.
4. Không trường nào chứa `|` hoặc ký tự điều khiển.
5. Mỗi trường đúng mẫu:

| Trường | Mẫu |
|---|---|
| id | `[A-Za-z0-9]{4}`, đổi sang chữ hoa |
| room | `<id>-<id>`, hai id khác nhau, đổi sang chữ hoa |
| user, pass, id của REGISTER/LOGIN | không kiểm tra lúc parse; handler trả `REGISTER_FAIL` / `LOGIN_FAIL` |
| name | `[A-Za-z0-9_]{3,16}` |
| mode (FIND_MATCH) | `RANDOM`, `RANKED` |
| move | `[a-h][1-8][a-h][1-8][qrbn]?` |
| board | FEN: 8 hàng, mỗi hàng 8 ô, bên đi, nhập thành, bắt tốt qua đường, hai bộ đếm (chỉ kiểm tra định dạng) |
| rating, total, count | số nguyên ≥ 0 |
| rank, myRank | số nguyên ≥ 1 |
| ratingChange | `0`, `+N` hoặc `-N` |
| các giá trị cố định (status, colour, result, reason…) | đúng một trong các giá trị ở mục 3 |

6. Kiểm tra chéo: `ONLINE_LIST` có total ≥ count; `LEADERBOARD` có count ≤ 20; `GAME_OVER`: result `DRAW` đi với reason hòa, `WHITE_WIN` / `BLACK_WIN` đi với reason có người thắng.

## 5. Trạng thái người chơi

```
CONNECTED --LOGIN ok--> IDLE --FIND_MATCH--> SEARCHING --MATCH_FOUND--> PLAYING
                        IDLE --ACCEPT_INVITE / lời mời được nhận--> PLAYING
SEARCHING --CANCEL_MATCH / MATCH_TIMEOUT--> IDLE;   PLAYING --GAME_OVER--> IDLE
```

| Message | CONNECTED | IDLE | SEARCHING | PLAYING |
|---|:-:|:-:|:-:|:-:|
| REGISTER, LOGIN | ✓ | | | |
| ADD_FRIEND, LEADERBOARD, FIND_MATCH, INVITE, ACCEPT_INVITE, DECLINE_INVITE | | ✓ | | |
| CANCEL_MATCH | | | ✓ | |
| LOGOUT | | ✓ | ✓ | |
| MOVE, OFFER_DRAW, ACCEPT_DRAW, DECLINE_DRAW, RESIGN | | | | ✓ |

Ô trống → `ERROR|INVALID_STATE|type`. Bảng này nằm trong `server/.../dispatch/StateTable.java` và được kiểm tra trước mọi handler. Các điều kiện bảng không thấy được (đang có lời mời, đối thủ đang đề nghị hòa, đúng phòng) do Lobby / game room kiểm tra, cũng trả `INVALID_STATE`.

## 6. Xử lý trên server

Theo mục "Xử lý đồng thời" của bản đầy đủ:

- Mỗi kết nối có một reader thread. Reader thread đọc một dòng qua `Connection` (dòng được in ra), parse (mục 4, sai → `ERROR|BAD_FORMAT|type`), kiểm tra trạng thái (mục 5, sai → `ERROR|INVALID_STATE|type`).
- Dữ liệu dùng chung (tài khoản, danh sách online, hàng đợi ghép trận, lời mời, các phòng đang mở) do một Lobby thread giữ (`server/.../lobby/Lobby.java`) và xử lý lần lượt qua hàng đợi; chỉ Lobby thread gửi `ONLINE_LIST`. Request nhóm A–E được bỏ vào hàng đợi đó, và Lobby kiểm tra trạng thái lần nữa trên thread của nó (nên `CANCEL_MATCH` đến sau `MATCH_FOUND` nhận `ERROR|INVALID_STATE|CANCEL_MATCH`). Bộ hẹn giờ (60 giây ghép trận, 30 giây lời mời, quét hàng đợi mỗi 5 giây) hết giờ thì chỉ bỏ một việc vào hàng đợi của Lobby.
- Mỗi phòng có một lock (`server/.../game/GameRoom.java`); mọi message của ván (nhóm F) và việc xử lý mất kết nối khi đang chơi đều chạy trong lock đó. Phòng không bao giờ chờ Lobby: hết ván, phòng gửi `GAME_OVER` rồi bỏ một việc vào hàng đợi của Lobby để gửi `ONLINE_LIST` và xóa phòng.
- Message gửi đi được kiểm tra rồi xếp vào hàng đợi của kết nối; writer thread ghi ra socket qua `Connection` (in ra ngay trước khi ghi), nên Lobby hay phòng không bao giờ phải chờ mạng.

## 7. Log message (class `Connection`)

`common/src/main/java/hust/chess/common/net/Connection.java` là chỗ duy nhất client và server đọc/ghi socket:

- `writeLine`: in `SEND <dòng>` rồi mới ghi.
- `readLine`: đọc xong in `RECV <dòng>` rồi mới trả dòng cho bên gọi.

Định dạng: `giờ [bên kia] SEND|RECV <message nguyên văn>`. Sau khi đăng nhập, server ghi thêm id và tên vào tên kết nối:

```
15:10:50.023 [client-2] RECV LOGIN|alice|secret1
15:10:50.024 [client-2 1009/alice] SEND LOGIN_OK|1200|1009
15:10:50.024 [client-1 1002/minh] SEND ONLINE_LIST|2|0
```

Dòng dài quá 1024 ký tự được in phần đầu (1024 ký tự) kèm ghi chú `[N characters, the rest was dropped]`, vì phần sau không được giữ lại.

## 8. Trạng thái code (29/11/2026)

| Phần | Trạng thái |
|---|---|
| Toàn bộ message A1–G1: kiểu, số trường, chiều gửi, kiểm tra trường, builder có kiểu (`Messages`) | xong, có test |
| `Connection` in mọi message | xong, dùng ở client và server |
| Bảng state, `ERROR\|BAD_FORMAT`, `ERROR\|INVALID_STATE` | xong |
| A1, A2, E1, mất kết nối | xong, trong Lobby thread (tài khoản sau interface `UserStore`, bản trong bộ nhớ) |
| B1 `ONLINE_LIST` đủ 4 trường hợp, B2 bạn bè một chiều (sau interface `FriendStore`, bản trong bộ nhớ), B3 bảng xếp hạng | xong |
| C1–C3 ghép trận RANDOM / RANKED, `MATCH_TIMEOUT`, `CANCEL_MATCH`; C2 `MATCH_FOUND` | xong |
| D1–D4 mời bạn, hết hạn 30 giây, hủy khi LOGOUT / FIND_MATCH / mất kết nối | xong |
| F2–F6: `GAME_OVER` (mỗi người một bản), Elo K=32 chỉ cho RANKED, cầu hòa (tối đa 3 lần), xin thua, mất kết nối = thua | xong |
| F1 `MOVE`: đúng lượt, nước hợp lệ, `MOVED` cho cả hai, đi khi đối thủ đang đề nghị hòa = từ chối hòa; `GAME_OVER` khi chiếu hết (`CHECKMATE`), hết nước đi (`STALEMATE`), lặp thế cờ 3 lần / không đủ quân / 50 nước (`DRAW_RULE`) | xong, luật cờ bằng thư viện chesslib 1.3.4 (`ChesslibRules`, sau interface `ChessRules`) |
| MySQL (`UserDao`, bảng `friends`) | **TODO** (phần của Triều): viết bản MySQL của `UserStore` và `FriendStore` |

Thời gian của Lobby rút ngắn được khi demo: `java -jar server/target/chess-server.jar 5050 --scan=1 --widen=2 --match-timeout=12 --invite-timeout=6`. Hướng dẫn chạy và kịch bản demo đầy đủ: `Huong_dan_chay_demo.pdf`.

## 9. Ví dụ một phiên

bob (id 1002, rating 1450) đã đăng nhập từ trước và chưa thêm ai làm bạn. `A>` là alice gửi, `A<` là alice nhận; `B>` / `B<` tương tự cho bob.

```
A> REGISTER|alice|secret1|1002
A< REGISTER_FAIL|ID_TAKEN
A> REGISTER|alice|secret1|1001
A< REGISTER_OK
A> LOGIN|alice|secret1
A< LOGIN_OK|1200|1001
A< ONLINE_LIST|2|0
B< ONLINE_LIST|2|0
A> ADD_FRIEND|1002
A< ADD_FRIEND_OK|1002|bob
A< ONLINE_LIST|2|1|1002:bob:1450:IDLE
A> INVITE|1002
A< INVITE_OK|1002
B< INVITED|1001|alice
B> ACCEPT_INVITE|1001
A< MATCH_FOUND|1001-1002|WHITE|bob|1450|INVITE
B< MATCH_FOUND|1001-1002|BLACK|alice|1200|INVITE
A< ONLINE_LIST|2|1|1002:bob:1450:PLAYING
A> MOVE|1001-1002|e2e4
A< MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK
B< MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK
A> MOVE|1001-1002|d2d4
A< MOVE_REJECTED|1001-1002|NOT_YOUR_TURN
B> OFFER_DRAW|1001-1002
A< DRAW_OFFERED|1001-1002
A> DECLINE_DRAW|1001-1002
B< DRAW_DECLINED|1001-1002
B> RESIGN|1001-1002
A< GAME_OVER|1001-1002|WHITE_WIN|RESIGN|0
B< GAME_OVER|1001-1002|WHITE_WIN|RESIGN|0
A< ONLINE_LIST|2|1|1002:bob:1450:IDLE
A> LOGOUT
B< ONLINE_LIST|1|0
```

## 10. Chỗ tài liệu còn mơ hồ và cách đã chọn

1. **Dòng server → client dài hơn 1024 ký tự** (đã chốt 29/11: cách 1): `ONLINE_LIST` có khoảng 30 bạn online trở lên sẽ vượt 1024. Giới hạn 1024 chỉ áp cho dòng client gửi; dòng server gửi tối đa 64 KB và luôn gửi cả danh sách như đặc tả. Không giới hạn số bạn hiển thị, không gửi phần thay đổi.
2. **`type` trong ERROR khi dòng là rác**: chỉ trả lại phần trước `|` nếu nó gồm chữ, số, `_` và dài tối đa 32 ký tự; ngược lại để trống. Không bao giờ trả lại nguyên một dòng rác dài.
3. **Mật khẩu "không chứa `| : ;`"**: chưa rõ dấu `;` là ký tự cấm hay dấu câu; chọn cấm cả ba.
4. **Hoa thường của id**: chuẩn hóa ngay lúc parse, nên mọi id và room trong server đều là chữ hoa. Id trong `REGISTER` được chuẩn hóa sau khi kiểm tra hợp lệ.
5. **Username**: hiện so khớp phân biệt hoa thường (`Alice` khác `alice`). Nếu cột `username` trong MySQL dùng collation không phân biệt hoa thường thì hai bên sẽ khác nhau; cần chốt khi viết `UserDao`.
6. **`\r` cuối dòng và dòng rỗng**: bỏ `\r` cuối dòng. Dòng rỗng (kể cả chỉ có `\r`) trả `ERROR|BAD_FORMAT|` đúng như G1, không lặng lẽ bỏ qua như code cũ.
7. **`ratingChange`**: số 0 viết là `0`; `+0` và số dương không có dấu `+` bị coi là sai mẫu.
8. **FEN trong `MOVED`**: lấy bằng `getFen(true, true)` của chesslib: ô bắt tốt qua đường chỉ được ghi khi thật sự bắt được, nên sau `e2e4` là `... b KQkq - 0 1`, đúng như ví dụ của bản đầy đủ. Phong cấp phải có chữ quân (`e7e8` không có chữ là `ILLEGAL_MOVE`).
9. **Danh sách message**: lấy đúng theo bản ngắn, không thêm, không bớt (không có `LIST_ONLINE`, `PING`/`PONG`; PING để sau như mục "Còn cần chốt" của bản đầy đủ).
10. **Cổng mặc định 5000**: hai file không nói; giữ như khung code cũ, đổi được bằng tham số dòng lệnh.
11. **`TYPE` phân biệt hoa thường**: hai file không nói; `login|...` bị coi là loại không tồn tại (`ERROR|BAD_FORMAT|login`).
12. **Thứ tự trong `ONLINE_LIST`**: không nói; bạn được sắp theo id.
13. **Hai lần `ONLINE_LIST` khi `FIND_MATCH` ghép được ngay**: người theo dõi nhận một bản lúc người kia vào SEARCHING (C1 bước 4) và một bản lúc cả hai vào PLAYING (C2), đúng từng bước của đặc tả. Một người theo dõi cả hai người chơi chỉ nhận một bản cho C2.
14. **`FIND_MATCH` khi có lời mời đang chờ**: trả `INVITE_EXPIRED` trước (C1 bước 1), rồi `FIND_MATCH_OK`.
15. **Thứ tự kiểm tra lỗi của `INVITE`**: theo thứ tự liệt kê trong đặc tả: `USER_NOT_FOUND`, `SELF_TARGET`, `NOT_FRIEND`, `OFFLINE`, `BUSY`, `INVITE_PENDING`. "Có lời mời đang chờ" tính cả lời mời mình nhận được.
16. **Màu quân và phòng**: người thứ nhất (người chờ lâu hơn / người mời) được chọn màu ngẫu nhiên 50/50; phòng luôn là `<id trắng>-<id đen>`.
17. **Elo**: K=32, làm tròn điểm thay đổi của người cầm trắng, người cầm đen nhận số đối, nên tổng không đổi (khớp các ví dụ +26, +10/−10, −6/+6 của bản đầy đủ). Hòa trong ván RANKED cũng tính Elo.
18. **RANKED ghép cặp**: duyệt từ người chờ lâu nhất, chọn người có rating gần nhất trong khoảng của người chờ lâu hơn; bằng nhau thì chọn người vào trước.
19. **Tài khoản test `an`** (2 ký tự) vi phạm luật username 3–16 ký tự nên server không gửi được `LEADERBOARD` có tên này; đã đổi thành `anh`.
