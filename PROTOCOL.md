# Online Chess – Giao thức message

Nguồn: message list của nhóm (bản đầy đủ 28/11/2026, hướng dẫn test từng message 30/11/2026) và góp ý của cô ngày 06/12/2026. Các file PDF đó không còn lưu trong repo: file này là đặc tả chuẩn, khớp với code.
Diagram: [`diagrams/4_protocol_design/`](diagrams/4_protocol_design) (cập nhật theo file này ngày 13/12/2026).
Code: `common/src/main/java/hust/chess/common/protocol/` (`MessageType`, `Messages`, `MessageCodec`, `FieldKind`, `Values`) và `common/.../net/Connection.java`.

## 1. Quy ước

```
TYPE|trường|trường|...\n
```

- Mỗi message là một dòng, tách trường bằng `|`, kết thúc bằng `\n`, UTF-8, gửi qua một kết nối TCP (cổng mặc định 5000).
- **Độ dài dòng**: message **client gửi** tối đa **1024 ký tự**; dòng dài hơn nhận `ERROR|BAD_FORMAT|type`. Message **server gửi** không bị giới hạn 1024: `ONLINE_LIST` (khi có nhiều người online) có thể dài hơn. Client phải đọc được dòng tới **64 KB** (65 536 ký tự).
- `TYPE` viết hoa, phân biệt hoa thường. `\r` ở cuối dòng được bỏ qua (telnet gửi `\r\n`).
- Danh sách: các phần tử cách nhau bằng `|`, các trường trong một phần tử cách nhau bằng `:`. Số phần tử nằm trong trường `count` đứng trước.
- **Id người chơi**: 4 ký tự `[A-Z0-9]`, **server cấp ngẫu nhiên** khi đăng ký (trả trong `REGISTER_OK`), người chơi không tự chọn, không đổi được, không trùng ai. Không phân biệt hoa thường: server đổi sang chữ hoa (`k7x2` = `K7X2`).
- **Username** không phân biệt hoa thường (`Alice` = `alice`, cả lúc đăng ký và đăng nhập); tên hiển thị giữ đúng kiểu chữ lúc đăng ký. Mật khẩu phân biệt hoa thường.
- Client chỉ gửi id của **người kia**; riêng `REGISTER` và `LOGIN` dùng username. Server biết ai gửi qua kết nối. Người chơi chọn người kia bằng cách bấm vào tên trong `ONLINE_LIST` hoặc bảng xếp hạng (riêng `ADD_FRIEND` cho người đang offline thì gõ id họ đưa).
- Server xác định người gửi qua socket. Người chơi lấy ID của đối thủ từ tên trong danh sách online.
- **Phòng** dùng mã do server cấp, ví dụ `R00000001`. Mã không lặp trong một phiên server trước khi hết không gian 32 bit. Sau restart, tra lịch sử bằng game_id hoặc match_uuid.
- **Bạn bè hai chiều**. Chỉ khi người nhận đồng ý thì hai bên có cờ Y và được mời chơi.
- **Log (yêu cầu demo)**: client và server in nguyên văn mọi message, ngay trước khi gửi và ngay sau khi đọc được một dòng, không che mật khẩu. Chỉ in ở một chỗ là class `Connection` (mục 7).

## 2. Message server tự gửi

Có những message server tự gửi, không phải trả lời request của người nhận (cột "Client gửi" ghi `—`), ví dụ `ONLINE_LIST`, `MATCH_FOUND`, `INVITED`, `INVITE_EXPIRED`, `DRAW_OFFERED`. Vì vậy client luôn có một thread đọc socket.

## 3. Danh sách message

"Gửi khi" là state được phép gửi (mục 5); `—` là message server tự gửi.

### A. Tài khoản

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| A1 | `REGISTER\|user\|pass` | CONNECTED | `REGISTER_OK\|id` hoặc `REGISTER_FAIL\|reason`, reason: `USERNAME_TAKEN`, `INVALID_USERNAME`, `INVALID_PASSWORD` |
| A2 | `LOGIN\|user\|pass` | CONNECTED | `LOGIN_OK\|rating\|id` hoặc `LOGIN_FAIL\|reason`, reason: `WRONG_CREDENTIALS`, `ALREADY_ONLINE` |

- A1: user 3–16 ký tự `[A-Za-z0-9_]`, không phân biệt hoa thường (đã có `alice` thì `Alice` nhận `USERNAME_TAKEN`); pass 4–32 ký tự, không chứa `|`; rating ban đầu 1200. Server sinh id ngẫu nhiên 4 ký tự `[A-Z0-9]`, trùng id đã có thì sinh lại. Đăng ký xong vẫn ở CONNECTED, phải `LOGIN`. Gửi thừa trường (ví dụ `REGISTER|alice|secret1|1009`) → `ERROR|BAD_FORMAT|REGISTER`.
- A2: thành công thì CONNECTED → IDLE, mọi người online nhận `ONLINE_LIST` mới. Tài khoản đang online ở nơi khác thì **từ chối** (`ALREADY_ONLINE`), không đá phiên cũ.

Ví dụ: `REGISTER|alice|secret1` → `REGISTER_OK|1001`; `REGISTER|Alice|abc123` → `REGISTER_FAIL|USERNAME_TAKEN`; `LOGIN|ALICE|secret1` → `LOGIN_OK|1200|1001`.

### B. Online, bạn bè, xếp hạng

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| B1 | — | — | `ONLINE_LIST\|count\|player\|…`, player = `id:name:rating:status:friend`, status: `IDLE`, `SEARCHING`, `PLAYING`; friend: `Y` (hai bên đã xác nhận kết bạn), `N`. Không có ai khác online: `ONLINE_LIST\|0` |
| B2 | ADD_FRIEND\|id | IDLE, PLAYING | FRIEND_SENT\|id cho bên gửi, FRIEND_REQUEST\|id\|name cho bên nhận. ADD_FRIEND_FAIL\|USER_NOT_FOUND, SELF_TARGET hoặc ALREADY_FRIEND nếu không hợp lệ. |
| B2a | ACCEPT_FRIEND\|senderId | IDLE, SEARCHING, PLAYING | ADD_FRIEND_OK\|id\|name và ONLINE_LIST cho cả hai nếu cả hai online |
| B2b | DECLINE_FRIEND\|senderId | IDLE, SEARCHING, PLAYING | FRIEND_DECLINED\|otherId cho mỗi bên đang online |
| B3 | `LEADERBOARD` | IDLE | `LEADERBOARD\|myRank\|count\|row\|…`, row = `rank:id:name:rating` |

- B1: mọi người đang online trừ người nhận; bạn của người nhận đứng trước, rồi đến người khác, mỗi nhóm xếp theo tên (không phân biệt hoa thường). Gửi khi: (1) người nhận vừa đăng nhập; (2) có người đăng nhập, `LOGOUT`, mất kết nối hoặc đổi trạng thái (IDLE, SEARCHING, PLAYING) → gửi cho **mọi người** đang online; (3) hai bên xác nhận kết bạn khi cùng online → gửi lại cho cả hai. Luôn gửi cả danh sách. Danh sách bạn của mỗi người được đọc một lần lúc LOGIN và giữ trong RAM (không đọc database mỗi lần gửi).
- B2 lưu một dòng friends(A,B) cho yêu cầu đang chờ. B đăng nhập lại sẽ nhận yêu cầu chưa xử lý. Chấp nhận thêm dòng (B,A), từ chối xóa dòng chờ. Hai yêu cầu chéo không tự động kết bạn. Gửi trùng khi còn chờ hoặc trả lời yêu cầu đã hết hiệu lực trả ERROR|INVALID_STATE|type.
- B3: top 20 theo rating giảm dần (`count` ≤ 20), kèm hạng của người gửi (có thể > 20). Mỗi người một hạng; bằng điểm thì ai đạt mức đó trước xếp trên.

Ví dụ: `ONLINE_LIST|2|1002:bob:1450:IDLE:Y|K7X2:carol:1500:PLAYING:N`, `LEADERBOARD|35|3|1:1002:bob:1650|2:K7X2:carol:1500|3:2001:dung:1480`.

### C. Ghép trận

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| C1 | `FIND_MATCH\|mode`, mode: `RANDOM`, `RANKED` | IDLE | `FIND_MATCH_OK\|mode`; sau 60 giây chưa ghép được: `MATCH_TIMEOUT\|mode` |
| C2 | — | — | `MATCH_FOUND\|room\|colour\|opponentName\|opponentRating\|mode\|clock`, colour: `WHITE`, `BLACK`; mode: `RANKED`, `RANDOM`, `INVITE`; clock = số giây mỗi bên (600) |
| C3 | `CANCEL_MATCH` | SEARCHING | `CANCEL_MATCH_OK` |

- RANDOM: Khi đủ hai người, server chờ 500 ms để nhận thêm người. Server giữ người chờ lâu nhất ở đầu danh sách, xáo trộn những người còn lại rồi ghép từng cặp. Nếu lẻ, người còn lại giữ thời điểm vào hàng đợi ban đầu. Hủy tìm hoặc ngắt kết nối trước khi ghép sẽ loại người chơi khỏi lượt này.
- C1: kết thúc mọi lời mời của người này, gửi đi và nhận được (người kia nhận `INVITE_EXPIRED|id|SEARCHING`; người tìm trận không nhận, `FIND_MATCH_OK` là đủ), vào hàng đợi → SEARCHING, `ONLINE_LIST` cho mọi người. RANKED: lúc đầu chỉ ghép người lệch tối đa 100 điểm, mỗi 10 giây chờ nới thêm 50.
- C2: gửi cho cả hai, mỗi người một bản → PLAYING, rồi một `ONLINE_LIST` cho mọi người. Màu ngẫu nhiên, trắng đi trước. Client tra ID theo tên đối thủ trong ONLINE_LIST. Chỉ RANKED tính Elo. Đồng hồ: mỗi bên 10 phút, không cộng giờ; đồng hồ chạy sau nước đầu của trắng; trắng không đi nước đầu trong 30 giây thì ván bị hủy (F2, `ABORTED`).
- C3: rời hàng đợi → IDLE. Nếu server vừa ghép xong hoặc vừa hết giờ: client nhận `MATCH_FOUND` hoặc `MATCH_TIMEOUT`, rồi `ERROR|INVALID_STATE|CANCEL_MATCH` cho lệnh hủy.

Ví dụ: alice (1001, 1200) cầm trắng gặp bob (1002, 1450): alice nhận `MATCH_FOUND|R00000001|WHITE|bob|1450|RANKED|600`, bob nhận `MATCH_FOUND|R00000001|BLACK|alice|1200|RANKED|600`.

### D. Tạo phòng và mời chơi

Chỉ bạn bè đã xác nhận mới mời được nhau. Mỗi người sở hữu tối đa một phòng chờ, gửi một lời mời chơi và có thể nhận nhiều lời mời. Mỗi lời mời có timer riêng, mặc định 30 giây. Swing hiện thông báo ngắn ở trên và lưu từng lời mời trong chuông cùng yêu cầu kết bạn. Chỉ lời mời chơi có đếm ngược.

Chủ phòng vẫn ở IDLE, có thể nhận lời mời khác. Phải đóng phòng trước khi tìm RANDOM hoặc RANKED. Từ chối, hết hạn hoặc rút lời mời giữ phòng chờ. Đóng phòng hủy lời đang gửi với CANCELLED. Thoát hoặc mất kết nối xóa phòng chờ và gửi LEFT. Mời chéo dùng phòng của người mời trước. Khi chơi, server bỏ cả hai phòng chờ và dùng mã phòng đã chọn cho GameRoom.

ConsoleClient vẫn dùng được dạng mời nhanh cũ, bỏ trường room trong D1, D2, D3, D5 và INVITED khi chủ lời mời chưa tạo phòng. Server cấp mã khi bắt đầu ván. Phòng đã tạo yêu cầu đúng mã trong cả bốn lệnh. Sai mã, sai chủ hoặc lời mời không còn hiệu lực trả ERROR|INVALID_STATE|type.

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| D0 | CREATE_ROOM | IDLE, chưa có phòng hay lời mời gửi đi | CREATE_ROOM_OK\|room hoặc CREATE_ROOM_FAIL\|BUSY |
| D0b | CLOSE_ROOM\|room | IDLE, chủ phòng | CLOSE_ROOM_OK\|room |
| D1 | `INVITE\|room\|inviteeId` | IDLE | Người mời: `INVITE_OK\|inviteeId` hoặc `INVITE_FAIL\|reason`, reason theo thứ tự kiểm tra: `USER_NOT_FOUND`, `SELF_TARGET`, `NOT_FRIEND`, `OFFLINE`, `INVITE_PENDING`, `BUSY`. Người được mời: `INVITED\|room\|inviterId\|inviterName` |
| D2 | `ACCEPT_INVITE\|room\|inviterId` | IDLE, đang có lời mời | Cả hai: `MATCH_FOUND` (C2), mode `INVITE` |
| D3 | `DECLINE_INVITE\|room\|inviterId` | IDLE, đang có lời mời | Người mời: `INVITE_DECLINED\|inviteeId`. Người từ chối không nhận gì |
| D4 | — | — | `INVITE_EXPIRED\|otherId\|reason`; otherId = id của người kia trong lời mời; reason: `TIMEOUT`, `ACCEPTED_OTHER`, `CANCELLED`, `SEARCHING`, `LEFT` |
| D5 | `CANCEL_INVITE\|room\|inviteeId` | IDLE, đang mời người đó | Người mời: `CANCEL_INVITE_OK\|inviteeId`. Người được mời: `INVITE_EXPIRED\|inviterId\|CANCELLED` |

- D1: `NOT_FRIEND` = hai người chưa xác nhận kết bạn; `INVITE_PENDING` = mình đã có một lời mời gửi đi đang chờ (kể cả mời lại đúng người đó); `BUSY` = người kia đang SEARCHING hoặc PLAYING. Người kia đang có lời mời khác vẫn nhận thêm được.
- D1, mời chéo: A mời B trong lúc lời mời của B gửi A còn chờ → ván bắt đầu luôn: cả hai nhận `MATCH_FOUND` (mode `INVITE`), A không nhận `INVITE_OK`.
- D2: một người nhận lời mời của X → `MATCH_FOUND` cho hai người; **mọi lời mời khác** có dính tới một trong hai người đều kết thúc, người còn lại của mỗi lời mời nhận `INVITE_EXPIRED|id|ACCEPTED_OTHER`. Người vừa nhận lời không nhận `INVITE_EXPIRED` (đã có `MATCH_FOUND`). Người mời X biết lời mời được nhận vì mode = `INVITE` và mỗi người chỉ có 1 lời mời gửi đi.
- D4: `TIMEOUT` = hết 30 giây (cả hai nhận); `ACCEPTED_OTHER` = người kia vừa vào ván khác; `CANCELLED` = người mời rút lời mời (D5); `SEARCHING` = người kia vừa `FIND_MATCH`; `LEFT` = người kia `LOGOUT` hoặc mất kết nối. Trừ `TIMEOUT`, người gây ra không nhận `INVITE_EXPIRED`.
- D2/D3/D5 khi lời mời không còn → `ERROR|INVALID_STATE|<type>`.

Ví dụ multi-invite. Bob, Carol và Dung đều là bạn của Alice và mỗi người đã tạo phòng. Alice nhận ba dòng INVITED với mã khác nhau.

~~~text
INVITED|R00000001|1002|bob
INVITED|R00000002|K7X2|carol
INVITED|R00000003|2001|dung
~~~

Alice gửi ACCEPT_INVITE|R00000002|K7X2. Alice và Carol nhận MATCH_FOUND với cùng R00000002 và màu đối nhau. Bob và Dung nhận INVITE_EXPIRED|1001|ACCEPTED_OTHER. Họ vẫn có thể mời người khác. Nếu Alice gửi tiếp yêu cầu chấp nhận Bob sau khi đã vào ván, server từ chối, không tạo ván thứ hai.

### E. Thoát

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| E1 | `LOGOUT` | IDLE, SEARCHING | Không trả lời |

Server: rời hàng đợi, kết thúc mọi lời mời (người kia nhận `INVITE_EXPIRED|id|LEFT`), xóa khỏi danh sách online, đóng kết nối, gửi `ONLINE_LIST` cho tất cả. Đang chơi thì phải `RESIGN` trước (`LOGOUT` khi PLAYING → `ERROR|INVALID_STATE|LOGOUT`).

### F. Ván cờ

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| F1 | `MOVE\|room\|move`, ví dụ `e2e4`; phong cấp `e7e8q` (q, r, b, n); nhập thành ghi nước của vua (`e1g1`) | PLAYING | Cả hai: `MOVED\|room\|move\|board\|whiteMs\|blackMs`, board = FEN sau nước đi (trường thứ 2 của FEN, `w`/`b`, là bên đi tiếp), whiteMs/blackMs = mili giây còn lại của mỗi bên. Người đi: `MOVE_REJECTED\|room\|reason`, reason: `NOT_YOUR_TURN`, `ILLEGAL_MOVE` |
| F2 | — | — | `GAME_OVER\|room\|result\|reason\|ratingChange`, result: `WHITE_WIN`, `BLACK_WIN`, `DRAW`, `ABORTED`; reason: `CHECKMATE`, `RESIGN`, `DISCONNECT`, `TIMEOUT` (có người thắng), `STALEMATE`, `AGREED`, `DRAW_RULE` (hòa), `NO_FIRST_MOVE` (hủy); ratingChange: `+12`, `-12`, `0` |
| F3 | `OFFER_DRAW\|room` | PLAYING | Đối thủ nhận `DRAW_OFFERED\|room`. Nếu đối thủ đã đề nghị, cả hai nhận `GAME_OVER` với `DRAW`, `AGREED`. |
| F4 | `ACCEPT_DRAW\|room` | PLAYING, đối thủ đang đề nghị | Cả hai: `GAME_OVER` (F2), `DRAW`, `AGREED` |
| F5 | `DECLINE_DRAW\|room` | PLAYING, đối thủ đang đề nghị | Người đề nghị: `DRAW_DECLINED\|room` |
| F6 | `RESIGN\|room` | PLAYING | Cả hai: `GAME_OVER` (F2), reason `RESIGN` |

- F1: (1) kiểm tra đúng lượt; người đi đã hết giờ thì không đi nước này mà ván kết thúc `TIMEOUT`; (2) kiểm tra nước hợp lệ bằng chesslib; (3) trừ thời gian người đi đã dùng (nước đầu của trắng không tính giờ), bắt đầu tính giờ cho đối thủ; (4) `MOVED` cho cả hai; (5) đi khi đối thủ đang đề nghị hòa = từ chối hòa (`DRAW_DECLINED`); (6) chiếu hết, hết nước đi hoặc gặp luật hòa → `GAME_OVER`. Bị từ chối: bàn cờ và lượt không đổi, đồng hồ vẫn chạy.
- Đồng hồ: bên tới lượt hết giờ thì server gửi `GAME_OVER` reason `TIMEOUT` ngay, không chờ nước tiếp theo (kể cả khi đối thủ chỉ còn vua). Trắng không đi nước đầu trong 30 giây kể từ `MATCH_FOUND` → `GAME_OVER|room|ABORTED|NO_FIRST_MOVE|0`, không tính Elo, không ghi vào bảng `games`.
- F1: Server ghi nước đi, FEN và đồng hồ vào `game_moves` trước khi gửi `MOVED`. Ghi thất bại thì hoàn tác nước trên bàn cờ và gửi `ERROR|INVALID_STATE|MOVE`. Xem [hai lớp kiểm tra](docs/luong/message-mysql.md).
- F2: cả hai → IDLE, rồi `ONLINE_LIST` cho mọi người. Mỗi người nhận điểm thay đổi của mình (chỉ RANKED khác 0). Mất kết nối khi đang chơi = thua. `DRAW_RULE`: lặp thế cờ 3 lần, không đủ quân chiếu hết, 50 nước không ăn quân và không đi tốt. Trừ ván bị hủy, ván được ghi vào bảng `games`, cùng transaction với việc cập nhật rating (RANKED).
- F3 cho phép tối đa 3 đề nghị mỗi người mỗi ván. Đề nghị bị từ chối vẫn tính. Gửi lặp đề nghị của chính mình bị từ chối và không tính thêm. Đề nghị chéo được coi là đồng ý hòa.
- Swing khóa trả lời hòa trong khi chờ xác nhận nước đi. Nếu người nhận đi hợp lệ, Swing đóng đề nghị khi nhận `MOVED`. Nước bị từ chối vẫn cho trả lời hòa.
- Khi cả hai xin thua, người có lệnh được server xử lý trước thua. Server chốt một kết quả. Swing ghi log lỗi đến muộn sau khi ván kết thúc.
- F6: đóng cửa sổ ván giữa chừng cũng gửi `RESIGN` (không có `LEAVE_GAME`).
- Message trong ván mà sai phòng, hoặc đến sau khi ván đã kết thúc → `ERROR|INVALID_STATE|<type>`.
- MOVE là yêu cầu. Client khóa bàn cờ sau khi gửi. GameRoom kiểm tra người chơi, phòng, lượt, thời gian và luật. Server lưu nước đi rồi mới phát MOVED cho cả hai. Nếu lưu thất bại, server hoàn tác và trả ERROR. Client giữ nguyên thế cờ khi bị từ chối.
- FEN (Forsyth–Edwards Notation) mô tả vị trí quân, bên đi tiếp, quyền nhập thành, ô bắt tốt qua đường, bộ đếm nửa nước và số nước đầy đủ. Trường thứ hai cho biết lượt nên không cần gửi thêm turn. FEN không chứa đồng hồ hay toàn bộ lịch sử lặp thế.
- Gửi riêng UCI cũng có thể tái tạo thế cờ nếu hai bên đã đồng bộ và cùng áp dụng đúng luật. Ở đây UCI dùng để tô sáng và ghi lịch sử. FEN giúp cả hai nạp trực tiếp kết quả của server, kể cả xe khi nhập thành. Người đi nhận xác nhận, đối thủ nhận nước mới, cả hai nhận cùng đồng hồ.

Ví dụ: `MOVED|R00000001|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|600000|600000` (nước đầu của trắng nên chưa trừ giờ), `GAME_OVER|R00000001|WHITE_WIN|TIMEOUT|+26`, `GAME_OVER|R00000001|ABORTED|NO_FIRST_MOVE|0`.

### G. Lỗi

| Mã | Client gửi | Gửi khi | Server trả |
|---|---|---|---|
| G1 | (dòng sai) | Mọi lúc | `ERROR\|code\|type`, code: `BAD_FORMAT`, `INVALID_STATE` |

- `BAD_FORMAT`: không tách được trường, loại message không tồn tại, sai chiều (client gửi message của server), sai số trường, trường sai mẫu, dòng dài quá 1024 ký tự.
- `INVALID_STATE`: sai trạng thái, sai room, hoặc điều kiện không còn (lời mời, đề nghị hòa đã hết).
- `type` = phần trước dấu `|` đầu tiên của dòng bị lỗi; dòng rỗng thì để trống (`ERROR|BAD_FORMAT|`).
- Sau lỗi, trạng thái không đổi, kết nối vẫn mở.
- Ranh giới: `ERROR` khi server không đọc được message hoặc message không được gửi lúc này; `_FAIL` / `_REJECTED` khi đọc được, được phép gửi, nhưng yêu cầu không thực hiện được.

Ví dụ: `REGISTER|alice` → `ERROR|BAD_FORMAT|REGISTER`; `REGISTER|al|pass1` → `REGISTER_FAIL|INVALID_USERNAME`; `MOVE|R00000001|z9` → `ERROR|BAD_FORMAT|MOVE`; `MOVE|R00000001|e7e4` → `MOVE_REJECTED|R00000001|ILLEGAL_MOVE`; `MOVE` khi IDLE → `ERROR|INVALID_STATE|MOVE`; `HELLO` → `ERROR|BAD_FORMAT|HELLO`.

### G2. Client kiểm tra (cả hai đầu cùng kiểm tra)

Server vẫn kiểm tra lại mọi thứ (client dòng lệnh `--console` gửi được bất kỳ dòng nào). Client Swing kiểm tra trước để không gửi dòng sai, và kiểm tra message nhận về để không hiển thị sai.

| Lớp | Client kiểm tra trước khi gửi | Client kiểm tra khi nhận | Server kiểm tra |
|---|---|---|---|
| Định dạng | `MessageCodec.encodeRequest` kiểm tra từng trường, sai thì không gửi; ô tên/mật khẩu kiểm tra mẫu | `parseServerMessage`; dòng sai → log `!! dòng không đúng giao thức`, bỏ qua | `ERROR\|BAD_FORMAT` |
| Trạng thái | Nút chỉ bật đúng lúc: Mời / Ngẫu nhiên / Xếp hạng khi rảnh; Đăng xuất chỉ ở sảnh; Hủy khi đang tìm hoặc đang mời; bàn cờ khóa khi không phải lượt mình **và sau khi gửi `MOVE`, tới khi nhận `MOVED`/`MOVE_REJECTED`** | Message trong ván (`MOVED`, `MOVE_REJECTED`, `DRAW_*`, `GAME_OVER`) phải đúng room đang mở; `MATCH_FOUND` khi đang chơi, `INVITED` khi không rảnh, `INVITE_EXPIRED` không khớp lời mời nào → bỏ qua, ghi log `!! bỏ qua` | `ERROR\|INVALID_STATE` |
| Nghiệp vụ | Mời: chỉ bật với người `friend = Y` và `IDLE`; bàn cờ chỉ cho đi nước hợp lệ (chesslib), tốt tới hàng cuối thì hỏi quân phong cấp | — | `_FAIL` / `MOVE_REJECTED` |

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
| room | R và 8 chữ số hex. Codec cũng đọc dạng cũ id-id. Server kiểm tra mã với phòng hiện tại. |
| user, pass của REGISTER/LOGIN | không kiểm tra lúc parse; handler trả `REGISTER_FAIL` / `LOGIN_FAIL` |
| name | `[A-Za-z0-9_]{3,16}` |
| mode (FIND_MATCH) | `RANDOM`, `RANKED` |
| move | `[a-h][1-8][a-h][1-8][qrbn]?` |
| board | FEN: 8 hàng, mỗi hàng 8 ô, bên đi, nhập thành, bắt tốt qua đường, hai bộ đếm (chỉ kiểm tra định dạng) |
| rating, count, whiteMs, blackMs | số nguyên ≥ 0 |
| rank, myRank, clock | số nguyên ≥ 1 |
| friend (trong phần tử ONLINE_LIST) | `Y`, `N` |
| ratingChange | `0`, `+N` hoặc `-N` |
| các giá trị cố định (status, colour, result, reason…) | đúng một trong các giá trị ở mục 3 |

6. Kiểm tra chéo: `LEADERBOARD` có count ≤ 20; `GAME_OVER`: result `DRAW` đi với reason hòa, `WHITE_WIN` / `BLACK_WIN` đi với reason có người thắng, `ABORTED` đi với `NO_FIRST_MOVE` và ratingChange `0`.

## 5. Trạng thái người chơi

```
CONNECTED --LOGIN ok--> IDLE --FIND_MATCH--> SEARCHING --MATCH_FOUND--> PLAYING
                        IDLE --ACCEPT_INVITE / lời mời được nhận--> PLAYING
SEARCHING --CANCEL_MATCH / MATCH_TIMEOUT--> IDLE;   PLAYING --GAME_OVER--> IDLE
```

| Message | CONNECTED | IDLE | SEARCHING | PLAYING |
|---|:-:|:-:|:-:|:-:|
| REGISTER, LOGIN | ✓ | | | |
| ADD_FRIEND | | ✓ | | ✓ |
| ACCEPT_FRIEND, DECLINE_FRIEND | | ✓ | ✓ | ✓ |
| CREATE_ROOM, CLOSE_ROOM, LEADERBOARD, FIND_MATCH, INVITE, ACCEPT_INVITE, DECLINE_INVITE, CANCEL_INVITE | | ✓ | | |
| CANCEL_MATCH | | | ✓ | |
| LOGOUT | | ✓ | ✓ | |
| MOVE, OFFER_DRAW, ACCEPT_DRAW, DECLINE_DRAW, RESIGN | | | | ✓ |

Ô trống → `ERROR|INVALID_STATE|type`. Bảng này nằm trong `server/.../dispatch/StateTable.java` và được kiểm tra trước mọi handler. Các điều kiện bảng không thấy được (đang có lời mời, đối thủ đang đề nghị hòa, đúng phòng) do Lobby / game room kiểm tra, cũng trả `INVALID_STATE`.

## 6. Xử lý trên server

Theo mục "Xử lý đồng thời" của bản đầy đủ:

- Mỗi kết nối có một reader thread. Reader thread đọc một dòng qua `Connection` (dòng được in ra), parse (mục 4, sai → `ERROR|BAD_FORMAT|type`), kiểm tra trạng thái (mục 5, sai → `ERROR|INVALID_STATE|type`).
- Dữ liệu dùng chung (tài khoản, danh sách online, hàng đợi ghép trận, lời mời, các phòng đang mở) do một Lobby thread giữ (`server/.../lobby/Lobby.java`) và xử lý lần lượt qua hàng đợi; chỉ Lobby thread gửi `ONLINE_LIST`. Request nhóm A–E (kể cả `ADD_FRIEND` gửi khi đang chơi) được bỏ vào hàng đợi đó, và Lobby kiểm tra trạng thái lần nữa trên thread của nó (nên `CANCEL_MATCH` đến sau `MATCH_FOUND` nhận `ERROR|INVALID_STATE|CANCEL_MATCH`). Bộ hẹn giờ (60 giây ghép trận, 30 giây lời mời, quét hàng đợi mỗi 5 giây) hết giờ thì chỉ bỏ một việc vào hàng đợi của Lobby.
- Ngoại lệ có đo đạc (`docs/benchmark.md`, mục 3): `REGISTER` và phần kiểm tra mật khẩu của `LOGIN` (băm PBKDF2, ~30 ms mỗi lần với MySQL) chạy trên reader thread của chính client đó; Lobby chỉ làm nửa sau của `LOGIN` (đã online chưa → IDLE, `LOGIN_OK`, `ONLINE_LIST`) và kiểm tra lại trạng thái. Nhờ vậy nhiều người đăng nhập cùng lúc không làm cả server phải chờ. Message của một client vẫn theo đúng thứ tự vì reader thread của nó xử lý lần lượt. Muốn làm đúng như message list (băm trong Lobby): `new MessageDispatcher(lobby, false)`.
- `ONLINE_LIST` (gửi cho mọi người mỗi lần có thay đổi): Lobby sắp xếp người online một lần và dựng sẵn phần `id:name:rating:status:` của mỗi người, mỗi người nhận chỉ ghép chuỗi và thêm `Y`/`N`; dòng này không kiểm tra lại từng phần tử (dữ liệu đã đúng mẫu). Nếu một `ONLINE_LIST` cũ của một client còn nằm trong hàng đợi chưa ghi thì bị bỏ, chỉ gửi bản mới nhất (danh sách luôn đầy đủ). Client đọc chậm tới mức hàng đợi quá 8 MB thì bị ngắt (như mất kết nối).
- Mỗi phòng có một lock (`server/.../game/GameRoom.java`); mọi message của ván (nhóm F), việc xử lý mất kết nối khi đang chơi và lúc đồng hồ cờ hết giờ (30 giây nước đầu, hết giờ của bên tới lượt) đều chạy trong lock đó. Phòng không bao giờ chờ Lobby: hết ván, phòng đưa hai người về IDLE, gửi `GAME_OVER`, rồi bỏ một việc vào hàng đợi của Lobby để gửi `ONLINE_LIST` và xóa phòng.
- Message gửi đi được kiểm tra rồi xếp vào hàng đợi của kết nối; writer thread ghi ra socket qua `Connection` (in ra ngay trước khi ghi), nên Lobby hay phòng không bao giờ phải chờ mạng.

## 7. Log message (class `Connection`)

`common/src/main/java/hust/chess/common/net/Connection.java` là chỗ duy nhất client và server đọc/ghi socket:

- `writeLine`: in `SEND to [bên kia] <dòng>` rồi mới ghi.
- `readLine`: đọc xong in `RECV from [bên kia] <dòng>` rồi mới trả dòng cho bên gọi.

Định dạng: `giờ SEND to [bên kia] <message nguyên văn>` / `giờ RECV from [bên kia] <message nguyên văn>`. Sau khi đăng nhập, server ghi thêm id và tên vào tên kết nối:

```
15:10:50.023 RECV from [client-2] LOGIN|alice|secret1
15:10:50.024 SEND to   [client-2 1009/alice] LOGIN_OK|1200|1009
15:10:50.024 SEND to   [client-1 1002/minh] ONLINE_LIST|1|1009:alice:1200:IDLE:N
```

Dòng dài quá 1024 ký tự được in phần đầu (1024 ký tự) kèm ghi chú `[N characters, the rest was dropped]`, vì phần sau không được giữ lại.

## 8. Trạng thái code (01/12/2026)

| Phần | Trạng thái |
|---|---|
| Toàn bộ message A1–G1 theo message list 28/11: kiểu, số trường, chiều gửi, kiểm tra trường, builder có kiểu (`Messages`) | xong, có test |
| `Connection` in mọi message | xong, dùng ở client và server |
| Bảng state, `ERROR\|BAD_FORMAT`, `ERROR\|INVALID_STATE` | xong |
| A1 (server cấp id ngẫu nhiên, username không phân biệt hoa thường), A2, E1, mất kết nối | xong |
| B1 `ONLINE_LIST` mọi người online + cột friend, gửi cho tất cả; B2; B3 | xong |
| C1–C3 ghép trận RANDOM / RANKED; C2 `MATCH_FOUND` có `clock` | xong |
| D1–D5 mời chơi (chỉ mời bạn, nhận nhiều lời mời, `INVITE_EXPIRED` có lý do, `CANCEL_INVITE`, mời chéo), thứ tự lỗi `INVITE_PENDING` trước `BUSY` | xong |
| F1–F6, đồng hồ cờ 10 phút, 30 giây nước đầu (`ABORTED`), `TIMEOUT`, `MOVED` có `whiteMs\|blackMs` | xong, luật cờ bằng chesslib 1.3.4 |
| MySQL: bảng `users`, `friends`, `games`, `game_moves` (`server/src/main/resources/db/schema.sql`), ghi ván + rating trong một transaction | xong, test MySQL chạy khi có biến môi trường của `TestDb` |
| Client Swing (`client/.../ui/`): đăng nhập/đăng ký, sảnh (danh sách online, mời, thêm bạn, xếp hạng, ghép trận), bàn cờ (bấm chọn quân, hiện nước hợp lệ, phong cấp), đồng hồ, đề nghị hòa, xin thua, log message | xong (01/12/2026) |

Thời gian rút ngắn được khi demo: `java -jar server/target/chess-server.jar 5050 --scan=1 --widen=2 --match-timeout=12 --invite-timeout=6 --first-move=120`; thử hết giờ: `--clock=20`.

## 9. Ví dụ một phiên

bob (id 1002, rating 1450) đã đăng nhập từ trước và chưa thêm ai làm bạn. `A>` là alice gửi, `A<` là alice nhận; `B>` / `B<` tương tự cho bob. Test `ExampleSessionTest` chạy đúng phiên này qua socket thật.

```
A> REGISTER|alice|secret1
A< REGISTER_OK|1001
A> LOGIN|alice|secret1
A< LOGIN_OK|1200|1001
A< ONLINE_LIST|1|1002:bob:1450:IDLE:N
B< ONLINE_LIST|1|1001:alice:1200:IDLE:N
A> ADD_FRIEND|1002
A< FRIEND_SENT|1002
B< FRIEND_REQUEST|1001|alice
B> ACCEPT_FRIEND|1001
B< ADD_FRIEND_OK|1001|alice
B< ONLINE_LIST|1|1001:alice:1200:IDLE:Y
A< ADD_FRIEND_OK|1002|bob
A< ONLINE_LIST|1|1002:bob:1450:IDLE:Y
A> CREATE_ROOM
A< CREATE_ROOM_OK|R00000001
A> INVITE|R00000001|1002
A< INVITE_OK|1002
B< INVITED|R00000001|1001|alice
B> ACCEPT_INVITE|R00000001|1001
A< MATCH_FOUND|R00000001|WHITE|bob|1450|INVITE|600
B< MATCH_FOUND|R00000001|BLACK|alice|1200|INVITE|600
A< ONLINE_LIST|1|1002:bob:1450:PLAYING:Y
B< ONLINE_LIST|1|1001:alice:1200:PLAYING:Y
A> MOVE|R00000001|e2e4
A< MOVED|R00000001|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|600000|600000
B< MOVED|R00000001|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|600000|600000
A> MOVE|R00000001|d2d4
A< MOVE_REJECTED|R00000001|NOT_YOUR_TURN
B> OFFER_DRAW|R00000001
A< DRAW_OFFERED|R00000001
A> DECLINE_DRAW|R00000001
B< DRAW_DECLINED|R00000001
B> RESIGN|R00000001
A< GAME_OVER|R00000001|WHITE_WIN|RESIGN|0
B< GAME_OVER|R00000001|WHITE_WIN|RESIGN|0
A< ONLINE_LIST|1|1002:bob:1450:IDLE:Y
B< ONLINE_LIST|1|1001:alice:1200:IDLE:Y
A> LOGOUT
B< ONLINE_LIST|0
```

## 10. Chỗ tài liệu còn mơ hồ và cách đã chọn

1. **Dòng server → client dài hơn 1024 ký tự**: `ONLINE_LIST` có nhiều người online sẽ vượt 1024. Giới hạn 1024 chỉ áp cho dòng client gửi; dòng server gửi tối đa 64 KB và luôn gửi cả danh sách như đặc tả. Không giới hạn số người hiển thị, không gửi phần thay đổi.
2. **`type` trong ERROR khi dòng là rác**: chỉ trả lại phần trước `|` nếu nó gồm chữ, số, `_` và dài tối đa 32 ký tự; ngược lại để trống. Không bao giờ trả lại nguyên một dòng rác dài.
3. **Mật khẩu**: message list 28/11 chỉ cấm `|` (dấu tách trường), nên `:` và `;` được phép.
4. **Hoa thường của id**: chuẩn hóa ngay lúc parse, nên mọi id và room trong server đều là chữ hoa.
5. **Username**: không phân biệt hoa thường theo message list 28/11 và hướng dẫn test 30/11 (bước A5b). Cột `username` trong MySQL dùng collation `utf8mb4_0900_ai_ci`; bản trong bộ nhớ so bằng chữ thường. Contract test `usernameIsNotCaseSensitive` kiểm tra cả hai bản. Database tạo bằng bản cũ (collation `ascii_bin`, chưa có bảng `games`) cần xóa bảng rồi chạy lại server.
6. **`\r` cuối dòng và dòng rỗng**: bỏ `\r` cuối dòng. Dòng rỗng (kể cả chỉ có `\r`) trả `ERROR|BAD_FORMAT|` đúng như G1, không lặng lẽ bỏ qua như code cũ.
7. **`ratingChange`**: số 0 viết là `0`; `+0` và số dương không có dấu `+` bị coi là sai mẫu.
8. **FEN trong `MOVED`**: lấy bằng `getFen(true, true)` của chesslib: ô bắt tốt qua đường chỉ được ghi khi thật sự bắt được, nên sau `e2e4` là `... b KQkq - 0 1`, đúng như ví dụ của bản đầy đủ. Phong cấp phải có chữ quân (`e7e8` không có chữ là `ILLEGAL_MOVE`).
9. **Danh sách message**: lấy đúng theo message list, không thêm, không bớt (không có `LIST_ONLINE`, `PING`/`PONG`; PING để sau như mục "Còn cần chốt" của bản đầy đủ).
10. **Cổng mặc định 5000**: hai file không nói; giữ như khung code cũ, đổi được bằng tham số dòng lệnh.
11. **`TYPE` phân biệt hoa thường**: hai file không nói; `login|...` bị coi là loại không tồn tại (`ERROR|BAD_FORMAT|login`).
12. **Thứ tự trong `ONLINE_LIST`**: bạn trước, rồi người khác, mỗi nhóm theo tên; tên so không phân biệt hoa thường, trùng tên thì theo id.
13. **Hai lần `ONLINE_LIST` khi `FIND_MATCH` ghép được ngay**: mọi người nhận một bản lúc người kia vào SEARCHING (C1 bước 4) và một bản lúc cả hai vào PLAYING (C2), đúng từng bước của đặc tả.
14. **`FIND_MATCH` khi có lời mời đang chờ**: các người kia nhận `INVITE_EXPIRED|id|SEARCHING`; người tìm trận chỉ nhận `FIND_MATCH_OK`.
15. **INVITE** kiểm tra quyền dùng phòng trước, sau đó lần lượt USER_NOT_FOUND, SELF_TARGET, NOT_FRIEND, OFFLINE, INVITE_PENDING, BUSY.
16. **Màu quân** được chọn ngẫu nhiên độc lập với mã phòng. MATCH_FOUND thông báo màu cho từng người.
17. **Elo**: K=32, làm tròn điểm thay đổi của người cầm trắng, người cầm đen nhận số đối, nên tổng không đổi (khớp các ví dụ +26, +10/−10, −6/+6 của bản đầy đủ). Hòa trong ván RANKED cũng tính Elo.
18. **RANKED ghép cặp**: duyệt từ người chờ lâu nhất, chọn người có rating gần nhất trong khoảng của người chờ lâu hơn; bằng nhau thì chọn người vào trước.
19. **Tài khoản test `an`** (2 ký tự) vi phạm luật username 3–16 ký tự nên server không gửi được `LEADERBOARD` có tên này; đã đổi thành `anh`.
20. **Đồng hồ khi một nước bị từ chối**: đồng hồ vẫn chạy (F1). Bộ hẹn giờ hết giờ có thể chạy sớm vài mili giây so với đồng hồ hệ thống; khi đó server đặt lại bộ hẹn giờ cho phần còn lại, nên `TIMEOUT` chỉ gửi khi thời gian còn lại thật sự bằng 0.
21. **Lưu ván thất bại** (MySQL lỗi): transaction không ghi gì; server vẫn gửi `GAME_OVER` nhưng với ratingChange `0` và giữ rating cũ, để client không hiện số điểm không được lưu.
22. **Mật khẩu trong database**: message list ghi BCrypt (jBCrypt, `CHAR(60)`); code giữ PBKDF2-SHA256 có sẵn của JDK (`PasswordHasher`, cột `VARCHAR(255)`) để không thêm thư viện. Cũng không lưu mật khẩu gốc.
23. **Thứ tự ở F2 bước 3–4**: message list ghi "gửi GAME_OVER" rồi "cả hai → IDLE". Code làm ngược lại (IDLE trước, rồi mới gửi), vì client có thể gửi `FIND_MATCH` hoặc `INVITE` ngay khi nhận `GAME_OVER`; nếu lúc đó server chưa kịp đổi trạng thái thì client nhận `ERROR|INVALID_STATE`. Lỗi này tìm ra khi chạy benchmark; test `playersAreIdleBeforeTheyReceiveGameOver`.
24. **Bỏ ONLINE_LIST cũ chưa gửi**: message list ghi gửi `ONLINE_LIST` mỗi lần có thay đổi. Server vẫn tạo một bản cho mỗi thay đổi; chỉ khi bản trước còn nằm trong hàng đợi (client đọc không kịp) thì bản trước bị bỏ. Client luôn nhận bản mới nhất, đúng thứ tự với các message khác. Khi chạy bình thường (client đọc kịp) log vẫn có đủ từng bản.
25. **`ADD_FRIEND` khi đang chơi**. Client có thể gửi yêu cầu kết bạn với đối thủ ngay trong ván. Hai bên chỉ trở thành bạn sau khi người nhận xác nhận. Khi SEARCHING vẫn trả `ERROR|INVALID_STATE|ADD_FRIEND`.
