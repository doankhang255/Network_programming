# Kết bạn, mời chơi và phòng chờ

## Dữ liệu

~~~mermaid
flowchart TD
    A[LobbyPanel hoặc GamePanel] --> B[ChessClientApp.send]
    B --> C[ClientValidator.check]
    C -->|Hợp lệ| D[ServerConnection và TCP]
    C -->|Sai| E[Chặn và ghi log]
    D --> F[MessageCodec và MessageDispatcher]
    F --> G[Lobby.handle trên một thread]
    G --> H[Lobby.addFriend và answerFriend]
    H --> I[(MySQL friends)]
    I --> J[Hai dòng đối ứng]
    J --> K[friendsOfOnline và ONLINE_LIST]
    G --> L[waitingRooms theo ID chủ phòng]
    K --> M[Lobby.invite]
    L --> M
    M --> N[outgoing và incoming cùng timer]
    N --> O[acceptInvite hoặc mời chéo]
    O --> P[startGame tạo GameRoom]
    P --> Q[MATCH_FOUND cho hai bên]
    P --> R[GameRoom.move]
    R --> S[(game_moves với match_uuid và ply)]
    S -->|Ghi thành công| T[MOVED cho cả hai]
    S -->|Lỗi| U[undoMove và ERROR cho bên gửi]
    T --> V[GamePanel.moved nạp FEN và ghi lịch sử SAN]
~~~

## Thứ tự xử lý

~~~mermaid
sequenceDiagram
    participant A as Chủ phòng A
    participant L as Lobby
    participant B as Khách B
    participant C as Chủ phòng C
    A->>L: ADD_FRIEND với B
    L-->>A: FRIEND_SENT
    L-->>B: FRIEND_REQUEST từ A
    alt B từ chối
        B->>L: DECLINE_FRIEND
        L-->>A: FRIEND_DECLINED
        L-->>B: FRIEND_DECLINED
    else B đồng ý
        B->>L: ACCEPT_FRIEND
        L-->>A: ADD_FRIEND_OK và ONLINE_LIST
        L-->>B: ADD_FRIEND_OK và ONLINE_LIST
        A->>L: CREATE_ROOM
        L-->>A: CREATE_ROOM_OK với mã R1
        A->>L: INVITE R1 B
        L-->>B: INVITED R1 A
        Note over B,C: C là bạn đã xác nhận của B và đã tạo R2
        C->>L: INVITE R2 B
        L-->>B: INVITED R2 C
        alt B chọn A
            B->>L: ACCEPT_INVITE R1 A
            L->>L: Xóa lời đã chọn, chuyển cả hai sang PLAYING và khởi động timer
            L-->>A: MATCH_FOUND R1
            L-->>B: MATCH_FOUND R1
            L-->>C: INVITE_EXPIRED với ACCEPTED_OTHER
        else Chủ phòng A đóng khi đang chờ
            A->>L: CLOSE_ROOM R1
            L-->>A: CANCEL_INVITE_OK và CLOSE_ROOM_OK
            L-->>B: INVITE_EXPIRED với CANCELLED
            Note over B,C: Lời mời từ C vẫn còn
        end
    end
~~~

R1 và R2 trong sơ đồ viết tắt cho mã thực dạng R00000001. Mỗi chủ phòng có một phòng chờ. Lobby xử lý tuần tự nên yêu cầu tiếp theo phải kiểm tra lại trạng thái, mã và người gửi. Lời mời hết hạn hoặc bị từ chối giữ phòng cho chủ tiếp tục mời. Đăng xuất và mất kết nối bỏ phòng chờ. Mời chéo dùng phòng được mời trước.

## Thao tác trên Swing

```mermaid
flowchart TD
    A[Đăng nhập hoặc đăng ký] --> B[LoginPanel.submit]
    B --> C{Dữ liệu hợp lệ?}
    C -->|Không| D[Báo lỗi ngay tại ô nhập]
    C -->|Có| E[ChessClientApp.handle]
    E -->|LOGIN_OK| F[LobbyPanel.setPlayers nhận ONLINE_LIST]
    F -->|Người lạ| G[Thêm bạn và đợi xác nhận]
    G -->|ADD_FRIEND_OK và ONLINE_LIST| F
    F -->|Tạo phòng| H[createRoom không kèm người nhận]
    F -->|Mời bạn| I{Đã có phòng?}
    I -->|Chưa, xác nhận tạo| J[createRoom giữ ID trong inviteAfterCreate]
    J --> K[CREATE_ROOM]
    H --> K
    K -->|CREATE_ROOM_FAIL hoặc ERROR| L[roomFailed bỏ ID và mở lại nút]
    K -->|CREATE_ROOM_OK| M[roomCreated lưu mã phòng và hiện ghế]
    M -->|Có ID và vẫn là bạn| N[ChessClientApp.invite gửi INVITE]
    I -->|Có, đủ điều kiện| N
    N --> O[INVITED hiện tạm và thêm vào chuông]
    O --> P[answerInvite dùng mã phòng theo ID người mời]
    P -->|MATCH_FOUND| Q[Đóng lời mời và mở GamePanel]
    O -->|INVITE_EXPIRED| R[Xóa đúng người mời và hiển thị lý do]
```

| Cách mời | Ưu điểm | Nhược điểm |
|---|---|---|
| Tạo phòng rồi chọn bạn | Thấy mã và chỗ trống trước | Có thêm bước khi đã biết người muốn mời |
| Chọn bạn rồi xác nhận tạo phòng | Giữ người nhận trong lúc chờ server | Cần xóa ID khi tạo phòng lỗi, đăng xuất hoặc vào ván |

Swing hỗ trợ cả hai cách. Server cấp mã qua `CREATE_ROOM_OK`. Danh sách bạn online dựa trên cờ bạn bè trong `ONLINE_LIST`. Chuông giữ từng lời mời đến khi được xử lý hoặc hết hiệu lực.

## Lựa chọn

| Phương án | Ưu điểm | Nhược điểm |
|---|---|---|
| Hai dòng đối ứng trong friends | Giữ nguyên dữ liệu và khóa hiện có, thêm dòng ngược khi đồng ý | Dòng đơn cũ trở thành yêu cầu đang chờ |
| Bảng friend_requests riêng | Dễ lưu ngày gửi và trạng thái | Phải chuyển dữ liệu và cập nhật hai bảng khi đồng ý |
| Lưu phòng chờ theo chủ trong Lobby | Có mã trước khi mời, không chạy đồng hồ sớm | Khởi động lại server thì phòng chờ mất |
| Chỉ tạo phòng khi chấp nhận | Ít thao tác, tương thích lệnh nhanh | Người dùng không xem được mã trước khi mời |

Swing chọn hai dòng đối ứng và phòng chờ trong Lobby. MySQL giữ dữ liệu qua lần đăng nhập, còn vòng đời phòng chờ gắn với socket. Dạng mời nhanh cũ còn dùng được qua ConsoleClient khi người mời chưa có phòng. Mã phòng chỉ có ý nghĩa trong phiên server. Lịch sử phân biệt các ván bằng match_uuid và game_id.

Xem thêm [luồng xác nhận nước đi](message-mysql.md) và [thuật toán ghép trận](ghep-tran.md).

## Trả lời từ chuông

```mermaid
flowchart TD
    A[INVITED hoặc FRIEND_REQUEST] --> B[ChessClientApp hiện thông báo ngắn]
    B --> C[LobbyPanel.IncomingCard lưu theo loại và ID]
    C --> D[showIncoming hiển thị từng người]
    D --> E{Loại yêu cầu}
    E -->|Kết bạn| F[answerFriend]
    E -->|Chơi| G[answerInvite]
    F --> H{FRIEND_DECLINED}
    H -->|ID có trong declinedHere| I[Bạn đã từ chối]
    H -->|ID khác| J[Đối phương đã từ chối]
    C -->|Hết hạn hoặc vào ván| K[Xóa lời mời chơi liên quan, giữ yêu cầu kết bạn]
```

| Cách hiển thị | Ưu điểm | Nhược điểm |
|---|---|---|
| Cửa sổ riêng | Trả lời ngay | Nhiều lời mời che bàn cờ |
| Thông báo ngắn và chuông | Đọc lại từng yêu cầu khi đang chơi | Cần mở chuông để trả lời |

Chọn chuông vì cùng một người có thể nhận nhiều lời mời trong khi vẫn thao tác trên bàn cờ.
