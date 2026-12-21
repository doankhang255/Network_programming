# Kiểm tra message và lưu lịch sử nước đi

## Dữ liệu

```mermaid
flowchart TD
    UI[Swing] --> CV[ClientValidator.check]
    CV -->|Hợp lệ| SC[ServerConnection.send]
    CV -->|Sai| UIError[Báo lỗi tại client]
    SC --> TCP[Socket TCP]
    Console[ConsoleClient] --> Raw[sendRaw] --> TCP
    TCP --> Parse[ClientConnection và MessageCodec.parseRequest]
    Parse -->|Sai định dạng| Bad[ERROR BAD_FORMAT]
    Parse -->|Đúng định dạng| Dispatch[MessageDispatcher]
    Dispatch --> Lobby[Lobby và ServerValidator]
    Lobby --> Users[(users và friends)]
    Dispatch --> Guard[ServerValidator và StateTable]
    Guard --> Room[GameRoom kiểm tra phòng và lượt]
    Room --> Rules[ChesslibRules.play]
    Rules -->|Nước hợp lệ| Store[MySqlUserStore.saveMove]
    Store --> Moves[(game_moves)]
    Room -->|Ván kết thúc| Save[MySqlUserStore.saveGame]
    Save --> Games[(games)]
    Save -->|Liên kết game_id| Moves
    Save -->|Elo khi RANKED| Users
```

Swing kiểm tra dữ liệu nhập, trạng thái và phòng trước khi gửi. Server kiểm tra độc lập trên dữ liệu phiên thực tế. Khi nhận phản hồi, client dùng `parseServerMessage` và `ChessClientApp.forMyGame` để lọc lỗi định dạng và sai phòng. ConsoleClient cho phép gửi chuỗi thô để thử server.

## Trình tự xử lý MOVE

```mermaid
sequenceDiagram
    participant A as Client gửi
    participant S as Server
    participant R as GameRoom
    participant D as MySQL
    participant B as Đối thủ
    A->>S: MOVE với room và UCI
    alt Dòng sai định dạng
        S-->>A: ERROR BAD_FORMAT
    else Sai trạng thái, người chơi hoặc phòng
        S-->>A: ERROR INVALID_STATE
    else Đúng phiên
        S->>R: handle dưới khóa của phòng
        alt Sai lượt hoặc nước sai luật
            R-->>A: MOVE_REJECTED
        else Đã hết giờ
            R->>R: finish TIMEOUT
        else Nước hợp lệ
            R->>D: INSERT game_moves với match_uuid và ply
            alt Ghi lỗi
                R->>R: undoMove
                R-->>A: ERROR INVALID_STATE MOVE
            else Đã ghi
                R->>R: Đổi đồng hồ và tăng ply
                R-->>A: MOVED
                R-->>B: MOVED
            end
        end
        opt Ván kết thúc và không bị hủy
            R->>D: Ghi games, nối game_id, cập nhật Elo nếu RANKED
            alt Transaction lỗi
                R->>R: Ghi log và giữ nguyên Elo
            else Commit thành công
                R->>R: Cập nhật rating của phiên
            end
            R-->>A: GAME_OVER
            R-->>B: GAME_OVER
        end
    end
```

## Xử lý hòa và đầu hàng

```mermaid
sequenceDiagram
    participant A as Swing A
    participant S as GameRoom
    participant B as Swing B
    A->>S: OFFER_DRAW
    S->>B: DRAW_OFFERED
    alt B cũng đề nghị hoặc đồng ý
        B->>S: OFFER_DRAW hoặc ACCEPT_DRAW
        S->>A: GAME_OVER DRAW AGREED
        S->>B: GAME_OVER DRAW AGREED
    else B đi quân
        B->>S: MOVE và khóa trả lời hòa
        alt Hợp lệ
            S->>B: MOVED, GamePanel xóa đề nghị
            S->>A: MOVED và DRAW_DECLINED
        else Nước bị từ chối
            S->>B: MOVE_REJECTED, cho trả lời tiếp
        end
    end
```

| Cách xử lý hai đề nghị | Ưu điểm | Nhược điểm |
|---|---|---|
| Từ chối lệnh thứ hai | Chỉ ACCEPT_DRAW xác nhận hòa | Hai người cùng muốn hòa vẫn phải bấm thêm |
| GameRoom.offerDraw chấp nhận đề nghị chéo | Hai client cùng nhận một kết quả | Cần phân biệt gửi lặp với gửi chéo |

Chọn xử lý ở server vì hai client có thể cùng gửi trước khi nhận thông báo. Nếu cả hai xin thua, lệnh RESIGN được xử lý trước quyết định người thua. ChessClientApp.error ghi log phản hồi muộn và giữ kết quả đã hiển thị.

Swing ghi LOCAL INVALID_USERNAME khi tên sai trước khi gửi. Server kiểm tra riêng các yêu cầu đến qua TCP. Hộp kết quả đã bỏ nút Xem lại. Danh sách nước đi vẫn giữ nguyên.

## Xem lại nước đi trên Swing

```mermaid
flowchart LR
    A[MOVED đúng roomId] --> B[GamePanel.moved]
    B --> C[LocalBoard hiện tại và đồng hồ]
    B --> D[history lưu FEN và UCI theo từng ply]
    B --> E[moveList hiển thị SAN]
    E --> F[Chọn nước hoặc bấm nút điều hướng]
    F --> G[showPly]
    D --> G
    G -->|Vị trí cũ| H[replay.load và tắt thao tác đi quân]
    G -->|Vị trí mới nhất| C
    H --> I[BoardView.showBoard]
    C --> I
```

```mermaid
sequenceDiagram
    participant U as Người chơi
    participant G as GamePanel
    participant S as Server
    U->>G: Chọn nước cũ
    alt Đang chờ xác nhận
        G-->>U: Giữ khóa bàn và điều hướng
    else Có thể xem
        G-->>U: Hiện bản xem lại, đồng hồ thật vẫn chạy
        opt Nhận nước mới trong khi xem
            S-->>G: MOVED
            G-->>U: Về vị trí mới nhất
        end
    end
    U->>G: Chọn Mới nhất
    G-->>U: Chỉ cho đi khi đang chơi và đúng lượt
    U->>G: Bấm Hòa
    alt Xác nhận và ván còn cho phép
        G->>S: OFFER_DRAW
    else Hủy
        G-->>U: Giữ nguyên số lần đề nghị
    end
```

| Cách xem lại | Ưu điểm | Nhược điểm |
|---|---|---|
| Giữ FEN từ MOVED trong client | Truy cập trực tiếp từng nước và tách khỏi bàn thật | Tốn thêm bộ nhớ theo độ dài ván |
| Phát lại từ UCI đầu ván | Ít dữ liệu lưu tại client | Phải tính lại các nước trước mỗi lần chọn |

Chọn lưu FEN vì server đã gửi dữ liệu này sau mỗi nước hợp lệ. Client giữ lịch sử của ván hiện tại đến khi bắt đầu ván khác. Các nút xem lại không gửi MOVE hay ghi thêm vào MySQL. Lịch sử lâu dài vẫn nằm trong `game_moves`.

## Hiển thị trạng thái trong ván

```mermaid
flowchart TD
    A[Thông báo trong ván hoặc số giây còn lại thay đổi] --> B[GamePanel.info lưu statusText và đặt màu]
    B --> C[renderStatus đọc chiều rộng của khung]
    D[componentResized khi đổi kích thước] --> C
    C --> E{Khung đã có chiều rộng?}
    E -->|Có| F[Đo từng cụm từ bằng FontMetrics]
    E -->|Chưa| G[Tạm dùng 270 px]
    G --> F
    F --> H[Ngắt dòng trước từ vượt chiều rộng và cập nhật JLabel]
```

| Cách hiển thị | Ưu điểm | Nhược điểm |
|---|---|---|
| Đặt chiều rộng trong HTML của JLabel | Ít code | Chữ cuối có thể bị cắt khi đổi kích thước |
| Đo bằng FontMetrics và vẽ lại khi khung đổi kích thước | Giữ được thông báo và đếm ngược theo chiều rộng thực tế | Phải đo lại từng dòng |

Chọn FontMetrics vì cột thông báo thay đổi chiều rộng theo cửa sổ. Khi thay đổi kích thước, Swing dùng lại nội dung đã lưu trong `statusText`, không cần chờ message tiếp theo.

## Các phương án

| Cách làm | Ưu điểm | Nhược điểm |
|---|---|---|
| Chỉ kiểm tra trên server | Quy tắc tập trung | GUI phải chờ phản hồi với dữ liệu sai ngay tại máy |
| Kiểm tra cả hai phía, dùng chung MessageCodec | GUI báo sớm, server vẫn kiểm soát socket thô | Phải test trạng thái hai phía khi đổi giao thức |
| Gom các nước và lưu lúc kết thúc | Ít lần ghi | Mất toàn bộ lịch sử nếu tiến trình dừng giữa ván |
| Ghi từng nước trước MOVED | Truy vấn được ngay cả khi ván chưa kết thúc | Mỗi nước phải chờ một lần ghi MySQL |

Chọn hai lớp kiểm tra vì project có cả Swing và ConsoleClient. Chọn ghi từng nước vì cần dữ liệu trực tiếp. Cùng hai người có thể dùng lại room, nên khóa chính là cặp `match_uuid` và `ply`. Khi chưa có kết quả, `game_id` để NULL. Dữ liệu này phục vụ tra cứu, chưa có chức năng khôi phục ván đang chơi sau khi server dừng.
