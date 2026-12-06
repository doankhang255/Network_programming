# Benchmark – MySQL stores (2026-11-30T21:33:59)

> Đo ngày 30/11, trước khi tối ưu. Mục 3 (LEADERBOARD đọc cả bảng) là cách cũ; số đo mới và các tối ưu theo
> từng message ở [benchmark-messages.md](benchmark-messages.md).

Đo trong một máy ảo Linux 2 CPU: Java 21, MySQL 8.0.46 chạy cùng máy, driver MariaDB Connector/J 2.7.6
(máy đó không tải được mysql-connector-j từ Maven Central; SQL và MySQL server là như nhau). Máy ảo 2 CPU nên số
dao động khoảng ±30 % giữa các lần chạy; trên máy của anh số sẽ khác, chạy lại bằng lệnh trong README (mục Benchmark).

## 1. PBKDF2 (one LOGIN = one verify, one REGISTER = one hash)

| iterations | median | p95 |
|---:|---:|---:|
| 1,000 | 2.06 ms | 2.68 ms |
| 10,000 | 11.13 ms | 17.87 ms |
| 50,000 | 14.30 ms | 18.38 ms |
| 100,000 | 41.51 ms | 45.65 ms |
| 210,000 | 79.70 ms | 99.61 ms |
| 600,000 | 223.56 ms | 228.79 ms |

## 2. One store call (hash cost removed: 1 000 iterations), 1 000 players in the table

Median | p95 per call. MySQL without pool = new connection every call.

| operation | memory | MySQL, pool 4 | MySQL, no pool |
|---|---:|---:|---:|
| authenticate (LOGIN) | 0.00 ms / 0.00 ms | 0.77 ms / 1.39 ms | 3.15 ms / 6.03 ms |
| findById (ADD_FRIEND, INVITE) | 0.00 ms / 0.00 ms | 0.17 ms / 0.31 ms | 1.42 ms / 3.33 ms |
| isFriend (INVITE) | 0.00 ms / 0.00 ms | 0.04 ms / 0.12 ms | 1.76 ms / 3.33 ms |
| friendsOf (each ONLINE_LIST) | 0.01 ms / 0.01 ms | 0.15 ms / 0.29 ms | 1.35 ms / 2.50 ms |
| followersOf (status change) | 0.01 ms / 0.01 ms | 0.19 ms / 0.29 ms | 1.39 ms / 4.32 ms |
| register (REGISTER) | 0.00 ms / 0.00 ms | 1.77 ms / 2.58 ms | 3.98 ms / 6.68 ms |
| updateRatings 2 players (RANKED GAME_OVER) | 0.00 ms / 0.00 ms | 1.55 ms / 2.51 ms | 2.55 ms / 5.01 ms |
| ranking 1 000 rows (LEADERBOARD) | 0.38 ms / 0.88 ms | 1.28 ms / 1.58 ms | 2.67 ms / 5.74 ms |

## 3. LEADERBOARD: ranking() reads the whole table, the Lobby keeps the top 20

| players | memory | MySQL (pool) |
|---:|---:|---:|
| 5 | 0.00 ms / 0.01 ms | 0.07 ms / 0.15 ms |
| 100 | 0.02 ms / 0.07 ms | 0.20 ms / 0.28 ms |
| 1,000 | 0.22 ms / 0.29 ms | 1.05 ms / 1.14 ms |
| 10,000 | 1.87 ms / 2.31 ms | 10.79 ms / 11.03 ms |
| 40,000 | 6.52 ms / 8.32 ms | 35.68 ms / 53.98 ms |

## 4. Real server over TCP (localhost), PBKDF2 100 000 iterations for MySQL

LOGIN round trip = client sends LOGIN until it reads LOGIN_OK. Every LOGIN also sends
ONLINE_LIST to everybody online, and each copy calls friendsOf once (Lobby.broadcastOnlineList).

| case | memory | MySQL |
|---|---:|---:|
| one LOGIN, 0 players online | 1.38 ms / 4.05 ms | 31.75 ms / 42.32 ms |
| one LOGIN, 50 players online | 1.97 ms / 5.13 ms | 44.35 ms / 60.79 ms |
| one LOGIN, 200 players online | 1.90 ms / 5.21 ms | 86.44 ms / 106.95 ms |
| 20 LOGIN at the same moment: total / slowest | 5 ms / 2 ms | 795 ms / 795 ms |
| 100 LOGIN at the same moment: total / slowest | 62 ms / 47 ms | 4186 ms / 4158 ms |

While the Lobby thread runs a LOGIN, every other A–E request waits behind it (one queue).
