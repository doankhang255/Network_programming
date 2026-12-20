# Ghép trận RANDOM

Lobby xử lý lần lượt từng yêu cầu. Nếu ghép ngay khi người thứ hai vào, người đầu chỉ có một đối thủ để chọn. Vì vậy Lobby mở một đợt chờ 500 ms khi đủ hai người. Người đến sau không kéo dài thời hạn này.

## Dữ liệu

```mermaid
flowchart LR
    A["FIND_MATCH + mode"] --> B["Lobby.findMatch"]
    B --> C["Matchmaker.add lưu session, mode, rating, joinedAt"]
    C --> D["queue theo thứ tự vào"]
    D -->|RANDOM| E["matchRandom lọc người còn chờ"]
    E --> F["Giữ người đầu, Collections.shuffle phần còn lại"]
    F --> G["Ghép mỗi hai người liền nhau"]
    G -->|Người lẻ giữ nguyên joinedAt| D
    D -->|RANKED| H["matchRanked chọn theo rating và thời gian chờ"]
    G --> I["Danh sách Pair"]
    H --> I
    I --> J["Lobby.startMatches rồi startGame"]
    J --> K["MATCH_FOUND cho hai client trong mỗi phòng"]
```

## Trình tự

```mermaid
sequenceDiagram
    participant C as Client
    participant L as Lobby
    participant M as Matchmaker
    participant T as Scheduler
    C->>L: FIND_MATCH khi IDLE
    L-->>C: FIND_MATCH_OK
    L->>M: add
    L->>T: Hẹn timeout riêng cho người chơi
    L-->>C: SEARCHING qua ONLINE_LIST cho người khác
    alt RANKED
        L->>M: matchRanked ngay và khi quét định kỳ
    else RANDOM đủ hai người và chưa có timer
        L->>T: Hẹn một lần sau 500 ms
    else RANDOM còn thiếu người hoặc đã có timer
        Note over L: Giữ nguyên hàng đợi và thời hạn
    end
    opt Hủy tìm, hết hạn hoặc mất kết nối
        L->>M: remove người rời hàng đợi
    end
    T-->>L: Đến hạn RANDOM, đưa tác vụ vào Lobby
    L->>M: matchRandom với ThreadLocalRandom
    M-->>L: Các cặp còn hợp lệ, có thể rỗng
    loop Mỗi cặp
        L->>T: Hủy timeout của hai người
        L->>L: startGame tạo phòng và chọn màu
        L-->>C: MATCH_FOUND
    end
```

## Lựa chọn

| Cách ghép | Ưu điểm | Nhược điểm |
|---|---|---|
| Ghép ngay khi đủ hai người | Ít chờ | Với Lobby xử lý tuần tự, đối thủ phụ thuộc thứ tự vào |
| Chờ 500 ms rồi xáo trộn cả nhóm | Mọi người có cơ hội như nhau | Khi lẻ, người chờ lâu nhất có thể tiếp tục bị bỏ qua |
| Chờ 500 ms, giữ người đầu và xáo trộn phần còn lại | Người chờ lâu nhất có đối thủ ngẫu nhiên và luôn được ghép nếu đủ người | Thêm tối đa một đợt chờ trước khi xét ghép, cần danh sách tạm |

Chọn cách thứ ba vì server đã có Scheduler và mỗi người có timeout riêng. Người lẻ giữ nguyên vị trí và thời điểm vào hàng đợi. Nếu chỉ có hai người thì chỉ có một cặp khả dĩ. Nhiều lượt có thể lặp lại cùng một đối thủ. RANKED vẫn xét khoảng điểm và thời gian chờ riêng.
