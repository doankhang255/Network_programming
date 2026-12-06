# Benchmark – từng message và từng lựa chọn (01/12/2026)

Máy đo: máy ảo Linux 2 CPU, Java 21, MySQL 8.0 chạy cùng máy, PBKDF2 100 000 vòng. Máy ảo 2 CPU nên số dao động
khoảng ±30 % giữa các lần chạy; trên máy khác số sẽ khác. Mọi số là **median / p95, mili giây** (trừ mục 6).

Chạy lại (cần MySQL như phần test MySQL trong README):

```
CHESS_BENCH=1 CHESS_TEST_DB=/duong/dan/db-test.properties mvn -q -pl server -am test -Dtest=MessageBenchmark -Dsurefire.failIfNoSpecifiedTests=false
```

Biến môi trường thêm: `BENCH_SECTIONS=2,3` (chỉ chạy vài mục), `BENCH_CROWDS=0,200` (số người online thêm ở mục 1),
`BENCH_N=10,100,500` (số người online ở mục 2). Không có `CHESS_TEST_DB` thì bỏ các cột MySQL.
Kết quả in ra và ghi vào `server/target/benchmark-messages.md`.

"Trước" = code trước khi tối ưu (đo cùng máy, cùng ngày). "Sau" = code hiện tại.

## 1. Từng message qua TCP (localhost)

Thời gian từ lúc client gửi tới lúc nhận được message ở cột "Chờ". Hai lựa chọn: nơi lưu (RAM / MySQL) và số người
khác đang online (0 / 200; mỗi lần ai đó đổi trạng thái, server gửi ONLINE_LIST cho tất cả).

Code trước: với 200 người online, server hết bộ nhớ (OutOfMemoryError, heap 2 GB) nên không có số. Lý do ở mục 2.

| Message | Chờ | RAM trước | RAM sau | MySQL trước | MySQL sau | RAM sau, 200 online | MySQL sau, 200 online |
|---|---|---:|---:|---:|---:|---:|---:|
| ERROR (dòng sai) | ERROR | 0.38 / 0.92 | 0.25 / 1.47 | 0.22 / 0.45 | 0.26 / 0.47 | 0.31 / 0.47 | 0.34 / 0.48 |
| LOGIN đúng | LOGIN_OK | 1.08 / 4.74 | 1.14 / 5.81 | 27.33 / 36.98 | 26.00 / 32.62 | 9.20 / 14.04 | 33.52 / 38.51 |
| LOGIN sai mật khẩu | LOGIN_FAIL | 0.39 / 2.79 | 0.40 / 5.14 | 28.62 / 34.99 | 25.16 / 32.90 | 0.26 / 1.33 | 24.97 / 30.17 |
| REGISTER mới | REGISTER_OK | 0.35 / 3.35 | 0.70 / 8.26 | 30.13 / 34.69 | 28.56 / 37.32 | 0.26 / 0.80 | 28.10 / 34.44 |
| REGISTER trùng tên | REGISTER_FAIL | 0.30 / 2.53 | 0.41 / 4.95 | 0.55 / 2.92 | 0.63 / 3.74 | 0.24 / 0.45 | 0.61 / 0.95 |
| ADD_FRIEND (người kia offline) | ADD_FRIEND_OK | 0.29 / 0.44 | 0.16 / 1.77 | 1.41 / 2.60 | 1.95 / 3.65 | 0.36 / 0.68 | 1.82 / 2.48 |
| ADD_FRIEND đã là bạn | ADD_FRIEND_FAIL | 0.27 / 0.38 | 0.12 / 0.23 | 0.85 / 2.14 | 1.08 / 1.96 | 0.37 / 0.52 | 1.01 / 1.48 |
| **LEADERBOARD (20 000 tài khoản)** | LEADERBOARD | 3.45 / 5.38 | 2.93 / 5.71 | **15.35 / 20.74** | **1.17 / 1.99** | 3.40 / 5.93 | 1.15 / 2.95 |
| FIND_MATCH | FIND_MATCH_OK | 0.24 / 0.69 | 0.24 / 0.43 | 0.19 / 0.31 | 0.34 / 0.60 | 3.12 / 5.14 | 3.92 / 6.70 |
| CANCEL_MATCH | CANCEL_MATCH_OK | 0.23 / 0.40 | 0.17 / 0.31 | 0.21 / 0.43 | 0.32 / 0.59 | 2.74 / 4.64 | 3.19 / 4.58 |
| INVITE | INVITE_OK | 0.26 / 0.41 | 0.17 / 0.25 | 0.43 / 0.63 | 0.76 / 1.79 | 0.35 / 0.61 | 0.69 / 0.89 |
| DECLINE_INVITE | INVITE_DECLINED (người mời) | 0.25 / 0.45 | 0.10 / 0.14 | 0.20 / 0.29 | 0.34 / 0.53 | 0.35 / 0.62 | 0.36 / 0.54 |
| ACCEPT_INVITE | MATCH_FOUND (người mời) | 0.30 / 0.51 | 0.24 / 0.67 | 0.25 / 0.35 | 0.37 / 0.67 | 0.38 / 1.66 | 0.37 / 1.07 |
| MOVE hợp lệ | MOVED | 0.20 / 0.87 | 0.19 / 0.42 | 0.15 / 0.26 | 0.19 / 0.36 | 0.27 / 1.44 | 0.30 / 1.15 |
| MOVE sai lượt | MOVE_REJECTED | 0.10 / 0.30 | 0.10 / 0.23 | 0.09 / 0.19 | 0.10 / 0.19 | 0.13 / 0.85 | 0.20 / 0.95 |
| OFFER_DRAW | DRAW_OFFERED (đối thủ) | 0.07 / 0.13 | 0.07 / 0.19 | 0.08 / 0.14 | 0.08 / 0.13 | 0.11 / 0.60 | 0.15 / 0.56 |
| DECLINE_DRAW | DRAW_DECLINED (người đề nghị) | 0.07 / 0.11 | 0.06 / 0.12 | 0.07 / 0.12 | 0.08 / 0.12 | 0.07 / 0.42 | 0.11 / 0.52 |
| ACCEPT_DRAW (INVITE, ghi bảng games) | GAME_OVER | 0.18 / 0.32 | 0.18 / 0.30 | 1.69 / 2.94 | 2.22 / 4.06 | 0.20 / 0.83 | 4.46 / 8.36 |
| RESIGN (INVITE, ghi bảng games) | GAME_OVER | 0.19 / 0.35 | 0.12 / 0.39 | 1.66 / 3.42 | 2.25 / 5.36 | 0.16 / 0.66 | 3.93 / 6.15 |
| RESIGN (RANKED: games + 2 rating) | GAME_OVER | 0.22 / 0.38 | 0.29 / 0.64 | 2.09 / 3.92 | 2.81 / 4.73 | 0.19 / 0.72 | 4.62 / 8.40 |
| LOGOUT | ONLINE_LIST (người khác) | 0.27 / 0.50 | 0.42 / 1.02 | 0.33 / 0.56 | 0.42 / 0.73 | 1.29 / 2.62 | 3.50 / 5.57 |

Đọc bảng:

- Chênh lệch dưới 1 ms giữa "trước" và "sau" là dao động của máy ảo, không phải thay đổi của code.
- LOGIN / REGISTER với MySQL mất ~25–30 ms gần hết là PBKDF2 100 000 vòng (một lần băm). Đây là chi phí cố ý.
- LEADERBOARD với MySQL: 15.35 → 1.17 ms (nhanh hơn 13 lần), xem mục 4.
- Với 200 người online, FIND_MATCH / CANCEL_MATCH / LOGOUT / LOGIN chậm thêm 2–8 ms: mỗi message này làm server gửi
  ONLINE_LIST (~9 KB) cho 200 người, và 200 thread ghi tranh 2 CPU. Các message khác gần như không đổi.

## 2. ONLINE_LIST khi có N người online (Lobby thread, không mạng)

Một lần đổi trạng thái = gửi ONLINE_LIST cho N người, mỗi bản có N−1 người. Đo thời gian Lobby thread bận cho một
lần gửi, và số byte của một lần gửi.

- Cách cũ: với mỗi người nhận, dựng lại danh sách `OnlinePlayer`, sắp xếp, rồi encode có kiểm tra từng phần tử.
- Cách mới: sắp xếp một lần, mỗi người chơi encode một lần (`id:name:rating:status:`), mỗi người nhận chỉ ghép chuỗi
  và thêm cờ Y/N.

| N online | cách cũ | cách mới | nhanh hơn | byte / một lần gửi |
|---:|---:|---:|---:|---:|
| 10 | 0.77 / 1.14 | 0.01 / 0.04 | ~97× | 2 251 |
| 100 | 15.52 / 47.22 | 0.59 / 1.01 | ~27× | 229 466 |
| 500 | 304.58 / 323.54 | 9.99 / 12.09 | ~30× | 5 747 766 |
| 1 000 | 1 177.31 / 1 219.76 | 40.33 / 42.45 | ~29× | 22 995 516 |
| 2 000 | 4 741.05 / 4 842.62 | 167.90 / 180.00 | ~28× | 91 993 016 |

Số byte tăng theo N² (do message list quy định gửi cả danh sách cho mọi người), nên không thể nhỏ hơn được nếu
giữ đúng message list. Thứ còn tối ưu được là bộ nhớ chờ gửi:

- Cũ: client đọc chậm thì các ONLINE_LIST cũ xếp hàng trong outbox → với 200 người online server hết 2 GB RAM.
- Mới: trong outbox mỗi kết nối chỉ giữ **bản ONLINE_LIST mới nhất** chưa gửi (bản cũ hơn bị bỏ, vì bản mới đã chứa
  đủ thông tin), và outbox vượt 8 MB thì đóng kết nối đó. Ghi trong PROTOCOL.md, quyết định 24.

## 3. Nhiều LOGIN cùng lúc và một LEADERBOARD gửi giữa lúc đó (MySQL)

Hai lựa chọn: kiểm tra mật khẩu (PBKDF2) **trong Lobby thread** (như message list ghi) hoặc **trên thread đọc của
chính client đó** (Lobby chỉ làm phần "đã online chưa → IDLE"). LEADERBOARD do một người đã online gửi ngay sau khi
các LOGIN bắt đầu.

| Băm mật khẩu ở | LOGIN cùng lúc | tổng thời gian | LOGIN chậm nhất | LEADERBOARD phải chờ |
|---|---:|---:|---:|---:|
| Lobby thread | 20 | 501 | 498 | 495.9 |
| Lobby thread | 100 | 2 700 | 2 674 | 1 495.2 |
| thread đọc của client | 20 | 262 | 258 | 39.1 |
| thread đọc của client | 100 | 1 409 | 752 | 53.9 |

Băm trong Lobby thread: mọi request khác (LEADERBOARD, MOVE, INVITE…) phải xếp hàng sau các lần băm, chờ tới 1.5 s.
Băm trên thread đọc: 2 CPU cùng làm nên tổng thời gian giảm một nửa, và request khác chỉ chờ ~40–55 ms.
Code dùng cách thứ hai (`MessageDispatcher`, ghi trong PROTOCOL.md mục 6). Phần "đã online chưa" vẫn làm trong Lobby
thread, nên hai lần LOGIN cùng tài khoản vẫn chỉ có một lần thành công.

## 4. LEADERBOARD theo số tài khoản (store, không mạng)

- Cách cũ: đọc cả bảng đã sắp xếp (`ranking()`), lấy 20 dòng đầu và tìm hạng của người hỏi.
- Cách mới: RAM giữ 20 người tốt nhất trong một lượt duyệt + đếm số người xếp trên; MySQL dùng index:
  `ORDER BY rating DESC … LIMIT 20` và `COUNT(*)` người xếp trên (đúng cách message list mô tả).

| tài khoản | RAM cũ | RAM mới | MySQL cũ | MySQL mới |
|---:|---:|---:|---:|---:|
| 1 000 | 0.24 / 0.79 | 0.21 / 0.26 | 0.95 / 1.56 | 0.58 / 1.29 |
| 10 000 | 2.93 / 4.89 | 1.70 / 1.94 | 6.69 / 7.99 | 1.18 / 2.48 |
| 40 000 | 10.90 / 18.11 | 5.92 / 6.42 | 24.73 / 38.57 | 4.00 / 6.21 |

## 5. Quét hàng đợi RANKED khi Q người chờ mà không ghép được ai

Lobby quét hàng đợi mỗi giây. Q người, rating cách nhau 400 nên không cặp nào ghép được (trường hợp xấu nhất).

| Q đang chờ | một lần quét |
|---:|---:|
| 100 | 0.11 / 1.69 |
| 500 | 0.20 / 0.54 |
| 1 000 | 0.90 / 1.01 |

Dưới 1 ms cho 1 000 người chờ: không cần tối ưu. (Không đo Q lớn hơn vì phần chuẩn bị — đăng nhập Q người, mỗi lần
gửi ONLINE_LIST cho tất cả — tốn O(Q³).)

## 6. Đọc / tạo một dòng (MessageCodec), micro giây

| việc | µs |
|---|---:|
| parse MOVE (client gửi) | 1.08 |
| encode MOVED (có FEN) | 2.56 |
| encode ONLINE_LIST 100 người | 100.84 |
| parse ONLINE_LIST 100 người (client) | 94.95 |

Codec nhanh hơn mạng rất nhiều (0.1–0.3 ms một message ở mục 1). Server không encode ONLINE_LIST bằng codec nữa (mục 2).

## Kết luận

| Vấn đề | Trước | Sau |
|---|---|---|
| 200 người online | server hết RAM (2 GB) | chạy được; các message đổi trạng thái chậm thêm 2–8 ms |
| ONLINE_LIST, 1 000 online | 1.18 s Lobby thread bận / lần | 40 ms / lần |
| 100 LOGIN cùng lúc (MySQL) | request khác chờ 1.5 s | chờ ~54 ms |
| LEADERBOARD, 20 000 tài khoản (MySQL) | 15.35 ms | 1.17 ms |

Những message còn lại đã ở mức dưới 1 ms (RAM) hoặc 1–5 ms (MySQL, có ghi đĩa), nên không sửa thêm.
