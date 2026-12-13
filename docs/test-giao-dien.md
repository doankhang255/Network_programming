# Test trên giao diện (client Swing): mọi message, mọi trường hợp

Hướng dẫn bấm tay để kiểm tra **mọi message A1–G1** của [PROTOCOL.md](../PROTOCOL.md) và mọi `reason`: mọi `_FAIL`, mọi lý do `INVITE_EXPIRED`, mọi cách kết thúc ván. Mỗi trường hợp có 4 phần: chuẩn bị, thao tác, kết quả trên giao diện (đúng chữ hiện ra) và dòng log ở server.

Client Swing **tự kiểm tra trước khi gửi** (PROTOCOL.md mục G2), nên có những trường hợp giao diện không bao giờ gửi tới server, ví dụ mời người chưa kết bạn hay đi nước sai luật. Những trường hợp đó được ghi rõ **[console]**: test bằng client dòng lệnh, client này gửi nguyên văn mọi dòng bạn gõ.

## 0. Chuẩn bị

### 0.1 Build (một lần)

```powershell
$env:JAVA_HOME="C:\Users\doank\tools\jdk-21.0.13.1+2"; $env:Path="$env:JAVA_HOME\bin;C:\Users\doank\tools\apache-maven-3.10.3\bin;"+$env:Path
```
```powershell
mvn -B -q package -DskipTests
```

Kết quả: hai file `server/target/chess-server.jar` và `client/target/chess-client.jar`.

### 0.2 Server

Có ba cách chạy server. Mỗi lần chạy lại, mọi thứ trở về như lúc đầu: dữ liệu nằm trong RAM, nên tài khoản mới tạo và danh sách bạn bè đều mất.

| Tên | Lệnh | Dùng cho |
|---|---|---|
| **S1** (demo) | `java -jar server/target/chess-server.jar 5050 --scan=1 --widen=2 --match-timeout=12 --invite-timeout=6 --first-move=120` | A, B, C, E, F, G |
| **S2** (lời mời 30 giây) | `java -jar server/target/chess-server.jar 5050 --scan=1 --widen=2 --match-timeout=12 --first-move=120` | D: có đủ thời gian bấm qua lại giữa 3 cửa sổ. Riêng D-TIMEOUT dùng S1 (6 giây) |
| **S3** (đồng hồ ngắn) | thêm `--clock=20` (hết giờ) hoặc thay `--first-move=10` (hủy ván) vào S1 | F-TIMEOUT, F-ABORTED |

Ý nghĩa các tham số (đơn vị giây):

- `--scan`: quét hàng đợi ghép trận mỗi 1 giây (mặc định 5).
- `--widen`: RANKED nới khoảng chênh thêm 50 điểm mỗi 2 giây (mặc định 10).
- `--match-timeout`: báo `MATCH_TIMEOUT` sau 12 giây không ghép được (mặc định 60).
- `--invite-timeout`: lời mời hết hạn sau 6 giây (mặc định 30).
- `--first-move`: thời gian trắng phải đi nước đầu (mặc định 30).
- `--clock`: thời gian mỗi bên (mặc định 600).

> Một số chữ trên giao diện là **hằng số của giao thức**, không đổi theo tham số của server. Ví dụ: "đã hết 30 giây", "Hết 60 giây mà chưa tìm được đối thủ.", "trong 30 giây", đồng hồ đếm ngược 30 giây trên thẻ lời mời và dòng "hãy đi nước đầu trong N giây". Khi chạy S1/S3, server hết giờ sớm hơn số giây ghi trên giao diện. Đó là do đang demo, không phải lỗi.

### 0.3 Client

Mở mỗi client trong **một cửa sổ PowerShell riêng**, đứng ở thư mục repo:

```powershell
java -jar client/target/chess-client.jar localhost 5050
```
```powershell
java -jar client/target/chess-client.jar --console localhost 5050
```

- Lệnh đầu mở client **GUI**. Mở 3 cửa sổ GUI cho phần D, 2 cửa sổ cho các phần còn lại.
- Lệnh sau mở client **console**: gõ từng dòng giao thức rồi Enter, gõ `quit` để thoát (thoát = mất kết nối, không phải `LOGOUT`).
- Trong GUI, nút **"Log message"** ở đáy cửa sổ hiện mọi dòng `SEND`/`RECV` của chính client đó. Server in mọi dòng ra terminal của nó (PROTOCOL.md mục 7).
- Đóng cửa sổ GUI = gửi `LOGOUT` (ở sảnh) hoặc `RESIGN` (đang chơi). Muốn **mất kết nối thật**, bấm `Ctrl+C` trong cửa sổ PowerShell đã mở client đó.

### 0.4 Tài khoản test (mật khẩu đều là `123456`)

| Tên | Id | Rating |
|---|---|---|
| khang | 1001 | 1500 |
| minh | 1002 | 1450 |
| lan | 1003 | 1200 |
| anh | 1004 | 1320 |
| binh | 1005 | 1610 |

Lúc server mới chạy, **chưa ai là bạn của ai**. Bạn bè là **một chiều**: khang thêm minh thì chỉ khang thấy minh là bạn.

### 0.5 Cách ghi trong file này

- `khang→S: X` nghĩa là server nhận dòng `X` từ khang (log `RECV from [client-N 1001/khang] X`).
- `S→khang: X` nghĩa là server gửi `X` cho khang (log `SEND to   [client-N 1001/khang] X`).
- **Màu quân được chọn ngẫu nhiên.** Vì vậy file này ghi "người cầm Trắng/Đen" (gọi tắt **T**/**Đ**), và `room = <id T>-<id Đ>`, ví dụ `1001-1002` khi khang cầm trắng. Tên phòng hiện ở cột bên phải màn hình ván ("Phòng 1001-1002") và trên thanh tiêu đề cửa sổ.
- Danh sách "Đang online": mỗi dòng có một nút biểu tượng ở bên phải. **Kết bạn** là nút xám có hình người và dấu +, dùng cho người lạ. **Mời** là nút xanh có hình hai thanh kiếm, dùng cho bạn (cạnh tên có trái tim vàng). Người không rảnh có nhãn "ĐANG ĐẤU" hoặc "ĐANG TÌM TRẬN". Nút không dùng được lúc đó thì mờ đi; rê chuột hoặc bấm vào sẽ hiện lý do.
- Một số tiêu đề hiện bằng chữ IN HOA: hai ô "ĐẤU NHANH" và "ĐẤU XẾP HẠNG", dòng chế độ ván (ví dụ "NGẪU NHIÊN · 10 PHÚT"), "ĐANG ONLINE" và tiêu đề kết quả. File này có chỗ ghi các chữ đó theo kiểu thường.
- Thông báo ngắn hiện ở **đáy cửa sổ** (toast) và tự ẩn sau vài giây. Lỗi có màu đỏ.

---

## A. Tài khoản (A1 REGISTER, A2 LOGIN)

Server S1, 1–2 cửa sổ GUI. Để thử lại một case, chạy lại server.

| # | Case | Thao tác | Kết quả trên giao diện | Log server |
|---|---|---|---|---|
| A1.1 | Đăng ký thành công | Tab "Đăng ký"; Tên `hoa`, Mật khẩu `abcd`, Nhập lại mật khẩu `abcd`; bấm "Tạo tài khoản" | Hộp thoại "Tạo tài khoản thành công", "Id của bạn là XXXX" (4 ký tự ngẫu nhiên). Đóng hộp thoại: form về tab đăng nhập, ô tên giữ `hoa`, dòng "Đăng ký thành công! Hãy đăng nhập." | `→S: REGISTER\|hoa\|abcd`, `S→: REGISTER_OK\|XXXX` |
| A1.2 | `USERNAME_TAKEN` (không phân biệt hoa thường) | Đăng ký Tên `Khang`, mật khẩu `123456` | "Tên đăng nhập đã có người dùng (không phân biệt hoa thường)." | `REGISTER\|Khang\|123456`, `REGISTER_FAIL\|USERNAME_TAKEN` |
| A1.3 | Client chặn tên sai | Đăng ký Tên `ab` (hoặc `a-b`) | Dưới ô Tên: "Tên phải 3–16 ký tự: chữ, số, _." **Không gửi gì** (log server không có dòng mới) | — |
| A1.4 | Client chặn mật khẩu sai | Đăng ký Tên `hoa2`, Mật khẩu `abc` (hoặc có dấu `\|`) | "Mật khẩu phải 4–32 ký tự, không có dấu \|." Không gửi gì | — |
| A1.5 | Client chặn nhập lại khác | Mật khẩu `abcd`, Nhập lại `abce` | "Hai mật khẩu không giống nhau." Không gửi gì | — |
| A1.6 | `INVALID_USERNAME`, `INVALID_PASSWORD` **[console]** | Console gõ `REGISTER\|al\|pass1`, rồi `REGISTER\|alice2\|abc` | Console in `RECV … REGISTER_FAIL\|INVALID_USERNAME`, rồi `REGISTER_FAIL\|INVALID_PASSWORD` | 2 cặp RECV/SEND tương ứng |
| A2.1 | Đăng nhập thành công + `ONLINE_LIST` đầu tiên | Cửa sổ 1: tab "Đăng nhập", `khang` / `123456`, bấm "Vào chơi" | Vào sảnh; toast "Xin chào khang!". Thanh trên: khang, 1500, #1001. "Chưa có ai khác online" | `LOGIN\|khang\|123456`, `S→khang: LOGIN_OK\|1500\|1001`, `S→khang: ONLINE_LIST\|0` |
| A2.2 | Người thứ hai đăng nhập: `ONLINE_LIST` gửi cho mọi người | Cửa sổ 2: `minh` / `123456` | minh thấy khang trong "ĐANG ONLINE 1" (không có nhãn trạng thái = rảnh; nút **Kết bạn**); khang thấy minh hiện lên ngay | `S→minh: LOGIN_OK\|1450\|1002`, `S→minh: ONLINE_LIST\|1\|1001:khang:1500:IDLE:N`, `S→khang: ONLINE_LIST\|1\|1002:minh:1450:IDLE:N` |
| A2.3 | Tên không phân biệt hoa thường | Đăng nhập `KHANG` / `123456` (server vừa chạy lại) | Vào sảnh như A2.1 | `LOGIN\|KHANG\|123456`, `LOGIN_OK\|1500\|1001` |
| A2.4 | `WRONG_CREDENTIALS` | `khang` / `654321`; rồi thử tên không tồn tại `zzz` / `123456` | Cả hai lần: "Sai tên đăng nhập hoặc mật khẩu." | `LOGIN_FAIL\|WRONG_CREDENTIALS` (2 lần) |
| A2.5 | `ALREADY_ONLINE` (không đá phiên cũ) | khang đang online ở cửa sổ 1; cửa sổ 2 đăng nhập `khang` / `123456` | Cửa sổ 2: "Tài khoản này đang đăng nhập ở nơi khác." Cửa sổ 1 vẫn ở sảnh bình thường | `LOGIN_FAIL\|ALREADY_ONLINE` |
| A2.6 | Mất server, "Kết nối lại" | Tắt server (`Ctrl+C`) trong lúc GUI ở sảnh; chạy lại S1; bấm "Kết nối lại" | Lúc tắt: về màn đăng nhập, "Mất kết nối với server.". Sau "Kết nối lại": dòng báo lỗi biến mất, chấm cạnh địa chỉ server chuyển sang xanh, nút "Kết nối lại" ẩn đi | Server mới: không có dòng nào cho tới khi đăng nhập |

## B. Online, bạn bè, xếp hạng (B1 ONLINE_LIST, B2 ADD_FRIEND, B3 LEADERBOARD)

Server S1. khang (cửa sổ 1) và minh (cửa sổ 2) đã đăng nhập.

| # | Case | Thao tác | Kết quả trên giao diện | Log server |
|---|---|---|---|---|
| B2.1 | Thêm bạn từ danh sách, người kia đang online. `ONLINE_LIST` **chỉ** gửi người thêm | khang bấm nút **Kết bạn** ở dòng minh | khang: toast "Đã thêm minh (1002) làm bạn."; cạnh tên minh có trái tim vàng, nút đổi thành **Mời**. minh: **không có gì đổi** (dòng khang vẫn là nút **Kết bạn**: bạn bè một chiều) | `khang→S: ADD_FRIEND\|1002`, `S→khang: ADD_FRIEND_OK\|1002\|minh`, `S→khang: ONLINE_LIST\|1\|1002:minh:1450:IDLE:Y`. **Không** có ONLINE_LIST cho minh |
| B2.2 | Thêm bạn đang offline bằng id | khang gõ `1005` vào ô "Id bạn bè", bấm nút bên cạnh (tooltip "Kết bạn bằng id (khi bạn ấy offline)") hoặc Enter | Toast "Đã thêm binh (1005) làm bạn." Ô id được xóa | `ADD_FRIEND\|1005`, `ADD_FRIEND_OK\|1005\|binh` (không có ONLINE_LIST vì binh offline) |
| B2.3 | Bạn đứng trước trong danh sách | Cửa sổ 3 đăng nhập `binh` | khang thấy binh, minh (bạn: trái tim vàng, nút **Mời**) ở trên; người lạ ở dưới, mỗi nhóm theo tên | `S→khang: ONLINE_LIST\|2\|1005:binh:1610:IDLE:Y\|1002:minh:1450:IDLE:Y` |
| B2.4 | Id không tồn tại `USER_NOT_FOUND` | khang gõ `ZZZZ` vào ô "Id bạn bè" rồi bấm thêm | Toast đỏ "Không có người chơi nào có id này." | `ADD_FRIEND\|ZZZZ`, `ADD_FRIEND_FAIL\|USER_NOT_FOUND` |
| B2.5 | `SELF_TARGET` | khang gõ `1001` | "Không thể tự thêm mình làm bạn." | `ADD_FRIEND_FAIL\|SELF_TARGET` |
| B2.6 | `ALREADY_FRIEND` | khang gõ lại `1002` | "Người này đã là bạn của bạn." | `ADD_FRIEND_FAIL\|ALREADY_FRIEND` |
| B2.7 | Id không phân biệt hoa thường | khang gõ `zzzz` | Như B2.4: server đổi sang `ZZZZ` | `ADD_FRIEND\|zzzz`, `ADD_FRIEND_FAIL\|USER_NOT_FOUND` |
| B2.8 | Client chặn id sai mẫu | khang gõ `12` hoặc `12345` | "Id gồm đúng 4 chữ cái hoặc chữ số, ví dụ K7X2." Không gửi | — |
| B2.9 | Kết bạn với đối thủ **ngay trong ván** (thêm 13/12/2026) | khang đã thêm minh (B2.1), minh chưa thêm khang. khang mời minh, minh bấm **Vào đấu**, đi 1–2 nước. Trên màn hình ván, minh bấm nút giữa (biểu tượng người có dấu +, tooltip "Kết bạn với khang") nằm giữa **½** và cờ xin thua | minh: toast "Đã thêm khang (1001) làm bạn.", dòng thông báo "Đã kết bạn với khang.", nút đó mờ đi (tooltip "khang đã là bạn của bạn"). Ván vẫn chơi tiếp bình thường. khang: không có gì đổi | `minh→S: ADD_FRIEND\|1001`, `S→minh: ADD_FRIEND_OK\|1001\|khang`, `S→minh: ONLINE_LIST\|…1001:khang:1500:PLAYING:Y…`. **Không** có `ERROR\|INVALID_STATE` |
| B2.10 | Đối thủ đã là bạn sẵn | Trong ván ở B2.9, nhìn màn hình của khang | Nút kết bạn của khang mờ ngay từ đầu ván (tooltip "minh đã là bạn của bạn"), không gửi gì | — |
| B3.1 | Bảng xếp hạng | khang bấm nút "Bảng xếp hạng" (biểu tượng bục) trên thanh trên | Hộp "Xếp hạng · top 20": 1 binh 1610, 2 khang 1500 (bạn), 3 minh 1450, 4 anh 1320, 5 lan 1200; dòng "Hạng của bạn": 2; nút "Đóng" | `LEADERBOARD`, `S→khang: LEADERBOARD\|2\|5\|1:1005:binh:1610\|2:1001:khang:1500\|3:1002:minh:1450\|4:1004:anh:1320\|5:1003:lan:1200` |
| B3.2 | Bằng điểm: ai đạt trước xếp trên | Đăng ký `hoa` (1200) như A1.1, đăng nhập `hoa`, mở bảng xếp hạng | lan (1200) đứng trên hoa (1200). Hạng của hoa: 6 | `LEADERBOARD\|6\|6\|…\|5:1003:lan:1200\|6:XXXX:hoa:1200` |
| B1.1 | `ONLINE_LIST` khi đổi trạng thái | minh bấm "Đấu nhanh" (chờ, không ai ghép) | dòng minh ở khang có nhãn "ĐANG TÌM TRẬN", nút **Mời** mờ đi | `S→khang: ONLINE_LIST\|…1002:minh:1450:SEARCHING:Y…` (gửi mọi người) |
| B1.2 | `ONLINE_LIST` khi đăng xuất | minh bấm "Đăng xuất" (biểu tượng cửa) → hộp "Đăng xuất?" → "Đăng xuất" | minh về màn đăng nhập; khang thấy minh biến mất khỏi danh sách | `minh→S: LOGOUT`, rồi `S→…: ONLINE_LIST` không còn 1002 |
| B1.3 | `ONLINE_LIST` khi mất kết nối | `Ctrl+C` cửa sổ PowerShell của một client | Người khác thấy người đó biến mất | ONLINE_LIST mới cho mọi người |

Các thời điểm `ONLINE_LIST` được gửi khi vào ván hoặc hết ván (trạng thái PLAYING ↔ IDLE) được kiểm tra trong phần C và F.

## C. Ghép trận (C1 FIND_MATCH, C2 MATCH_FOUND, C3 CANCEL_MATCH)

Server S1. Đăng nhập theo từng case.

| # | Case | Thao tác | Kết quả trên giao diện | Log server |
|---|---|---|---|---|
| C1.1 | Tìm trận | khang bấm ô "Đấu nhanh" (Không tính Elo) | Thẻ chờ: "Đang tìm đối thủ", "Đấu nhanh", đồng hồ đếm lên 0:00, 0:01…, nút "Hủy". Hai ô chơi bị khóa | `FIND_MATCH\|RANDOM`, `S→khang: FIND_MATCH_OK\|RANDOM`, `ONLINE_LIST` (khang SEARCHING) cho mọi người |
| C3.1 | Hủy tìm trận | Đang ở C1.1, bấm "Hủy" | Toast "Đã hủy tìm trận."; hai ô chơi hiện lại | `CANCEL_MATCH`, `CANCEL_MATCH_OK`, `ONLINE_LIST` (khang IDLE) cho mọi người |
| C1.2 | `MATCH_TIMEOUT` | khang bấm "Đấu nhanh", chờ 12 giây | Toast "Hết 60 giây mà chưa tìm được đối thủ." (chữ cố định, xem 0.2); về hai ô chơi | `S→khang: MATCH_TIMEOUT\|RANDOM`, `ONLINE_LIST` |
| C2.1 | Ghép RANDOM | khang và lan cùng bấm "Đấu nhanh" | Trong ~1 giây cả hai sang màn ván: dòng "Ngẫu nhiên · 10 phút", "Phòng <T>-<Đ>", tên và rating đối thủ, đồng hồ 10:00. Trắng: "Bạn cầm trắng: hãy đi nước đầu trong 30 giây, nếu không ván bị hủy." Đen: "Bạn cầm đen. Trắng còn 30 giây để đi nước đầu." | `S→T: MATCH_FOUND\|<T>-<Đ>\|WHITE\|<tên Đ>\|<rating Đ>\|RANDOM\|600`; `S→Đ: …\|BLACK\|<tên T>\|…\|RANDOM\|600`; rồi `ONLINE_LIST` (cả hai PLAYING) cho mọi người. Ngay trước đó có thêm một `ONLINE_LIST` (người vào sau ở trạng thái SEARCHING), xem PROTOCOL.md mục 10.13 |
| C2.2 | Ghép RANKED ngay (chênh ≤ 100) | khang (1500) và minh (1450) cùng bấm "Đấu xếp hạng" (Tính Elo) | Màn ván "Xếp hạng (tính Elo) · 10 phút" | `FIND_MATCH\|RANKED` ×2, `MATCH_FOUND\|…\|RANKED\|600` ×2 |
| C2.3 | RANKED nới khoảng chênh | khang (1500) và lan (1200) cùng bấm "Đấu xếp hạng" | Chờ khoảng 8 giây rồi mới vào ván (chênh 300: 100 + 50 mỗi 2 giây) | `MATCH_FOUND\|…\|RANKED\|600` sau ~8 giây |
| C2.4 | RANKED chênh quá xa → hết giờ | binh (1610) và lan (1200) cùng bấm "Đấu xếp hạng" | Sau 12 giây cả hai nhận "Hết 60 giây mà chưa tìm được đối thủ." (12 giây chỉ nới tới 400 < 410) | `MATCH_TIMEOUT\|RANKED` ×2 |
| C2.5 | RANDOM và RANKED không ghép với nhau | khang "Đấu nhanh", minh "Đấu xếp hạng" | Không ai vào ván; sau 12 giây cả hai hết giờ | `MATCH_TIMEOUT\|RANDOM`, `MATCH_TIMEOUT\|RANKED` |
| C1.3 | Tìm trận kết thúc lời mời | Xem D4-SEARCHING | | |
| C3.2 | `CANCEL_MATCH` đến muộn **[console]** | Rất khó bấm kịp trên GUI. Client GUI bỏ qua lỗi này (không hiện gì). Kiểm tra bằng JUnit `MessageCaseMatrixTest` | — | `ERROR\|INVALID_STATE\|CANCEL_MATCH` |

## D. Mời chơi (D1–D5, INVITE_EXPIRED)

Server **S2** (lời mời 30 giây), trừ D4-TIMEOUT. Ba cửa sổ GUI: khang, minh, lan. Phải **kết bạn trước** (bằng nút **Kết bạn** ở danh sách hoặc ô "Id bạn bè"):

- minh thêm khang, lan thêm khang;
- khang thêm minh (cho case mời chéo).

Trên thẻ lời mời, nút ✕ có tooltip "Từ chối".

| # | Case | Thao tác | Kết quả trên giao diện | Log server |
|---|---|---|---|---|
| D1.1 | Mời thành công | minh bấm nút **Mời** ở dòng khang | minh: thẻ chờ "Đã mời khang", "Chờ trả lời", nút "Hủy"; hai ô chơi bị khóa. khang: thẻ vàng "minh thách đấu bạn!" (đếm ngược 30), nút "Vào đấu" và ✕; toast "minh mời bạn chơi." | `minh→S: INVITE\|1001`, `S→minh: INVITE_OK\|1001`, `S→khang: INVITED\|1002\|minh` |
| D2.1 | Nhận lời | Tiếp D1.1, khang bấm "Vào đấu" | Cả hai sang màn ván "Mời bạn · 10 phút" | `khang→S: ACCEPT_INVITE\|1002`, `MATCH_FOUND\|…\|INVITE\|600` cho cả hai, rồi `ONLINE_LIST` (2 người PLAYING). minh **không** nhận INVITE_OK lần nữa |
| D3.1 | Từ chối | minh mời khang; khang bấm ✕ | khang: toast "Đã từ chối minh.", thẻ biến mất. minh: toast "khang đã từ chối lời mời.", về hai ô chơi | `khang→S: DECLINE_INVITE\|1002`, `S→minh: INVITE_DECLINED\|1001`. khang không nhận gì |
| D1.2 | Nhận nhiều lời mời cùng lúc | minh mời khang, rồi lan mời khang | khang: thẻ lớn "lan thách đấu bạn!" (mới nhất), dưới có dòng "+1 lời mời khác: minh" và nút "Xem" để mở rộng | `INVITED\|1002\|minh`, `INVITED\|1003\|lan` |
| D4.1 | `ACCEPTED_OTHER` (người mời bị bỏ) | Tiếp D1.2, khang bấm "Vào đấu" với minh | khang–minh vào ván. lan: toast "Lời mời tới khang đã kết thúc: khang đã vào ván khác." | `ACCEPT_INVITE\|1002`, `MATCH_FOUND` ×2, `S→lan: INVITE_EXPIRED\|1001\|ACCEPTED_OTHER`, `ONLINE_LIST` |
| D4.2 | `ACCEPTED_OTHER` (người được mời bị bỏ), cần 4 cửa sổ | anh thêm lan, anh mời lan; minh mời khang; khang thêm lan rồi mời lan; lan "Vào đấu" với khang | anh nhận "Lời mời tới lan đã kết thúc: lan đã vào ván khác."; minh nhận "Lời mời tới khang đã kết thúc: khang đã vào ván khác." | `INVITE_EXPIRED\|1003\|ACCEPTED_OTHER` (cho anh), `INVITE_EXPIRED\|1001\|ACCEPTED_OTHER` (cho minh) |
| D5.1 | Hủy lời mời (`CANCELLED`) | minh mời khang; minh bấm "Hủy" | minh: toast "Đã hủy lời mời tới khang.", về hai ô chơi. khang: thẻ biến mất, toast "minh đã hủy lời mời." | `minh→S: CANCEL_INVITE\|1001`, `S→minh: CANCEL_INVITE_OK\|1001`, `S→khang: INVITE_EXPIRED\|1002\|CANCELLED` |
| D4.3 | `SEARCHING` | minh mời khang; khang bấm "Đấu nhanh" (lời mời **nhận được** không khóa ô chơi) | khang: thẻ lời mời biến mất, thẻ "Đang tìm đối thủ". minh: toast "Lời mời tới khang đã kết thúc: khang đang tìm trận." | `khang→S: FIND_MATCH\|RANDOM`, `S→minh: INVITE_EXPIRED\|1001\|SEARCHING`, `S→khang: FIND_MATCH_OK\|RANDOM` (khang không nhận INVITE_EXPIRED) |
| D4.4 | `LEFT` (người mời rời đi) | minh mời khang; minh bấm "Đăng xuất" → "Đăng xuất" | khang: thẻ biến mất, toast "Lời mời của minh đã kết thúc: minh đã rời đi." | `minh→S: LOGOUT`, `S→khang: INVITE_EXPIRED\|1002\|LEFT`, `ONLINE_LIST` |
| D4.5 | `LEFT` (người được mời mất kết nối) | minh mời khang; `Ctrl+C` cửa sổ PowerShell của khang | minh: toast "Lời mời tới khang đã kết thúc: khang đã rời đi." | `S→minh: INVITE_EXPIRED\|1001\|LEFT` |
| D4.6 | `TIMEOUT` (dùng **S1**: 6 giây) | minh mời khang, không ai bấm gì | Sau 6 giây: minh "Lời mời tới khang đã hết 30 giây."; khang thẻ biến mất, "Lời mời của minh đã hết 30 giây." (chữ cố định, xem 0.2) | `INVITE_EXPIRED\|1001\|TIMEOUT` cho minh, `INVITE_EXPIRED\|1002\|TIMEOUT` cho khang |
| D1.3 | Mời chéo → vào ván ngay | minh mời khang; khang (đã thêm minh) bấm nút **Mời** ở dòng minh | Cả hai vào ván "Mời bạn" | `minh→S: INVITE\|1001`, `INVITE_OK\|1001`, `INVITED\|1002\|minh`, `khang→S: INVITE\|1002`, `MATCH_FOUND\|…\|INVITE\|600` ×2. **Không** có `INVITE_OK\|1002` |
| D1.4 | Client chặn: chưa là bạn | lan rê chuột lên / bấm nút **Kết bạn** ở dòng minh (lan chưa thêm minh) | Tooltip "Chỉ mời được người đã kết bạn"; bấm thì là **thêm bạn** chứ không mời | `ADD_FRIEND\|1002` |
| D1.5 | Client chặn: đang có lời mời gửi đi | minh mời khang, rồi bấm nút **Mời** ở người bạn khác | Toast đỏ "Bạn đang chờ khang trả lời. Hủy lời mời đó trước." Không gửi | — |
| D1.6 | Client chặn: người kia không rảnh | minh và lan đang chơi; khang bấm nút **Mời** ở dòng minh | Toast đỏ "minh đang chơi." (hoặc "minh đang tìm trận.") Không gửi | — |
| D1.7 | Client chặn: mình đang tìm trận | khang bấm "Đấu nhanh" rồi bấm nút **Mời** | "Bạn đang tìm trận. Hủy tìm trận trước khi mời." | — |

### D-console: mọi lý do `INVITE_FAIL` **[console]**

GUI chặn trước nên các lý do này chỉ test bằng console. Server S2; GUI đăng nhập khang. Console gõ lần lượt các dòng sau (cột 1 là dòng gõ, cột 2 là dòng console nhận):

| Gõ | Nhận | Ghi chú |
|---|---|---|
| `LOGIN\|lan\|123456` | `LOGIN_OK\|1200\|1003`, `ONLINE_LIST\|…` | |
| `INVITE\|ZZZZ` | `INVITE_FAIL\|USER_NOT_FOUND` | Id không tồn tại |
| `INVITE\|1003` | `INVITE_FAIL\|SELF_TARGET` | |
| `INVITE\|1001` | `INVITE_FAIL\|NOT_FRIEND` | lan chưa thêm khang |
| `ADD_FRIEND\|1005` rồi `INVITE\|1005` | `ADD_FRIEND_OK\|1005\|binh`, `INVITE_FAIL\|OFFLINE` | binh chưa đăng nhập |
| `ADD_FRIEND\|1001` rồi `INVITE\|1001` | `ADD_FRIEND_OK\|1001\|khang`, `ONLINE_LIST\|…:Y`, `INVITE_OK\|1001` | khang (GUI) thấy "lan thách đấu bạn!" |
| `INVITE\|1001` | `INVITE_FAIL\|INVITE_PENDING` | Mời lại đúng người đang chờ cũng tính |
| `CANCEL_INVITE\|1001` | `CANCEL_INVITE_OK\|1001` | khang: "lan đã hủy lời mời." |
| `CANCEL_INVITE\|1001` | `ERROR\|INVALID_STATE\|CANCEL_INVITE` | Lời mời không còn |
| (khang bấm "Đấu nhanh") `INVITE\|1001` | `INVITE_FAIL\|BUSY` | khang đang SEARCHING; khang bấm "Hủy" sau đó |
| `ACCEPT_INVITE\|1001`, `DECLINE_INVITE\|1001` | `ERROR\|INVALID_STATE\|ACCEPT_INVITE`, `ERROR\|INVALID_STATE\|DECLINE_INVITE` | khang không mời lan. Nếu GUI gặp lỗi này (bấm "Vào đấu" đúng lúc hết hạn), GUI hiện "Lời mời không còn nữa." |

## E. Thoát (E1 LOGOUT)

| # | Case | Thao tác | Kết quả trên giao diện | Log server |
|---|---|---|---|---|
| E1.1 | Đăng xuất ở sảnh | Bấm nút "Đăng xuất" → hộp "Đăng xuất?" ("Bạn sẽ rời sảnh và quay về màn hình đăng nhập.") → "Đăng xuất" ("Ở lại" để hủy) | Về màn đăng nhập, client tự kết nối lại, đăng nhập lại được ngay | `LOGOUT` (không có trả lời), server đóng kết nối, `ONLINE_LIST` cho người còn lại |
| E1.2 | Đăng xuất khi đang tìm trận | Bấm "Đấu nhanh", rồi "Đăng xuất" | Như E1.1; người khác thấy người này biến mất | `LOGOUT`, `ONLINE_LIST` (không còn trong hàng đợi) |
| E1.3 | Đóng cửa sổ ở sảnh | Bấm ✕ của cửa sổ | Cửa sổ đóng | `LOGOUT`, `ONLINE_LIST` |
| E1.4 | Đăng xuất kết thúc lời mời | Xem D4.4 (`INVITE_EXPIRED\|id\|LEFT`) | | |
| E1.5 | Không đăng xuất được khi đang chơi | Trên màn ván, nút "Đăng xuất" bị ẩn. Đóng cửa sổ: xem F6.2. **[console]** `LOGOUT` khi đang chơi | Console: `ERROR\|INVALID_STATE\|LOGOUT`, vẫn ở trong ván | `ERROR\|INVALID_STATE\|LOGOUT` |

## F. Ván cờ (F1–F6, GAME_OVER)

Server S1 (nước đầu 120 giây để kịp thao tác). Vào ván bằng "Đấu nhanh" (2 người) hoặc mời nhau. Để thử Elo thì dùng "Đấu xếp hạng". Gọi **T** là cửa sổ cầm Trắng, **Đ** là cửa sổ cầm Đen.

**Đi quân trên GUI:**

1. Bấm vào quân của mình: các ô đi được sáng lên.
2. Bấm ô đích. Client gửi `MOVE`; bàn cờ **khóa**, dòng trạng thái "Đã gửi nước đi, chờ server xác nhận…", nhãn cạnh đồng hồ "Đã gửi…".
3. Khi nhận `MOVED`, cả hai bàn vẽ lại theo FEN, nước đi được tô sáng và ghi vào cột "Nước đi" (ký hiệu e4, Nf3, O-O…).

Lượt hiện cạnh đồng hồ: "Lượt bạn" hoặc "Đang nghĩ…".

### F1. Đi quân, nước đặc biệt

| # | Case | Thao tác | Kết quả trên giao diện | Log server |
|---|---|---|---|---|
| F1.1 | Nước đầu không tính giờ | T đi e2→e4 | Cả hai bàn có tốt e4; đồng hồ vẫn 10:00 – 10:00, đồng hồ Đ bắt đầu chạy; Đ: "Lượt bạn" | `T→S: MOVE\|<room>\|e2e4`, `MOVED\|<room>\|e2e4\|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1\|600000\|600000` cho cả hai |
| F1.2 | Đồng hồ trừ giờ | Đ chờ vài giây rồi đi e7→e5 | blackMs < 600000 trong `MOVED`; đồng hồ T bắt đầu chạy | `MOVED\|…\|e7e5\|…\|600000\|59xxxx` |
| F1.3 | Client chỉ cho đi nước hợp lệ | Bấm quân của đối thủ, hoặc bấm ô không sáng | Không có gì được gửi (log không có MOVE) | — |
| F1.4 | Chiếu | Đi tới thế chiếu, ví dụ e2e4 f7f6 d1h5 (T chiếu) | T: "Chiếu!". Đ: "Bạn đang bị chiếu!" (chữ đỏ) | `MOVED` |
| F1.5 | Nhập thành | `e2e4 e7e5 g1f3 b8c6 f1c4 g8f6`, rồi T bấm vua e1 → g1 | Vua sang g1, **xe h1 cũng sang f1**; cột nước đi "O-O" | `MOVE\|<room>\|e1g1`, `MOVED\|…\|e1g1\|…` (FEN có `…RNBQ1RK1 b kq…`) |
| F1.6 | Bắt tốt qua đường | `e2e4 a7a6 e4e5 d7d5`, rồi T đi e5 → d6 | Tốt đen d5 **biến mất** dù tốt trắng sang d6 | `MOVE\|<room>\|e5d6`, `MOVED` |
| F1.7 | Phong cấp | `e2e4 d7d5 e4d5 c7c6 d5c6 g8f6 c6b7 e7e6`, rồi T đi b7 → a8 | Hộp "Phong thành": Hậu / Xe / Tượng / Mã (nút "Hủy" để bỏ). Chọn Hậu → hậu trắng ở a8 | `MOVE\|<room>\|b7a8q`, `MOVED` |
| F1.8 | `NOT_YOUR_TURN`, `ILLEGAL_MOVE` **[console]** | Xem mục G-console (ván giữa GUI khang và console lan) | GUI không bao giờ gửi các nước này. Nếu nhận `MOVE_REJECTED`, GUI hiện "Chưa đến lượt bạn." / "Nước đi không hợp lệ." và mở khóa bàn | `MOVE_REJECTED\|<room>\|NOT_YOUR_TURN` / `…\|ILLEGAL_MOVE` |

### F3–F5. Hòa theo thỏa thuận

| # | Case | Thao tác | Kết quả trên giao diện | Log server |
|---|---|---|---|---|
| F3.1 | Đề nghị hòa | T bấm "½" (tooltip "Mỗi ván tối đa 3 lần, còn 3") | T: "Đã đề nghị hòa, chờ đối thủ trả lời.", nút "½" bị khóa. Đ: thẻ "½  <tên T> muốn hòa" với "Không" / "Đồng ý" | `OFFER_DRAW\|<room>`, `S→Đ: DRAW_OFFERED\|<room>` |
| F5.1 | Từ chối bằng nút | Đ bấm "Không" | T: "Đối thủ không đồng ý hòa.", nút "½" mở lại, tooltip "còn 2" | `DECLINE_DRAW\|<room>`, `S→T: DRAW_DECLINED\|<room>` |
| F5.2 | Từ chối bằng cách đi quân | T đề nghị hòa (nếu đang lượt Đ); Đ đi một nước thay vì bấm nút | T: "Đối thủ không đồng ý hòa." | `MOVE…`, `MOVED` ×2, `S→T: DRAW_DECLINED\|<room>` |
| F3.2 | Tối đa 3 lần | T đề nghị, Đ từ chối, lặp 3 lần | Sau lần 3 nút "½" của T khóa luôn, tooltip "còn 0". Lần 4 **[console]**: `ERROR\|INVALID_STATE\|OFFER_DRAW` | 3 cặp `OFFER_DRAW`/`DRAW_DECLINED` |
| F4.1 | Đồng ý hòa | T bấm "½", Đ bấm "Đồng ý" | Hộp "Kết thúc ván": "HÒA", "Hai bên đồng ý hòa", "Không tính Elo" (RANDOM/INVITE), nút "Xem bàn" / "Về sảnh" | `ACCEPT_DRAW\|<room>`, `GAME_OVER\|<room>\|DRAW\|AGREED\|0` ×2, `ONLINE_LIST` (IDLE) |

### F2/F6. Mọi cách kết thúc ván

Hộp kết thúc có tiêu đề lớn "CHIẾN THẮNG" / "THẤT BẠI" / "HÒA" / "VÁN BỊ HỦY", một dòng lý do (Texts.reason) và một dòng Elo. Sau hộp, cột bên phải đổi thành thẻ kết quả với "Về sảnh" / "Ván mới". "Ván mới" = về sảnh và tìm trận cùng chế độ: RANKED nếu ván vừa rồi là RANKED, ngoài ra là "Đấu nhanh". Sau mỗi `GAME_OVER`, server gửi `ONLINE_LIST` cho mọi người (hai người về IDLE).

| # | Kết thúc | Thao tác | Kết quả trên giao diện (T / Đ) | Log server |
|---|---|---|---|---|
| F2.1 | `CHECKMATE` | `f2f3 e7e5 g2g4 d8h4` | T: "THẤT BẠI", "Chiếu hết"; Đ: "CHIẾN THẮNG", "Chiếu hết" | `GAME_OVER\|<room>\|BLACK_WIN\|CHECKMATE\|0` |
| F6.1 | `RESIGN` bằng nút | T bấm "Xin thua" (cờ đỏ) → hộp "Xin thua?" ("Ván sẽ kết thúc và đối thủ thắng.") → "Xin thua" ("Chơi tiếp" để hủy) | T: "THẤT BẠI", "Xin thua"; Đ: "CHIẾN THẮNG", "Xin thua" | `RESIGN\|<room>`, `GAME_OVER\|<room>\|BLACK_WIN\|RESIGN\|0` |
| F6.2 | `RESIGN` khi đóng cửa sổ | Đ bấm ✕ của cửa sổ → "Thoát giữa ván?" ("Thoát bây giờ sẽ tính là bạn xin thua.") → "Thoát" | Cửa sổ Đ đóng. T: "CHIẾN THẮNG", "Xin thua" | `RESIGN\|<room>`, `GAME_OVER\|<room>\|WHITE_WIN\|RESIGN\|0`, rồi Đ mất kết nối, `ONLINE_LIST` |
| F2.2 | `DISCONNECT` | `Ctrl+C` trong cửa sổ PowerShell của Đ | T: "CHIẾN THẮNG", "Mất kết nối" | `GAME_OVER\|<room>\|WHITE_WIN\|DISCONNECT\|0` (chỉ gửi T) |
| F2.3 | `STALEMATE` | `e2e3 a7a5 d1h5 a8a6 h5a5 h7h5 h2h4 a6h6 a5c7 f7f6 c7d7 e8f7 d7b7 d8d3 b7b8 d3h7 b8c8 f7g6 c8e6` (19 nửa nước, thế hết nước đi của Sam Loyd) | Cả hai: "HÒA", "Hết nước đi (stalemate)" | `GAME_OVER\|<room>\|DRAW\|STALEMATE\|0` |
| F2.4 | `DRAW_RULE`: lặp thế cờ 3 lần | `g1f3 g8f6 f3g1 f6g8 g1f3 g8f6 f3g1 f6g8` | "HÒA", "Luật hòa (lặp thế cờ 3 lần, không đủ quân hoặc 50 nước)" | `GAME_OVER\|<room>\|DRAW\|DRAW_RULE\|0` |
| F2.5 | `DRAW_RULE`: không đủ quân / 50 nước | Chuỗi quá dài để bấm tay (>150 nửa nước): đã có trong live test (`tools/live-test/live_test.py`, hằng `INSUFFICIENT` và `FIFTY`) và JUnit | — | `GAME_OVER\|…\|DRAW\|DRAW_RULE\|0` |
| F2.6 | `TIMEOUT` (server **S3** `--clock=20`) | Màn ván "… · 20 giây". T đi e2e4 (nước đầu không tính giờ); Đ không đi | Sau 20 giây: Đ "THẤT BẠI", "Hết giờ", đồng hồ Đ về 0:00.0; T "CHIẾN THẮNG". Server gửi ngay, không chờ nước tiếp theo | `MOVED\|…\|20000\|20000`, rồi `GAME_OVER\|<room>\|WHITE_WIN\|TIMEOUT\|0` |
| F2.7 | `ABORTED` / `NO_FIRST_MOVE` (server **S3** `--first-move=10`) | Vào ván, T không đi | Sau 10 giây: cả hai "VÁN BỊ HỦY", "Trắng không đi nước đầu trong 30 giây", "Không tính Elo" | `GAME_OVER\|<room>\|ABORTED\|NO_FIRST_MOVE\|0` |
| F2.8 | Elo trong ván RANKED | khang (1500) và minh (1450) bấm "Đấu xếp hạng", rồi một bên xin thua (hoặc chiếu hết, hoặc đồng ý hòa) | Dòng Elo màu xanh/đỏ, ví dụ khang thắng: khang "+14 Elo", minh "-14 Elo"; minh thắng: "+18" / "-18"; hòa: khang "-2", minh "+2". Rating ở thanh trên đổi theo. Bảng xếp hạng (B3) cho thấy điểm mới | `GAME_OVER\|<room>\|…\|RESIGN\|+14` cho người thắng, `…\|-14` cho người thua (K=32, PROTOCOL.md mục 10.17) |
| F2.9 | "Xem bàn" / "Về sảnh" | Trên hộp kết thúc bấm "Xem bàn", rồi "Về sảnh" ở thẻ kết quả | "Xem bàn": đóng hộp, xem lại bàn cuối (bàn không bấm được). "Về sảnh": về sảnh, lại tìm trận / mời được | — |
| F2.10 | Lời mời tới khi đang xem kết quả | Sau GAME_OVER (chưa về sảnh), người khác mời mình | Toast "<tên> mời bạn chơi · về sảnh để trả lời." | `INVITED\|…` |

## G. Lỗi (G1 ERROR)

GUI gần như không gửi dòng sai (PROTOCOL.md mục G2), nên phần này test bằng **[console]**. Mỗi lỗi: trạng thái không đổi, kết nối vẫn mở (gõ tiếp được).

### G1. BAD_FORMAT, INVALID_STATE trước khi đăng nhập (console, server S1)

| Gõ | Nhận | Lý do |
|---|---|---|
| `HELLO` | `ERROR\|BAD_FORMAT\|HELLO` | Loại không tồn tại |
| `login\|khang\|123456` | `ERROR\|BAD_FORMAT\|login` | TYPE phân biệt hoa thường |
| `REGISTER\|alice` | `ERROR\|BAD_FORMAT\|REGISTER` | Thiếu trường |
| `REGISTER\|alice\|secret1\|1009` | `ERROR\|BAD_FORMAT\|REGISTER` | Thừa trường |
| `LOGIN_OK\|1200\|1001` | `ERROR\|BAD_FORMAT\|LOGIN_OK` | Sai chiều (message của server) |
| (Enter, dòng rỗng) | `ERROR\|BAD_FORMAT\|` | `type` để trống |
| Dòng > 1024 ký tự (xem cách dán dưới bảng) | `ERROR\|BAD_FORMAT\|LOGIN` | Log server in 1024 ký tự đầu + `[N characters, the rest was dropped]` |
| `MOVE\|1001-1002\|e2e4` | `ERROR\|INVALID_STATE\|MOVE` | CONNECTED chưa được đi quân |
| `FIND_MATCH\|RANDOM` | `ERROR\|INVALID_STATE\|FIND_MATCH` | Chưa đăng nhập |

Cách dán dòng dài: trong một cửa sổ PowerShell khác chạy lệnh dưới, rồi dán (chuột phải) vào console và Enter.

```powershell
"LOGIN|" + ("a" * 1100) | Set-Clipboard
```

### G1. Sau khi đăng nhập (console `LOGIN|lan|123456`)

| Gõ | Nhận | Lý do |
|---|---|---|
| `LOGIN\|lan\|123456` | `ERROR\|INVALID_STATE\|LOGIN` | Đã IDLE |
| `CANCEL_MATCH` | `ERROR\|INVALID_STATE\|CANCEL_MATCH` | Không đang tìm |
| `ACCEPT_INVITE\|1001` / `DECLINE_INVITE\|1001` / `CANCEL_INVITE\|1001` | `ERROR\|INVALID_STATE\|…` | Không có lời mời |
| `FIND_MATCH\|FAST` | `ERROR\|BAD_FORMAT\|FIND_MATCH` | mode sai mẫu |
| `ADD_FRIEND\|12` | `ERROR\|BAD_FORMAT\|ADD_FRIEND` | id sai mẫu (GUI chặn ở B2.8) |
| `FIND_MATCH\|RANKED` rồi `ADD_FRIEND\|1001`, `LEADERBOARD`, `FIND_MATCH\|RANDOM` | `FIND_MATCH_OK\|RANKED`, rồi 3 dòng `ERROR\|INVALID_STATE\|…` | SEARCHING chỉ được `CANCEL_MATCH` / `LOGOUT`. Gõ `CANCEL_MATCH` để thoát |

### G-console trong ván: MOVE_REJECTED và lỗi nhóm F

Chuẩn bị: server S1, GUI khang, console lan. Console gõ `ADD_FRIEND|1001` rồi `INVITE|1001`, khang bấm "Vào đấu". Đọc dòng `MATCH_FOUND` trên console để biết lan cầm màu gì và tên phòng. Ví dụ dưới đây giả sử lan cầm **Đen**, room `1001-1003`. Nếu lan cầm Trắng, đổi vai cho hợp lý: room `1003-1001`, lan đi trước.

| Gõ (console lan) | Nhận | Ghi chú |
|---|---|---|
| `MOVE\|1001-1003\|e7e5` (trắng chưa đi) | `MOVE_REJECTED\|1001-1003\|NOT_YOUR_TURN` | Bàn không đổi |
| (khang đi e2→e4 trên GUI) | `MOVED\|1001-1003\|e2e4\|…` | |
| `MOVE\|1001-1003\|e7e4` | `MOVE_REJECTED\|1001-1003\|ILLEGAL_MOVE` | Đồng hồ vẫn chạy |
| `MOVE\|1001-1003\|z9` | `ERROR\|BAD_FORMAT\|MOVE` | move sai mẫu |
| `MOVE\|1001-1002\|e7e5` | `ERROR\|INVALID_STATE\|MOVE` | Sai phòng |
| `ACCEPT_DRAW\|1001-1003` / `DECLINE_DRAW\|1001-1003` | `ERROR\|INVALID_STATE\|…` | Đối thủ không đề nghị hòa |
| `OFFER_DRAW\|1001-1003` 2 lần liền | lần 2: `ERROR\|INVALID_STATE\|OFFER_DRAW` | Mỗi lúc chỉ một đề nghị (khang thấy thẻ "lan muốn hòa", bấm "Không") |
| `OFFER_DRAW` lần thứ 4 (sau 3 lần bị từ chối) | `ERROR\|INVALID_STATE\|OFFER_DRAW` | Tối đa 3 lần/ván |
| `LOGOUT` | `ERROR\|INVALID_STATE\|LOGOUT` | Đang chơi phải RESIGN |
| `FIND_MATCH\|RANDOM`, `INVITE\|1001` | `ERROR\|INVALID_STATE\|…` | PLAYING |
| `RESIGN\|1001-1003` | `GAME_OVER\|1001-1003\|WHITE_WIN\|RESIGN\|0` | khang: "CHIẾN THẮNG" |
| `RESIGN\|1001-1003` (lần 2, ván đã xong) | `ERROR\|INVALID_STATE\|RESIGN` | Message đến sau khi hết ván |

### G1 có thể gặp trên GUI

| # | Thao tác | Kết quả | Log server |
|---|---|---|---|
| G1.1 | Đang tìm trận (thẻ "Đang tìm đối thủ"), bấm nút "Bảng xếp hạng" | Toast đỏ "Lỗi INVALID_STATE cho LEADERBOARD" (GUI chưa khóa nút này khi đang tìm trận) | `LEADERBOARD`, `ERROR\|INVALID_STATE\|LEADERBOARD` |
| G1.2 | Server gửi dòng sai (không tạo được bằng tay) | Log của GUI: `!! dòng không đúng giao thức: …`, bỏ qua dòng đó | — |
| G1.3 | Tắt server khi client đang mở | Về màn đăng nhập, "Mất kết nối với server." | — |

---

## Tổng hợp: message nào được phủ ở case nào

| Message | Case GUI | Chỉ console / tự động |
|---|---|---|
| A1 `REGISTER`, `REGISTER_OK`, `REGISTER_FAIL` USERNAME_TAKEN | A1.1, A1.2 | `INVALID_USERNAME`, `INVALID_PASSWORD`: A1.6 |
| A2 `LOGIN`, `LOGIN_OK`, `LOGIN_FAIL` WRONG_CREDENTIALS / ALREADY_ONLINE | A2.1–A2.5 | |
| B1 `ONLINE_LIST` (đăng nhập, đăng xuất, mất kết nối, đổi trạng thái, thêm bạn online) | A2.1, A2.2, B1.1–B1.3, B2.1, B2.3, C2.1, F2.* | |
| B2 `ADD_FRIEND`, `ADD_FRIEND_OK`, `ADD_FRIEND_FAIL` (cả 3 lý do) | B2.1–B2.7, B2.9–B2.10 (trong ván) | |
| B3 `LEADERBOARD` | B3.1, B3.2 | |
| C1 `FIND_MATCH`, `FIND_MATCH_OK`, `MATCH_TIMEOUT` | C1.1, C1.2, C2.4, C2.5 | |
| C2 `MATCH_FOUND` (RANDOM, RANKED, INVITE) | C2.1–C2.3, D2.1, D1.3 | |
| C3 `CANCEL_MATCH`, `CANCEL_MATCH_OK` | C3.1 | `INVALID_STATE` đến muộn: JUnit |
| D1 `INVITE`, `INVITE_OK`, `INVITED`, mời chéo | D1.1–D1.3 | `INVITE_FAIL` cả 6 lý do: D-console |
| D2 `ACCEPT_INVITE` | D2.1, D4.1 | `INVALID_STATE`: D-console |
| D3 `DECLINE_INVITE`, `INVITE_DECLINED` | D3.1 | `INVALID_STATE`: D-console |
| D4 `INVITE_EXPIRED` TIMEOUT / ACCEPTED_OTHER / CANCELLED / SEARCHING / LEFT | D4.6 / D4.1–D4.2 / D5.1 / D4.3 / D4.4–D4.5 | |
| D5 `CANCEL_INVITE`, `CANCEL_INVITE_OK` | D5.1 | `INVALID_STATE`: D-console |
| E1 `LOGOUT` | E1.1–E1.3, D4.4 | `INVALID_STATE` khi chơi: E1.5 |
| F1 `MOVE`, `MOVED` (nhập thành, qua đường, phong cấp) | F1.1–F1.7 | `MOVE_REJECTED` NOT_YOUR_TURN / ILLEGAL_MOVE: G-console |
| F2 `GAME_OVER` CHECKMATE, RESIGN, DISCONNECT, TIMEOUT, STALEMATE, AGREED, DRAW_RULE (lặp), NO_FIRST_MOVE; Elo | F2.1–F2.8, F4.1, F6.1–F6.2 | DRAW_RULE không đủ quân / 50 nước: live test + JUnit |
| F3 `OFFER_DRAW`, `DRAW_OFFERED` | F3.1, F3.2 | lần 4 / đề nghị trùng: G-console |
| F4 `ACCEPT_DRAW` | F4.1 | không có đề nghị: G-console |
| F5 `DECLINE_DRAW`, `DRAW_DECLINED` (nút và đi quân) | F5.1, F5.2 | |
| F6 `RESIGN` | F6.1, F6.2 | sau khi hết ván: G-console |
| G1 `ERROR` BAD_FORMAT / INVALID_STATE | G1.1 | Mục G (console) |

Các test tự động phủ cùng các trường hợp này:

- JUnit: `mvn -B package`, 808 test.
- Live test qua TCP: `tools/live-test/README.md`, 84 trường hợp.
- Client-check: `tools/client-check`, 46 trường hợp trên GUI thật.
