"""Dữ liệu kịch bản demo 25 phút, dùng chung cho báo cáo và file kịch bản riêng.

Các message và con số dưới đây đã chạy thử trên server thật (bản bộ nhớ, cùng code Lobby/GameRoom)
qua socket ngày 21/12/2026: Elo -11/+11 và +14, TIMEOUT, NO_FIRST_MOVE, MATCH_TIMEOUT, thứ tự message.
"""

SERVER_IP = "192.168.1.10"

SERVER_CMD = ("java -jar server/target/chess-server.jar 5050 --scan=1 --widen=2 "
              "--match-timeout=15 --invite-timeout=10 --clock=60")

MACHINES = [
    ("Máy 1 (Windows, máy của Khang)",
     f"Wi-Fi, IP ví dụ {SERVER_IP} (xem lại bằng `ipconfig` trước giờ demo)",
     "MySQL (cổng 3307) · server cổng 5050 (terminal T1) · client Swing khang (T2) · client --console lan (T3) · MySQL Workbench"),
    ("Máy 2 (MacBook)",
     "cùng mạng Wi-Fi",
     f"client Swing minh (terminal M1, lúc đầu đăng ký tài khoản nam) · client Swing binh (terminal M2); kết nối tới {SERVER_IP}:5050"),
]

ACCOUNTS = [
    ("khang", "123456", "1001", "1500", "Máy 1, Swing"),
    ("minh", "123456", "1002", "1450", "Máy 2, Swing (M1)"),
    ("lan", "123456", "1003", "1200", "Máy 1, --console (T3)"),
    ("anh", "123456", "1004", "1320", "dự phòng (không dùng)"),
    ("binh", "123456", "1005", "1610", "Máy 2, Swing (M2)"),
    ("nam", "123456", "server cấp", "1200", "đăng ký mới ở bước 1"),
]

PREPARE = [
    "Máy 1: bật MySQL cổng 3307 (task `OnlineChess-MySQL3307` hoặc đoạn PowerShell trong README) và xóa dữ liệu cũ để "
    "ratings và bạn bè về như bảng tài khoản: `& 'C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysql.exe' -h 127.0.0.1 "
    "-P 3307 -u chess -p chess -e \"DROP TABLE IF EXISTS game_moves, games, friends, users;\"`.",
    "Máy 1: `mvn -B package` (hoặc dùng jar đã build). Mở PowerShell T1 trong thư mục repo, chạy: `" + SERVER_CMD + "`. "
    "Server tự tạo bảng và thêm 5 tài khoản test; dòng đầu log: `Chess server listening on port 5050 (scan 1 s, widen 2 s, "
    "match timeout 15 s, invite timeout 10 s, clock 60 s, first move 30 s); accounts in MySQL, 5 players (test accounts added)`.",
    "Máy 1: `ipconfig` lấy IPv4 của Wi-Fi; tường lửa Windows đã cho phép Java (TCP 5050). Mở sẵn terminal T2, T3 và "
    "MySQL Workbench (kết nối `Online Chess 3307`) với các câu SELECT ở bước 10.",
    f"Máy 2: chép `client/target/chess-client.jar` sang; kiểm tra `nc -vz {SERVER_IP} 5050`; mở sẵn 2 terminal M1, M2.",
    "Phóng to chữ terminal; xếp cửa sổ để thấy cùng lúc log server (T1) và client. Tham số rút ngắn thời gian: lời mời 10 s, "
    "tìm trận 15 s, RANKED nới khoảng mỗi 2 s, đồng hồ 60 s mỗi bên (nước đầu vẫn 30 s: trắng phải đi ngay).",
]

# Mỗi bước: (thời gian trong khung 25 phút, tiêu đề, máy, thao tác, kết quả mong đợi, dòng log server cần chỉ)
STEPS = [
    ("00:00–06:00", "Trình bày slide 1–10", "Máy chiếu",
     ["Tóm tắt app, kiến trúc, ý tưởng protocol, điểm nổi bật, kế hoạch demo (không đi chi tiết)."],
     ["Hết slide 10 lúc 06:00."], []),
    ("06:00–07:00", "Bước 0. Bố trí hai máy", "Máy 1",
     ["Chỉ terminal T1 đang chạy server, IP Wi-Fi của Máy 1; giải thích: server ở Máy 1, client ở cả Máy 1 và Máy 2."],
     ["Log khởi động có cổng 5050 và `accounts in MySQL, 5 players`."],
     ["Chess server listening on port 5050 (...); accounts in MySQL, 5 players (test accounts added)"]),
    ("07:00–08:15", "Bước 1. Đăng ký", "Máy 2 (M1)",
     [f"M1: `java -jar chess-client.jar {SERVER_IP} 5050` → Đăng ký với tên `Khang`, mật khẩu `123456`.",
      "Đăng ký lại với tên `nam`, mật khẩu `123456` (nhập lại mật khẩu)."],
     ["Lần 1 báo tên đã có người dùng (không phân biệt hoa thường).",
      "Lần 2: \"Đăng ký thành công! Hãy đăng nhập.\"; server cấp id ngẫu nhiên 4 ký tự."],
     ["RECV from [client-…] REGISTER|Khang|123456", "SEND to   [client-…] REGISTER_FAIL|USERNAME_TAKEN",
      "RECV from [client-…] REGISTER|nam|123456", "SEND to   [client-…] REGISTER_OK|<id>"]),
    ("08:15–09:45", "Bước 2. Đăng nhập, danh sách online", "Máy 1 (T2), Máy 2 (M1, M2)",
     ["T2: `java -jar client/target/chess-client.jar localhost 5050`, đăng nhập khang/123456.",
      "M1 (cửa sổ vừa đăng ký): đăng nhập minh/123456.",
      f"M2: mở client thứ hai tới {SERVER_IP}; đăng nhập khang/123456 → bị từ chối; binh/abc → sai mật khẩu; binh/123456 → vào sảnh."],
     ["Mỗi lần có người vào, mọi client nhận cả danh sách mới (bạn trước, rồi theo tên).",
      "khang thấy binh (1610) và minh (1450), cả hai IDLE, chưa là bạn (N)."],
     ["SEND to   [client-… 1001/khang] LOGIN_OK|1500|1001", "SEND to   [client-…] LOGIN_FAIL|ALREADY_ONLINE",
      "SEND to   [client-…] LOGIN_FAIL|WRONG_CREDENTIALS",
      "SEND to   [client-… 1001/khang] ONLINE_LIST|2|1005:binh:1610:IDLE:N|1002:minh:1450:IDLE:N"]),
    ("09:45–11:00", "Bước 3. Kết bạn hai chiều", "Máy 1 (khang), Máy 2 (minh, binh)",
     ["khang chọn minh trong danh sách → Kết bạn. minh mở chuông → Chấp nhận.",
      "binh chọn khang → Kết bạn. khang mở chuông → Từ chối.",
      "Workbench: `SELECT * FROM friends;`"],
     ["khang và minh nhận ADD_FRIEND_OK; minh lên đầu danh sách của khang với cờ Y; nút Mời sáng.",
      "binh và khang đều nhận FRIEND_DECLINED.",
      "Bảng friends có hai dòng đối ứng (1001,1002) và (1002,1001)."],
     ["RECV from [client-… 1001/khang] ADD_FRIEND|1002", "SEND to   [client-… 1002/minh] FRIEND_REQUEST|1001|khang",
      "RECV from [client-… 1002/minh] ACCEPT_FRIEND|1001",
      "SEND to   [client-… 1001/khang] ONLINE_LIST|2|1002:minh:1450:IDLE:Y|1005:binh:1610:IDLE:N",
      "SEND to   [client-… 1005/binh] FRIEND_DECLINED|1001"]),
    ("11:00–12:45", "Bước 4. Phòng chờ, mời chơi, từ chối, hết hạn", "Máy 1 (khang), Máy 2 (minh)",
     ["khang: Tạo phòng (mã hiện ở Phòng chờ) → Mời minh. minh: chuông → Từ chối.",
      "khang Mời minh lần nữa; minh không trả lời 10 giây.",
      "(*) khang Mời rồi Hủy lời mời.",
      "khang Mời minh; minh Chấp nhận."],
     ["CREATE_ROOM_OK|R00000001; minh nhận INVITED|R00000001|1001|khang; khang nhận INVITE_DECLINED, phòng vẫn còn.",
      "Sau 10 s cả hai nhận INVITE_EXPIRED với TIMEOUT.",
      "(*) CANCEL_INVITE_OK cho khang, minh nhận INVITE_EXPIRED|1001|CANCELLED.",
      "Cả hai nhận MATCH_FOUND phòng R00000001, mode INVITE, clock 60; màu ngẫu nhiên."],
     ["SEND to   [client-… 1001/khang] CREATE_ROOM_OK|R00000001",
      "SEND to   [client-… 1002/minh] INVITED|R00000001|1001|khang",
      "SEND to   [client-… 1001/khang] INVITE_EXPIRED|1002|TIMEOUT",
      "SEND to   [client-… 1001/khang] MATCH_FOUND|R00000001|<màu>|minh|1450|INVITE|60"]),
    ("12:45–14:00", "Bước 5. Đi quân, đề nghị hòa (ván INVITE)", "Máy 1, Máy 2",
     ["Người cầm Trắng đi ngay e2–e4 (trong 30 s). Đen đi e7–e5.",
      "Đen bấm ½ Hòa; Trắng Từ chối. Trắng bấm ½ Hòa; Đen Đồng ý."],
     ["Hai bàn cờ cùng cập nhật theo FEN trong MOVED; đồng hồ đen bắt đầu chạy sau nước đầu của trắng.",
      "DRAW_OFFERED → DRAW_DECLINED; sau đó GAME_OVER DRAW AGREED, điểm thay đổi 0 (ván bạn bè)."],
     ["SEND to   [client-… 1002/minh] MOVED|R00000001|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|60000|60000",
      "SEND to   [client-…] DRAW_OFFERED|R00000001", "SEND to   [client-…] DRAW_DECLINED|R00000001",
      "SEND to   [client-…] GAME_OVER|R00000001|DRAW|AGREED|0"]),
    ("14:00–16:00", "Bước 6. Bảng xếp hạng, ghép RANKED, chiếu hết, Elo", "Máy 1 (khang), Máy 2 (binh)",
     ["khang mở Xếp hạng.",
      "khang bấm Đấu xếp hạng, ngay sau đó binh bấm Đấu xếp hạng.",
      "Chiếu hết 4 nước: Trắng f2–f3, Đen e7–e5, Trắng g2–g4, Đen d8–h4#.",
      "khang mở lại Xếp hạng."],
     ["LEADERBOARD: khang hạng 2/6 (binh 1610, khang 1500, minh 1450, anh 1320, lan 1200, nam 1200).",
      "Lệch 110 điểm > 100 nên chưa ghép; sau 2 s khoảng nới thành 150 → MATCH_FOUND phòng R00000002, mode RANKED.",
      "Đen thắng CHECKMATE. Nếu khang Trắng: khang −11 (1489), binh +11 (1621). Nếu khang Đen: khang +21 (1521), binh −21 (1589).",
      "Bảng xếp hạng hiện rating mới."],
     ["SEND to   [client-… 1001/khang] LEADERBOARD|2|6|1:1005:binh:1610|2:1001:khang:1500|3:1002:minh:1450|…",
      "SEND to   [client-… 1001/khang] MATCH_FOUND|R00000002|WHITE|binh|1610|RANKED|60",
      "SEND to   [client-… 1001/khang] GAME_OVER|R00000002|BLACK_WIN|CHECKMATE|-11"]),
    ("16:00–17:00", "Bước 7. Ghép RANDOM, xin thua, hủy tìm", "Máy 1 (khang), Máy 2 (minh, binh)",
     ["khang và minh bấm Đấu nhanh. Trắng đi một nước; Đen bấm Xin thua → xác nhận.",
      "binh bấm Đấu nhanh rồi Hủy tìm."],
     ["Khoảng 0,5 s sau người thứ hai: MATCH_FOUND phòng R00000003, mode RANDOM. GAME_OVER … RESIGN|0.",
      "binh nhận FIND_MATCH_OK rồi CANCEL_MATCH_OK; mọi người thấy trạng thái SEARCHING rồi IDLE."],
     ["SEND to   [client-…] MATCH_FOUND|R00000003|<màu>|…|RANDOM|60",
      "SEND to   [client-…] GAME_OVER|R00000003|WHITE_WIN|RESIGN|0",
      "SEND to   [client-… 1005/binh] CANCEL_MATCH_OK"]),
    ("17:00–19:15", "Bước 8. Hết giờ; trong lúc chờ: hết hạn tìm trận và lỗi giao thức", "Cả hai máy",
     ["khang và minh bấm Đấu nhanh → phòng R00000004. Trắng đi e2–e4; Đen KHÔNG đi (đồng hồ đen 60 s).",
      "Trong lúc chờ: binh bấm Đấu nhanh một mình, không hủy.",
      "Trong lúc chờ, T3 (Máy 1): `java -jar client/target/chess-client.jar --console localhost 5050`, gõ lần lượt: "
      "`MOVE|R00000004|e2e4`, `HELLO`, `LOGIN|lan`, `LOGIN_OK|1200|1003`, `LOGIN|lan|123456`, `FIND_MATCH|BLITZ`, "
      "`CANCEL_MATCH`, `INVITE|1002`, `ADD_FRIEND|ZZZZ`."],
     ["Đồng hồ đen về 0 → GAME_OVER|R00000004|WHITE_WIN|TIMEOUT|0 cho cả hai (server tự báo, không chờ nước đi).",
      "Sau 15 s binh nhận MATCH_TIMEOUT|RANDOM và về IDLE.",
      "Lần lượt: ERROR|INVALID_STATE|MOVE (chưa đăng nhập), ERROR|BAD_FORMAT|HELLO, ERROR|BAD_FORMAT|LOGIN, "
      "ERROR|BAD_FORMAT|LOGIN_OK (sai chiều), LOGIN_OK|1200|1003 + ONLINE_LIST, ERROR|BAD_FORMAT|FIND_MATCH, "
      "ERROR|INVALID_STATE|CANCEL_MATCH, INVITE_FAIL|NOT_FRIEND, ADD_FRIEND_FAIL|USER_NOT_FOUND. Kết nối vẫn mở sau mỗi lỗi."],
     ["SEND to   [client-…] GAME_OVER|R00000004|WHITE_WIN|TIMEOUT|0",
      "SEND to   [client-… 1005/binh] MATCH_TIMEOUT|RANDOM",
      "SEND to   [client-…] ERROR|BAD_FORMAT|HELLO",
      "SEND to   [client-… 1003/lan] INVITE_FAIL|NOT_FRIEND"]),
    ("19:15–20:45", "Bước 9. Mất kết nối khi đang chơi (RANKED)", "Máy 1 (khang), Máy 2 (minh)",
     ["khang và minh bấm Đấu xếp hạng (lệch ≤ 100 nên ghép ngay) → phòng R00000005. Trắng đi một nước.",
      "Máy 2: ở terminal M1 nhấn Ctrl+C để tắt hẳn client minh (không bấm Xin thua)."],
     ["Server thấy socket đóng: minh thua DISCONNECT; khang nhận GAME_OVER … DISCONNECT với Elo của mình: "
      "+14 (nếu bước 6 khang còn 1489) hoặc +13 (nếu 1521). minh biến khỏi danh sách online của mọi người."],
     ["SEND to   [client-… 1001/khang] GAME_OVER|R00000005|WHITE_WIN|DISCONNECT|+14",
      "SEND to   [client-… 1001/khang] ONLINE_LIST|2|…"]),
    ("20:45–22:15", "Bước 10. Dữ liệu MySQL, Elo và log", "Máy 1",
     ["Workbench: `SELECT id, username, rating FROM users ORDER BY rating DESC;`",
      "`SELECT game_id, room, white_id, black_id, mode, result, reason, white_change, black_change FROM games;`",
      "`SELECT game_id, ply, player_id, uci, white_ms, black_ms FROM game_moves ORDER BY game_id, ply;`",
      "Mở biểu tượng Log message trên client khang; cuộn log T1."],
     ["users: rating đã đổi theo hai ván RANKED (bước 6, 9).",
      "games: 5 dòng R00000001 INVITE DRAW AGREED · R00000002 RANKED CHECKMATE · R00000003 RANDOM RESIGN · "
      "R00000004 RANDOM TIMEOUT · R00000005 RANKED DISCONNECT; điểm thay đổi khác 0 chỉ ở RANKED.",
      "game_moves: mỗi nước hợp lệ một dòng (ply, UCI, đồng hồ), gắn game_id khi ván kết thúc.",
      "Log ở cả hai đầu in nguyên văn SEND/RECV."], []),
    ("22:15–23:00", "Bước 11. Đăng xuất", "Máy 2 (binh)",
     ["binh bấm Đăng xuất."],
     ["Không có phản hồi; server đóng kết nối; khang và lan nhận ONLINE_LIST không còn binh."],
     ["RECV from [client-… 1005/binh] LOGOUT", "SEND to   [client-… 1001/khang] ONLINE_LIST|1|1003:lan:1200:IDLE:N"]),
    ("23:00–25:00", "Dự phòng, hỏi đáp", "—",
     ["Nếu trễ giờ: bỏ các mục (*) và phần lỗi giao thức ở bước 8 (còn trong báo cáo)."], [], []),
]

# Chức năng tính điểm → bước demo
COVERAGE = [
    ("Đăng ký (server cấp id, trùng tên không phân biệt hoa thường)", "1"),
    ("Đăng nhập, xác thực, từ chối đăng nhập trùng / sai mật khẩu", "2"),
    ("Danh sách người chơi online (server tự gửi khi có thay đổi)", "2, 3, 7, 9, 11"),
    ("Kết bạn hai chiều (gửi, chấp nhận, từ chối)", "3"),
    ("Bảng xếp hạng", "6"),
    ("Ghép ngẫu nhiên (RANDOM), hủy tìm, hết hạn tìm", "7, 8"),
    ("Ghép theo trình độ (RANKED, nới khoảng)", "6, 9"),
    ("Tạo phòng, mời, nhận / từ chối / hết hạn / hủy lời mời", "4"),
    ("Đi quân, server kiểm tra nước hợp lệ, đồng bộ FEN", "5, 6"),
    ("Chiếu hết, báo thắng/thua cho hai bên", "6"),
    ("Đề nghị hòa, đồng ý / từ chối", "5"),
    ("Xin thua", "7"),
    ("Hết giờ (đồng hồ cờ)", "8"),
    ("Mất kết nối khi đang chơi", "9"),
    ("Tính Elo do server quyết định (chỉ RANKED)", "6, 9, 10"),
    ("Lưu MySQL: users, friends, games, game_moves", "3, 10"),
    ("Log mọi message ở client và server", "mọi bước, 10"),
    ("Xử lý lỗi giao thức (BAD_FORMAT, INVALID_STATE)", "8"),
    ("Đăng xuất", "11"),
    ("Client và server trên hai máy qua Wi-Fi", "0–11"),
]

BACKUP = [
    "Wi-Fi phòng học chặn kết nối giữa hai máy: phát hotspot từ điện thoại, nối cả hai máy, chạy lại `ipconfig` để lấy IP mới.",
    "Máy 2 không kết nối được: kiểm tra tường lửa Windows (cho phép Java, TCP 5050) và `nc -vz <IP> 5050` trên Mac.",
    "Màu quân ngẫu nhiên: luôn để người cầm Trắng đi trước; con số Elo ở bước 6 và 9 đã ghi cho cả hai trường hợp.",
    "Trắng phải đi nước đầu trong 30 s, nếu không ván bị hủy (ABORTED|NO_FIRST_MOVE) – nếu lỡ xảy ra thì giải thích luôn đây là một chức năng.",
    "Server chạy với MySQL: nếu MySQL chưa bật server sẽ không khởi động; bật MySQL trước (README, mục MySQL).",
]
