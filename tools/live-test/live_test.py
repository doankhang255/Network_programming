"""Live test of every message case, group by group, against the real server over TCP.

Each case sends real lines and checks the exact lines the server sends back.
Usage: python3 live_test.py <port_main> <port_short_clock>
"""
import itertools
import re
import socket
import sys
import time

PORT = int(sys.argv[1])
PORT_CLOCK = int(sys.argv[2])
results = []          # (group, name, ok, detail)
counter = itertools.count(1)


class C:
    """One TCP client: sends lines, reads lines, remembers everything it saw."""

    def __init__(self, port=None, label="?"):
        self.s = socket.create_connection(("127.0.0.1", port or PORT))
        self.s.settimeout(0.05)
        self.buf = b""
        self.inbox = []
        self.label = label
        self.closed = False

    def send(self, line):
        self.s.sendall((line + "\n").encode())

    def _pump(self):
        try:
            data = self.s.recv(65536)
            if not data:
                self.closed = True
            self.buf += data
        except socket.timeout:
            pass
        except OSError:
            self.closed = True
        *lines, self.buf = self.buf.split(b"\n")
        self.inbox += [x.decode() for x in lines]

    def expect(self, pattern, timeout=2.5, skip_online=True):
        """Next line matching pattern (lines before it are dropped; ONLINE_LIST skipped by default)."""
        end = time.time() + timeout
        rx = re.compile(pattern)
        while time.time() < end:
            self._pump()
            while self.inbox:
                line = self.inbox.pop(0)
                if skip_online and line.startswith("ONLINE_LIST") and not pattern.startswith("ONLINE_LIST"):
                    continue
                if rx.fullmatch(line):
                    return line
                raise AssertionError(f"[{self.label}] expected /{pattern}/ but got: {line}")
            if self.closed:
                break
        raise AssertionError(f"[{self.label}] expected /{pattern}/ but got nothing")

    def nothing(self, wait=0.6, allow_online=True):
        """No message (other than ONLINE_LIST) arrives within wait."""
        end = time.time() + wait
        while time.time() < end:
            self._pump()
            for line in self.inbox:
                if not (allow_online and line.startswith("ONLINE_LIST")):
                    raise AssertionError(f"[{self.label}] expected nothing but got: {line}")
            self.inbox = []

    def drain(self, wait=0.3):
        end = time.time() + wait
        while time.time() < end:
            self._pump()
        self.inbox = []

    def wait_closed(self, timeout=2):
        end = time.time() + timeout
        while time.time() < end:
            self._pump()
            if self.closed:
                return True
        return False

    def close(self):
        try:
            self.s.close()
        except OSError:
            pass


def case(group, name):
    def wrap(fn):
        def run():
            try:
                detail = fn() or ""
                results.append((group, name, True, detail))
            except AssertionError as e:
                results.append((group, name, False, str(e)))
            except Exception as e:  # noqa
                results.append((group, name, False, f"{type(e).__name__}: {e}"))
        run.__name__ = fn.__name__
        CASES.append(run)
        return fn
    return wrap


CASES = []


def new_user(port=None):
    """Registers a fresh account; returns (name, id)."""
    n = next(counter)
    name = f"t{int(time.time()) % 100000}x{n}"
    c = C(port, "reg")
    c.send(f"REGISTER|{name}|pass{n}x")
    line = c.expect(r"REGISTER_OK\|[A-Z0-9]{4}")
    c.close()
    return name, line.split("|")[1], f"pass{n}x"


def login(name, password, port=None):
    c = C(port, name)
    c.send(f"LOGIN|{name}|{password}")
    line = c.expect(r"LOGIN_OK\|\d+\|[A-Z0-9]{4}")
    c.id = line.split("|")[2]
    c.rating = int(line.split("|")[1])
    c.expect(r"ONLINE_LIST\|.*", skip_online=False)
    c.name = name
    return c


def fresh(port=None):
    name, uid, pw = new_user(port)
    return login(name, pw, port)


def friends(a, b):
    """Two directed rows are required before INVITE."""
    a.send(f"ADD_FRIEND|{b.id}")
    a.expect(rf"FRIEND_SENT\|{b.id}")
    b.expect(rf"FRIEND_REQUEST\|{a.id}\|{a.name}")
    b.send(f"ACCEPT_FRIEND|{a.id}")
    a.expect(rf"ADD_FRIEND_OK\|{b.id}\|{b.name}")
    b.expect(rf"ADD_FRIEND_OK\|{a.id}\|{a.name}")
    setattr(a, "_friend_" + b.id, True)
    setattr(b, "_friend_" + a.id, True)
    a.drain()
    b.drain()


def game(a, b, port=None):
    """a invites b, b accepts; returns (room, white, black)."""
    if not getattr(a, "_friend_" + b.id, False):
        friends(a, b)
    a.send("CREATE_ROOM")
    code = a.expect(r"CREATE_ROOM_OK\|R[0-9A-F]{8}").split("|")[1]
    a.send(f"INVITE|{code}|{b.id}")
    a.expect(rf"INVITE_OK\|{b.id}")
    b.expect(rf"INVITED\|{code}\|{a.id}\|{a.name}")
    b.send(f"ACCEPT_INVITE|{code}|{a.id}")
    la = a.expect(r"MATCH_FOUND\|.*")
    lb = b.expect(r"MATCH_FOUND\|.*")
    fa, fb = la.split("|"), lb.split("|")
    assert fa[1] == fb[1], "both in the same room"
    assert {fa[2], fb[2]} == {"WHITE", "BLACK"}, "one white, one black"
    room = fa[1]
    white, black = (a, b) if fa[2] == "WHITE" else (b, a)
    assert room == code, f"expected {code}, got {room}"
    a.drain()
    b.drain()
    return room, white, black


def play(room, white, black, moves):
    """Plays UCI moves alternately; checks MOVED to both; returns the last MOVED line."""
    last = None
    for i, m in enumerate(moves):
        mover, other = (white, black) if i % 2 == 0 else (black, white)
        mover.send(f"MOVE|{room}|{m}")
        pat = rf"MOVED\|{re.escape(room)}\|{m}\|[^|]+ [wb] [^|]+\|\d+\|\d+"
        last = mover.expect(pat)
        assert other.expect(pat) == last, "same MOVED line to both"
    return last


def bye(*cs):
    for c in cs:
        try:
            c.send("LOGOUT")
        except OSError:
            pass
        c.close()
    time.sleep(0.15)


# =============================================================== G: format and state errors (checked first)

@case("G", "Kiểu message không tồn tại → ERROR|BAD_FORMAT|<type>")
def _():
    c = C(label="g")
    c.send("HELLO|x")
    return c.expect(r"ERROR\|BAD_FORMAT\|HELLO")


@case("G", "Sai số trường → ERROR|BAD_FORMAT")
def _():
    c = C(label="g")
    c.send("LOGIN|khang")
    return c.expect(r"ERROR\|BAD_FORMAT\|LOGIN")


@case("G", "Trường sai mẫu (id 2 ký tự) → ERROR|BAD_FORMAT")
def _():
    a = fresh()
    a.send("INVITE|AB")
    r = a.expect(r"ERROR\|BAD_FORMAT\|INVITE")
    bye(a)
    return r


@case("G", "Message hợp lệ nhưng sai trạng thái (MOVE khi chưa đăng nhập) → ERROR|INVALID_STATE")
def _():
    c = C(label="g")
    c.send("MOVE|1001-1002|e2e4")
    return c.expect(r"ERROR\|INVALID_STATE\|MOVE")


@case("G", "FIND_MATCH khi chưa đăng nhập → ERROR|INVALID_STATE")
def _():
    c = C(label="g")
    c.send("FIND_MATCH|RANDOM")
    return c.expect(r"ERROR\|INVALID_STATE\|FIND_MATCH")


@case("G", "Server gửi message của server (LOGIN_OK) lên server → ERROR|BAD_FORMAT")
def _():
    c = C(label="g")
    c.send("LOGIN_OK|1200|1001")
    return c.expect(r"ERROR\|BAD_FORMAT\|LOGIN_OK")


@case("G", "Sau lỗi định dạng, kết nối vẫn dùng tiếp được")
def _():
    c = C(label="g")
    c.send("???")
    c.expect(r"ERROR\|BAD_FORMAT\|.*")
    c.send("REGISTER|ab|1")
    return c.expect(r"REGISTER_FAIL\|INVALID_USERNAME")


# =============================================================== A: register, login

@case("A", "A1 REGISTER đúng → REGISTER_OK|id (4 ký tự A–Z0–9)")
def _():
    name, uid, _ = new_user()
    return f"REGISTER_OK|{uid} cho {name}"


@case("A", "A1 tên đã có → REGISTER_FAIL|USERNAME_TAKEN")
def _():
    c = C(label="a")
    c.send("REGISTER|khang|123456")
    return c.expect(r"REGISTER_FAIL\|USERNAME_TAKEN")


@case("A", "A1 tên trùng khác hoa thường (KHANG) → USERNAME_TAKEN")
def _():
    c = C(label="a")
    c.send("REGISTER|KHANG|123456")
    return c.expect(r"REGISTER_FAIL\|USERNAME_TAKEN")


@case("A", "A1 tên sai mẫu → REGISTER_FAIL|INVALID_USERNAME")
def _():
    c = C(label="a")
    c.send("REGISTER|ab|123456")
    return c.expect(r"REGISTER_FAIL\|INVALID_USERNAME")


@case("A", "A1 mật khẩu sai mẫu → REGISTER_FAIL|INVALID_PASSWORD")
def _():
    c = C(label="a")
    c.send("REGISTER|okname99|abc")
    return c.expect(r"REGISTER_FAIL\|INVALID_PASSWORD")


@case("A", "A2 LOGIN đúng → LOGIN_OK|rating|id rồi ONLINE_LIST")
def _():
    c = C(label="khang")
    c.send("LOGIN|khang|123456")
    r = c.expect(r"LOGIN_OK\|\d+\|1001")
    c.expect(r"ONLINE_LIST\|\d+.*", skip_online=False)
    bye(c)
    return r


@case("A", "A2 tài khoản vừa đăng ký đăng nhập được, rating 1200")
def _():
    name, uid, pw = new_user()
    c = C(label=name)
    c.send(f"LOGIN|{name}|{pw}")
    r = c.expect(rf"LOGIN_OK\|1200\|{uid}")
    bye(c)
    return r


@case("A", "A2 sai mật khẩu → LOGIN_FAIL|WRONG_CREDENTIALS")
def _():
    c = C(label="a")
    c.send("LOGIN|khang|sai_mat_khau")
    return c.expect(r"LOGIN_FAIL\|WRONG_CREDENTIALS")


@case("A", "A2 tên không tồn tại → LOGIN_FAIL|WRONG_CREDENTIALS (không lộ tên có hay không)")
def _():
    c = C(label="a")
    c.send("LOGIN|khongcoai|123456")
    return c.expect(r"LOGIN_FAIL\|WRONG_CREDENTIALS")


@case("A", "A2 đăng nhập lần hai khi đang online → LOGIN_FAIL|ALREADY_ONLINE")
def _():
    a = login("khang", "123456")
    b = C(label="khang#2")
    b.send("LOGIN|khang|123456")
    r = b.expect(r"LOGIN_FAIL\|ALREADY_ONLINE")
    bye(a)
    b.close()
    return r


@case("A", "A2 LOGIN lần nữa khi đã đăng nhập → ERROR|INVALID_STATE")
def _():
    a = login("khang", "123456")
    a.send("LOGIN|khang|123456")
    r = a.expect(r"ERROR\|INVALID_STATE\|LOGIN")
    bye(a)
    return r


# =============================================================== B: online list, friends, leaderboard

@case("B", "B1 người khác đăng nhập → mọi người nhận ONLINE_LIST mới (IDLE, cờ bạn bè N)")
def _():
    a = fresh()
    b = fresh()
    r = a.expect(rf"ONLINE_LIST\|\d+\|.*{b.id}:{b.name}:1200:IDLE:N.*", skip_online=False)
    bye(a, b)
    return r


@case("B", "B2 ADD_FRIEND và ACCEPT_FRIEND → ADD_FRIEND_OK|id|tên, ONLINE_LIST có cờ Y")
def _():
    a = fresh()
    b = fresh()
    a.drain()
    a.send(f"ADD_FRIEND|{b.id}")
    a.expect(rf"FRIEND_SENT\|{b.id}")
    b.expect(rf"FRIEND_REQUEST\|{a.id}\|{a.name}")
    b.send(f"ACCEPT_FRIEND|{a.id}")
    r = a.expect(rf"ADD_FRIEND_OK\|{b.id}\|{b.name}")
    a.expect(rf"ONLINE_LIST\|.*{b.id}:{b.name}:1200:IDLE:Y.*", skip_online=False)
    bye(a, b)
    return r


@case("B", "B2 id viết thường vẫn nhận (server chuẩn hóa hoa)")
def _():
    a, b = fresh(), fresh()
    a.send(f"ADD_FRIEND|{b.id.lower()}")
    a.expect(rf"FRIEND_SENT\|{b.id}")
    b.expect(rf"FRIEND_REQUEST\|{a.id}\|{a.name}")
    b.send(f"ACCEPT_FRIEND|{a.id}")
    r = a.expect(rf"ADD_FRIEND_OK\|{b.id}\|{b.name}")
    bye(a, b)
    return f"gửi ADD_FRIEND|{b.id.lower()} → {r}"


@case("B", "B2 id không tồn tại → ADD_FRIEND_FAIL|USER_NOT_FOUND")
def _():
    a = fresh()
    a.send("ADD_FRIEND|ZZZ9")
    r = a.expect(r"ADD_FRIEND_FAIL\|USER_NOT_FOUND")
    bye(a)
    return r


@case("B", "B2 tự thêm mình → ADD_FRIEND_FAIL|SELF_TARGET")
def _():
    a = fresh()
    a.send(f"ADD_FRIEND|{a.id}")
    r = a.expect(r"ADD_FRIEND_FAIL\|SELF_TARGET")
    bye(a)
    return r


@case("B", "B2 thêm lần hai → ADD_FRIEND_FAIL|ALREADY_FRIEND")
def _():
    a, b = fresh(), fresh()
    friends(a, b)
    a.send(f"ADD_FRIEND|{b.id}")
    r = a.expect(r"ADD_FRIEND_FAIL\|ALREADY_FRIEND")
    bye(a, b)
    return r


@case("B", "B2 lời mời offline được gửi lại khi đăng nhập và có thể từ chối")
def _():
    a = fresh()
    name, uid, pw = new_user()
    a.send(f"ADD_FRIEND|{uid}")
    r = a.expect(rf"FRIEND_SENT\|{uid}")
    b = C(PORT, name)
    b.send(f"LOGIN|{name}|{pw}")
    b.expect(r"LOGIN_OK\|.*")
    b.expect(rf"FRIEND_REQUEST\|{a.id}\|{a.name}")
    b.send(f"DECLINE_FRIEND|{a.id}")
    a.expect(rf"FRIEND_DECLINED\|{uid}")
    b.close()

    bye(a)
    return r


@case("B", "B3 LEADERBOARD → LEADERBOARD|hạng mình|số dòng|hạng:id:tên:rating…")
def _():
    a = login("khang", "123456")
    a.send("LEADERBOARD")
    r = a.expect(r"LEADERBOARD\|\d+\|\d+(\|\d+:[A-Z0-9]{4}:[^:|]+:\d+)+")
    first = r.split("|")[3]
    assert first.startswith("1:"), "first row is rank 1"
    bye(a)
    return r[:110] + "…"


# =============================================================== C: matchmaking

@case("C", "C1 FIND_MATCH|RANDOM → FIND_MATCH_OK|RANDOM, trạng thái SEARCHING")
def _():
    a = fresh()
    b = fresh()
    b.drain()
    a.send("FIND_MATCH|RANDOM")
    r = a.expect(r"FIND_MATCH_OK\|RANDOM")
    b.expect(rf"ONLINE_LIST\|.*{a.id}:{a.name}:1200:SEARCHING:N.*", skip_online=False)
    a.send("CANCEL_MATCH")
    a.expect(r"CANCEL_MATCH_OK")
    bye(a, b)
    return r


@case("C", "C1+C2 hai người cùng RANDOM → MATCH_FOUND cho cả hai, cùng mã phòng, mode RANDOM")
def _():
    a = fresh()
    b = fresh()
    a.send("FIND_MATCH|RANDOM")
    a.expect(r"FIND_MATCH_OK\|RANDOM")
    b.send("FIND_MATCH|RANDOM")
    b.expect(r"FIND_MATCH_OK\|RANDOM")
    la = a.expect(r"MATCH_FOUND\|R[0-9A-F]{8}\|(WHITE|BLACK)\|" + b.name + r"\|1200\|RANDOM\|\d+", 4)
    lb = b.expect(r"MATCH_FOUND\|R[0-9A-F]{8}\|(WHITE|BLACK)\|" + a.name + r"\|1200\|RANDOM\|\d+", 4)
    assert la.split("|")[1] == lb.split("|")[1]
    assert la.split("|")[2] != lb.split("|")[2]
    bye(a, b)
    return la + "  /  " + lb


@case("C", "C1+C2 RANKED trong khoảng rating → MATCH_FOUND mode RANKED")
def _():
    a = fresh()
    b = fresh()
    a.send("FIND_MATCH|RANKED")
    a.expect(r"FIND_MATCH_OK\|RANKED")
    b.send("FIND_MATCH|RANKED")
    b.expect(r"FIND_MATCH_OK\|RANKED")
    r = a.expect(r"MATCH_FOUND\|.*\|RANKED\|\d+", 4)
    b.expect(r"MATCH_FOUND\|.*\|RANKED\|\d+", 4)
    bye(a, b)
    return r


@case("C", "C1 RANKED chênh rating quá xa, hết giờ chờ → MATCH_TIMEOUT")
def _():
    a = fresh()                      # 1200
    b = login("binh", "123456")      # 1610
    a.send("FIND_MATCH|RANKED")
    a.expect(r"FIND_MATCH_OK\|RANKED")
    b.send("FIND_MATCH|RANKED")
    b.expect(r"FIND_MATCH_OK\|RANKED")
    r = a.expect(r"MATCH_TIMEOUT\|RANKED", 7)
    b.expect(r"MATCH_TIMEOUT\|RANKED", 3)
    bye(a, b)
    return r + " (cả hai)"


@case("C", "C3 CANCEL_MATCH khi đang tìm → CANCEL_MATCH_OK")
def _():
    a = fresh()
    a.send("FIND_MATCH|RANDOM")
    a.expect(r"FIND_MATCH_OK\|RANDOM")
    a.send("CANCEL_MATCH")
    r = a.expect(r"CANCEL_MATCH_OK")
    bye(a)
    return r


@case("C", "C3 CANCEL_MATCH khi không tìm → ERROR|INVALID_STATE")
def _():
    a = fresh()
    a.send("CANCEL_MATCH")
    r = a.expect(r"ERROR\|INVALID_STATE\|CANCEL_MATCH")
    bye(a)
    return r


@case("C", "C1 FIND_MATCH khi đang tìm → ERROR|INVALID_STATE")
def _():
    a = fresh()
    a.send("FIND_MATCH|RANDOM")
    a.expect(r"FIND_MATCH_OK\|RANDOM")
    a.send("FIND_MATCH|RANKED")
    r = a.expect(r"ERROR\|INVALID_STATE\|FIND_MATCH")
    a.send("CANCEL_MATCH")
    a.expect(r"CANCEL_MATCH_OK")
    bye(a)
    return r


# =============================================================== D: invitations

@case("D", "D1 mời người chưa kết bạn → INVITE_FAIL|NOT_FRIEND")
def _():
    a = fresh()
    b = fresh()
    a.send(f"INVITE|{b.id}")
    r = a.expect(r"INVITE_FAIL\|NOT_FRIEND")
    bye(a, b)
    return r


@case("D", "D1 id không tồn tại → INVITE_FAIL|USER_NOT_FOUND")
def _():
    a = fresh()
    a.send("INVITE|ZZZ9")
    r = a.expect(r"INVITE_FAIL\|USER_NOT_FOUND")
    bye(a)
    return r


@case("D", "D1 tự mời mình → INVITE_FAIL|SELF_TARGET")
def _():
    a = fresh()
    a.send(f"INVITE|{a.id}")
    r = a.expect(r"INVITE_FAIL\|SELF_TARGET")
    bye(a)
    return r


@case("D", "D1 bạn đang offline → INVITE_FAIL|OFFLINE")
def _():
    a = fresh()
    b = fresh()
    friends(a, b)
    b.send("LOGOUT")
    a.expect("ONLINE_LIST[|].*", skip_online=False)
    b.close()
    a.send(f"INVITE|{b.id}")
    r = a.expect(r"INVITE_FAIL\|OFFLINE")
    bye(a)
    return r


@case("D", "D1 INVITE đúng → INVITE_OK cho người mời, INVITED|id|tên cho người được mời")
def _():
    a = fresh()
    b = fresh()
    friends(a, b)
    a.send(f"INVITE|{b.id}")
    r = a.expect(rf"INVITE_OK\|{b.id}")
    r2 = b.expect(rf"INVITED\|{a.id}\|{a.name}")
    bye(a, b)
    return r + "  /  " + r2


@case("D", "D1 đã có lời mời đang chờ → INVITE_FAIL|INVITE_PENDING")
def _():
    a, b, c = fresh(), fresh(), fresh()
    friends(a, b)
    friends(a, c)
    a.send(f"INVITE|{b.id}")
    a.expect(rf"INVITE_OK\|{b.id}")
    a.send(f"INVITE|{c.id}")
    r = a.expect(r"INVITE_FAIL\|INVITE_PENDING")
    bye(a, b, c)
    return r


@case("D", "D1 người kia đang tìm trận → INVITE_FAIL|BUSY")
def _():
    a, b = fresh(), fresh()
    friends(a, b)
    b.send("FIND_MATCH|RANDOM")
    b.expect(r"FIND_MATCH_OK\|RANDOM")
    a.send(f"INVITE|{b.id}")
    r = a.expect(r"INVITE_FAIL\|BUSY")
    b.send("CANCEL_MATCH")
    b.expect(r"CANCEL_MATCH_OK")
    bye(a, b)
    return r


@case("D", "D1 người kia đang chơi → INVITE_FAIL|BUSY")
def _():
    a, b, c = fresh(), fresh(), fresh()
    game(b, c)
    friends(a, b)

    a.send(f"INVITE|{b.id}")
    r = a.expect(r"INVITE_FAIL\|BUSY")
    bye(a, b, c)
    return r


@case("D", "D1 người kia đang có lời mời khác vẫn nhận thêm được (không BUSY)")
def _():
    a, b, c = fresh(), fresh(), fresh()
    friends(a, c)
    friends(b, c)
    a.send(f"INVITE|{c.id}")
    a.expect(rf"INVITE_OK\|{c.id}")
    b.send(f"INVITE|{c.id}")
    r = b.expect(rf"INVITE_OK\|{c.id}")
    c.expect(rf"INVITED\|{a.id}\|.*")
    c.expect(rf"INVITED\|{b.id}\|.*")
    bye(a, b, c)
    return r


@case("D", "D2 ACCEPT_INVITE → MATCH_FOUND cho cả hai, mode INVITE")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    bye(a, b)
    return f"room {room}, trắng {w.name}, đen {bl.name}"


@case("D", "D2 ACCEPT khi không có lời mời → ERROR|INVALID_STATE")
def _():
    a = fresh()
    a.send("ACCEPT_INVITE|1001")
    r = a.expect(r"ERROR\|INVALID_STATE\|ACCEPT_INVITE")
    bye(a)
    return r


@case("D", "D3 DECLINE_INVITE → người mời nhận INVITE_DECLINED|id, người từ chối không nhận gì")
def _():
    a, b = fresh(), fresh()
    friends(a, b)
    a.send(f"INVITE|{b.id}")
    a.expect(rf"INVITE_OK\|{b.id}")
    b.expect(rf"INVITED\|{a.id}\|.*")
    b.send(f"DECLINE_INVITE|{a.id}")
    r = a.expect(rf"INVITE_DECLINED\|{b.id}")
    b.nothing()
    bye(a, b)
    return r


@case("D", "D4 hết 30 giây (server test: 3 giây) → INVITE_EXPIRED|id|TIMEOUT cho cả hai")
def _():
    a, b = fresh(), fresh()
    friends(a, b)
    a.send(f"INVITE|{b.id}")
    a.expect(rf"INVITE_OK\|{b.id}")
    b.expect(rf"INVITED\|{a.id}\|.*")
    r = a.expect(rf"INVITE_EXPIRED\|{b.id}\|TIMEOUT", 6)
    r2 = b.expect(rf"INVITE_EXPIRED\|{a.id}\|TIMEOUT", 2)
    bye(a, b)
    return r + "  /  " + r2


@case("D", "D5 CANCEL_INVITE → CANCEL_INVITE_OK cho người mời, INVITE_EXPIRED|id|CANCELLED cho người được mời")
def _():
    a, b = fresh(), fresh()
    friends(a, b)
    a.send(f"INVITE|{b.id}")
    a.expect(rf"INVITE_OK\|{b.id}")
    b.expect(rf"INVITED\|{a.id}\|.*")
    a.send(f"CANCEL_INVITE|{b.id}")
    r = a.expect(rf"CANCEL_INVITE_OK\|{b.id}")
    r2 = b.expect(rf"INVITE_EXPIRED\|{a.id}\|CANCELLED")
    b.send(f"ACCEPT_INVITE|{a.id}")
    b.expect(r"ERROR\|INVALID_STATE\|ACCEPT_INVITE")
    bye(a, b)
    return r + "  /  " + r2


@case("D", "D5 CANCEL_INVITE khi không mời ai → ERROR|INVALID_STATE")
def _():
    a = fresh()
    a.send("CANCEL_INVITE|1001")
    r = a.expect(r"ERROR\|INVALID_STATE\|CANCEL_INVITE")
    bye(a)
    return r


@case("D", "D4 3 người cùng mời, nhận 1 → 2 người kia nhận INVITE_EXPIRED|id|ACCEPTED_OTHER")
def _():
    x = fresh()
    p, q, r_ = fresh(), fresh(), fresh()
    for s in (p, q, r_):
        friends(s, x)

    for s in (p, q, r_):
        s.send(f"INVITE|{x.id}")
        s.expect(rf"INVITE_OK\|{x.id}")
        x.expect(rf"INVITED\|{s.id}\|{s.name}")
    x.send(f"ACCEPT_INVITE|{q.id}")
    x.expect(r"MATCH_FOUND\|.*\|INVITE\|\d+")
    q.expect(r"MATCH_FOUND\|.*\|INVITE\|\d+")
    e1 = p.expect(rf"INVITE_EXPIRED\|{x.id}\|ACCEPTED_OTHER")
    e2 = r_.expect(rf"INVITE_EXPIRED\|{x.id}\|ACCEPTED_OTHER")
    x.nothing()
    bye(x, p, q, r_)
    return e1 + "  /  " + e2


@case("D", "D4 X đang mời Y, rồi X nhận lời mời của Q → Y nhận INVITE_EXPIRED|X|ACCEPTED_OTHER")
def _():
    x, y, q = fresh(), fresh(), fresh()
    friends(x, y)
    friends(q, x)
    x.send(f"INVITE|{y.id}")
    x.expect(rf"INVITE_OK\|{y.id}")
    y.expect(rf"INVITED\|{x.id}\|.*")
    q.send(f"INVITE|{x.id}")
    q.expect(rf"INVITE_OK\|{x.id}")
    x.expect(rf"INVITED\|{q.id}\|.*")
    x.send(f"ACCEPT_INVITE|{q.id}")
    x.expect(r"MATCH_FOUND\|.*\|INVITE\|\d+")
    q.expect(r"MATCH_FOUND\|.*\|INVITE\|\d+")
    r = y.expect(rf"INVITE_EXPIRED\|{x.id}\|ACCEPTED_OTHER")
    x.nothing()
    bye(x, y, q)
    return r


@case("D", "D4 Z đang mời Q, Q mời X và X nhận → Z nhận INVITE_EXPIRED|Q|ACCEPTED_OTHER")
def _():
    x, q, z = fresh(), fresh(), fresh()
    friends(q, x)
    friends(z, q)
    z.send(f"INVITE|{q.id}")
    z.expect(rf"INVITE_OK\|{q.id}")
    q.expect(rf"INVITED\|{z.id}\|.*")
    q.send(f"INVITE|{x.id}")
    q.expect(rf"INVITE_OK\|{x.id}")
    x.expect(rf"INVITED\|{q.id}\|.*")
    x.send(f"ACCEPT_INVITE|{q.id}")
    x.expect(r"MATCH_FOUND\|.*")
    q.expect(r"MATCH_FOUND\|.*")
    r = z.expect(rf"INVITE_EXPIRED\|{q.id}\|ACCEPTED_OTHER")
    q.nothing()
    bye(x, q, z)
    return r


@case("D", "D4 người được mời bấm tìm trận → người mời nhận INVITE_EXPIRED|id|SEARCHING")
def _():
    a, b = fresh(), fresh()
    friends(a, b)
    a.send(f"INVITE|{b.id}")
    a.expect(rf"INVITE_OK\|{b.id}")
    b.expect(rf"INVITED\|{a.id}\|.*")
    b.send("FIND_MATCH|RANDOM")
    b.expect(r"FIND_MATCH_OK\|RANDOM")
    r = a.expect(rf"INVITE_EXPIRED\|{b.id}\|SEARCHING")
    b.send("CANCEL_MATCH")
    b.expect(r"CANCEL_MATCH_OK")
    bye(a, b)
    return r


@case("D", "D4 người mời đăng xuất → người được mời nhận INVITE_EXPIRED|id|LEFT")
def _():
    a, b = fresh(), fresh()
    friends(a, b)
    a.send(f"INVITE|{b.id}")
    a.expect(rf"INVITE_OK\|{b.id}")
    b.expect(rf"INVITED\|{a.id}\|.*")
    a.send("LOGOUT")
    r = b.expect(rf"INVITE_EXPIRED\|{a.id}\|LEFT")
    a.close()
    bye(b)
    return r


@case("D", "D4 người được mời mất kết nối → người mời nhận INVITE_EXPIRED|id|LEFT")
def _():
    a, b = fresh(), fresh()
    friends(a, b)
    a.send(f"INVITE|{b.id}")
    a.expect(rf"INVITE_OK\|{b.id}")
    b.expect(rf"INVITED\|{a.id}\|.*")
    b.close()          # no LOGOUT: the connection just drops
    r = a.expect(rf"INVITE_EXPIRED\|{b.id}\|LEFT")
    bye(a)
    return r


@case("D", "D1 hai người mời nhau cùng lúc → vào ván luôn (MATCH_FOUND, không INVITE_OK)")
def _():
    a, b = fresh(), fresh()
    friends(a, b)
    a.send(f"INVITE|{b.id}")
    a.expect(rf"INVITE_OK\|{b.id}")
    b.expect(rf"INVITED\|{a.id}\|.*")
    b.send(f"INVITE|{a.id}")
    r = b.expect(r"MATCH_FOUND\|.*\|INVITE\|\d+")
    a.expect(r"MATCH_FOUND\|.*\|INVITE\|\d+")
    bye(a, b)
    return r


# =============================================================== F: in the game

@case("F", "F1 MOVE đúng → MOVED|room|move|FEN|whiteMs|blackMs cho cả hai (FEN báo lượt b)")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    r = play(room, w, bl, ["e2e4"])
    assert " b KQkq " in r, "FEN says black to move"
    assert len(r.split("|")) == 6, "6 fields (no turn field)"
    bye(a, b)
    return r


@case("F", "F1 chưa tới lượt → MOVE_REJECTED|room|NOT_YOUR_TURN")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    bl.send(f"MOVE|{room}|e7e5")
    r = bl.expect(rf"MOVE_REJECTED\|{room}\|NOT_YOUR_TURN")
    w.nothing()
    bye(a, b)
    return r


@case("F", "F1 nước không hợp lệ → MOVE_REJECTED|room|ILLEGAL_MOVE, bàn cờ không đổi")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    w.send(f"MOVE|{room}|e2e5")
    r = w.expect(rf"MOVE_REJECTED\|{room}\|ILLEGAL_MOVE")
    play(room, w, bl, ["e2e4"])      # the same player can still make a legal move
    bye(a, b)
    return r


@case("F", "F1 nước sai định dạng (z9) → ERROR|BAD_FORMAT|MOVE")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    w.send(f"MOVE|{room}|z9")
    r = w.expect(r"ERROR\|BAD_FORMAT\|MOVE")
    bye(a, b)
    return r


@case("F", "F1 gửi MOVE cho phòng khác (nhiều phòng song song) → ERROR|INVALID_STATE, phòng kia không bị ảnh hưởng")
def _():
    a, b, c, d = fresh(), fresh(), fresh(), fresh()
    r1, w1, b1 = game(a, b)
    r2, w2, b2 = game(c, d)
    play(r1, w1, b1, ["e2e4"])
    play(r2, w2, b2, ["d2d4"])
    w1.send(f"MOVE|{r2}|c7c5")
    r = w1.expect(r"ERROR\|INVALID_STATE\|MOVE")
    w2.nothing()
    b2.nothing()
    b2.send(f"MOVE|{r2}|d7d5")          # room 2 goes on normally
    b2.expect(rf"MOVED\|{r2}\|d7d5\|.*")
    w2.expect(rf"MOVED\|{r2}\|d7d5\|.*")
    bye(a, b, c, d)
    return f"{r} (phòng {r1} gửi vào {r2})"


@case("F", "F1 phong cấp (e7e8q) → MOVED có move e7e8q, FEN có hậu mới")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    moves = ["e2e4", "d7d5", "e4d5", "c7c6", "d5c6", "g8f6", "c6b7", "e7e6", "b7a8q"]
    r = play(room, w, bl, moves)
    assert r.split("|")[3].startswith("Qn"), "white queen on a8"
    bye(a, b)
    return r


@case("F", "F1 nhập thành (e1g1) → FEN có xe ở f1, mất quyền nhập thành trắng")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    r = play(room, w, bl, ["e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6", "e1g1"])
    fen = r.split("|")[3]
    assert fen.split(" ")[0].endswith("RNBQ1RK1"), fen
    assert " b kq " in fen, fen
    bye(a, b)
    return r


@case("F", "F3 OFFER_DRAW → DRAW_OFFERED|room cho đối thủ")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    play(room, w, bl, ["e2e4"])
    w.send(f"OFFER_DRAW|{room}")
    r = bl.expect(rf"DRAW_OFFERED\|{room}")
    w.nothing()
    bye(a, b)
    return r


@case("F", "F5 DECLINE_DRAW → DRAW_DECLINED|room cho người đề nghị")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    play(room, w, bl, ["e2e4"])
    w.send(f"OFFER_DRAW|{room}")
    bl.expect(rf"DRAW_OFFERED\|{room}")
    bl.send(f"DECLINE_DRAW|{room}")
    r = w.expect(rf"DRAW_DECLINED\|{room}")
    bye(a, b)
    return r


@case("F", "F5 đối thủ đi quân thay vì trả lời → đề nghị hòa tự hết, người đề nghị nhận DRAW_DECLINED")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    play(room, w, bl, ["e2e4"])
    w.send(f"OFFER_DRAW|{room}")
    bl.expect(rf"DRAW_OFFERED\|{room}")
    bl.send(f"MOVE|{room}|e7e5")
    bl.expect(rf"MOVED\|{room}\|e7e5\|.*")
    w.expect(rf"MOVED\|{room}\|e7e5\|.*")
    r = w.expect(rf"DRAW_DECLINED\|{room}")
    bye(a, b)
    return r


@case("F", "F3 đề nghị hòa lần 2 khi lần 1 còn chờ → ERROR|INVALID_STATE")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    play(room, w, bl, ["e2e4"])
    w.send(f"OFFER_DRAW|{room}")
    bl.expect(rf"DRAW_OFFERED\|{room}")
    w.send(f"OFFER_DRAW|{room}")
    r = w.expect(r"ERROR\|INVALID_STATE\|OFFER_DRAW")
    bye(a, b)
    return r


@case("F", "F3 quá 3 lần đề nghị hòa trong một ván → ERROR|INVALID_STATE")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    play(room, w, bl, ["e2e4"])
    for _ in range(3):
        w.send(f"OFFER_DRAW|{room}")
        bl.expect(rf"DRAW_OFFERED\|{room}")
        bl.send(f"DECLINE_DRAW|{room}")
        w.expect(rf"DRAW_DECLINED\|{room}")
    w.send(f"OFFER_DRAW|{room}")
    r = w.expect(r"ERROR\|INVALID_STATE\|OFFER_DRAW")
    bye(a, b)
    return r


@case("F", "F4/F5 trả lời khi không có đề nghị → ERROR|INVALID_STATE")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    bl.send(f"ACCEPT_DRAW|{room}")
    r = bl.expect(r"ERROR\|INVALID_STATE\|ACCEPT_DRAW")
    bl.send(f"DECLINE_DRAW|{room}")
    bl.expect(r"ERROR\|INVALID_STATE\|DECLINE_DRAW")
    bye(a, b)
    return r


@case("F", "F4 ACCEPT_DRAW → GAME_OVER|room|DRAW|AGREED|0 cho cả hai")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    play(room, w, bl, ["e2e4"])
    w.send(f"OFFER_DRAW|{room}")
    bl.expect(rf"DRAW_OFFERED\|{room}")
    bl.send(f"ACCEPT_DRAW|{room}")
    r = w.expect(rf"GAME_OVER\|{room}\|DRAW\|AGREED\|0")
    bl.expect(rf"GAME_OVER\|{room}\|DRAW\|AGREED\|0")
    bye(a, b)
    return r


@case("F", "F6 RESIGN → GAME_OVER|room|<bên kia thắng>|RESIGN|0 (ván mời không tính Elo)")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    bl.send(f"RESIGN|{room}")
    r = w.expect(rf"GAME_OVER\|{room}\|WHITE_WIN\|RESIGN\|0")
    bl.expect(rf"GAME_OVER\|{room}\|WHITE_WIN\|RESIGN\|0")
    bye(a, b)
    return r


@case("F", "F2 chiếu hết (Fool's mate) → GAME_OVER|room|BLACK_WIN|CHECKMATE")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    play(room, w, bl, ["f2f3", "e7e5", "g2g4", "d8h4"])
    r = w.expect(rf"GAME_OVER\|{room}\|BLACK_WIN\|CHECKMATE\|0")
    bl.expect(rf"GAME_OVER\|{room}\|BLACK_WIN\|CHECKMATE\|0")
    bye(a, b)
    return r


@case("F", "F2 hết nước đi (stalemate 10 nước của Sam Loyd) → GAME_OVER|room|DRAW|STALEMATE")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    play(room, w, bl, ["e2e3", "a7a5", "d1h5", "a8a6", "h5a5", "h7h5", "h2h4", "a6h6", "a5c7", "f7f6",
                       "c7d7", "e8f7", "d7b7", "d8d3", "b7b8", "d3h7", "b8c8", "f7g6", "c8e6"])
    r = w.expect(rf"GAME_OVER\|{room}\|DRAW\|STALEMATE\|0")
    bl.expect(rf"GAME_OVER\|{room}\|DRAW\|STALEMATE\|0")
    bye(a, b)
    return r


@case("F", "F2 lặp lại thế cờ 3 lần → GAME_OVER|room|DRAW|DRAW_RULE")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    play(room, w, bl, ["g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8"])
    r = w.expect(rf"GAME_OVER\|{room}\|DRAW\|DRAW_RULE\|0")
    bl.expect(rf"GAME_OVER\|{room}\|DRAW\|DRAW_RULE\|0")
    bye(a, b)
    return r


INSUFFICIENT = "e2e4,f7f6,e4e5,b7b5,h2h4,h7h6,g2g4,d7d6,d2d3,d6e5,a2a3,e5e4,g1e2,d8d5,d3e4,a7a5,e2g1,e7e6,f1h3,f6f5,e1f1,d5c5,d1f3,c5e5,e4f5,f8c5,h1h2,e5b2,f3e3,c8b7,e3d4,b2b1,d4c5,e6f5,c5b5,b1b5,g1e2,h6h5,f2f3,b5b3,a1b1,b3b5,g4g5,g8e7,c2c4,c7c5,e2f4,e7g6,f4h5,b7c6,h2b2,b8a6,b2b5,e8d7,b5b6,c6f3,b6c6,f3h5,b1b5,d7e7,c6f6,h8h7,b5b6,h5d1,c1d2,d1b3,b6d6,h7h4,d2c3,h4d4,c3a1,a8e8,d6d7,e7d7,a1d4,b3c4,f1f2,d7c7,d4c3,e8e7,c3a5,c7c8,a3a4,g6h8,a5b4,c8d8,f6d6,d8c8,d6b6,c5b4,a4a5,c4d3,g5g6,b4b3,f2g3,d3e2,h3f5,c8d8,b6c6,d8e8,c6c4,a6c7,c4e4,e8f8,a5a6,h8g6,e4g4,g6h4,g4c4,c7e8,g3h4,e2c4,f5e4,e8f6,e4b7,f6e8,b7a8,e7e4,h4g5,e4h4,a8e4,b3b2,e4c2,e8f6,a6a7,b2b1q,c2h7,c4b5,g5h4,b1h7,h4g5,h7h1,g5f4,f8g8,f4g3,b5a4,a7a8q,g8h7,a8a5,h1f1,a5e5,f6d5,g3h4,f1d3,e5c3,g7g6,c3b4,a4c2,h4g4,d3g3,g4g3,d5c3,g3h4,c3b5,b4b5,c2a4,b5a4,h7g8,a4g4,g6g5,g4g5,g8f8,g5e7,f8e7".split(",")
FIFTY = "e2e3,g8h6,g2g3,f7f6,d2d3,h8g8,g1h3,g8h8,h3g5,c7c5,d3d4,b7b5,h2h4,b5b4,d1h5,h6f7,h5g4,h7h5,e1d2,e7e5,g4h5,b4b3,f1h3,b3c2,a2a3,f8e7,h1e1,h8h6,g5f7,e8f8,h5g6,d7d5,e3e4,h6g6,f2f4,c8d7,d4e5,d7c6,h3c8,d5e4,f7d8,f8e8,e1e4,g6g4,c8g4,e7f8,g4f5,a7a5,d8c6,b8d7,f5h3,c5c4,g3g4,f8b4,a3b4,d7e5,b4a5,a8a6,c6d4,a6a5,d4b5,e8e7,d2c2,e7f8,b1d2,c4c3,e4e5,f8g8,d2f3,c3b2,a1b1,f6e5,b5c7,a5a8,c1b2,a8a1,c2d2,e5f4,f3e1,a1a3,b1d1,a3a8,b2c1,g8h7,c7a6,a8e8,g4g5,e8e1,d1e1,g7g6,h3e6,h7g7,e1h1,g7h8,a6b8,f4f3,h1h3,h8h7,e6g8,h7g7,g8e6,f3f2,h3b3,g7f8,b8d7,f8g7,c1b2,g7h7,h4h5,f2f1q,d2e3,f1f6,e6c4,f6g5,e3d3,g5c1,c4d5,g6h5,d7f6,h7h6,f6h5,c1d2,d3d2,h6h7,b3c3,h7h8,b2c1,h8h7,c3b3,h7h6,b3b1,h6h5,d5h1,h5g6,b1b5,g6h7,h1c6,h7h8,b5b7,h8g8,b7g7,g8f8,c6a8,f8g7,d2e3,g7g8,e3d2,g8g7,a8g2,g7f7,g2d5,f7e7,d2e2,e7d8,e2f1,d8c8,d5f7,c8d7,c1g5,d7d6,f7g8,d6c7,g8e6,c7b7,f1g2,b7a7,g5e3,a7a6,e3b6,a6b7,b6g1,b7b8,e6d5,b8c8,d5g8,c8b8,g8h7,b8a8,h7e4,a8b8,e4d3,b8b7,g2g3,b7c6,d3h7,c6b7,g1a7,b7c8,g3f3,c8d7,a7f2,d7e7,f2e1,e7e6,h7g8,e6d7,g8a2,d7e7,f3g2,e7d8,a2d5,d8d7,d5e6,d7d6,e1d2,d6e7,d2c1,e7f6,c1h6,f6e5,e6h3,e5d5,g2g3,d5d6,g3f3,d6e5,f3g2,e5f6,h6f4,f6e7,g2g3,e7e8,h3e6,e8f8,g3h4,f8g7,e6h3,g7h8,h3g4,h8h7,g4d1,h7g7,f4c7,g7h6,c7b8,h6g6,b8c7,g6f5,d1a4,f5e4,h4g4,e4e3,g4g3,e3e2".split(",")


@case("F", "F2 không đủ quân chiếu hết ({} nửa nước) → GAME_OVER|room|DRAW|DRAW_RULE".format(len(INSUFFICIENT)))
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    last = play(room, w, bl, INSUFFICIENT)
    r = w.expect(rf"GAME_OVER\|{room}\|DRAW\|DRAW_RULE\|0")
    bl.expect(rf"GAME_OVER\|{room}\|DRAW\|DRAW_RULE\|0")
    bye(a, b)
    return r + "  (thế cuối: " + last.split("|")[3].split(" ")[0] + ")"


@case("F", "F2 luật 50 nước không ăn quân, không đi tốt ({} nửa nước) → GAME_OVER|room|DRAW|DRAW_RULE".format(len(FIFTY)))
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    last = play(room, w, bl, FIFTY)
    fen = last.split("|")[3]
    assert fen.split(" ")[4] == "100", "half-move clock = " + fen.split(" ")[4]
    r = w.expect(rf"GAME_OVER\|{room}\|DRAW\|DRAW_RULE\|0")
    bl.expect(rf"GAME_OVER\|{room}\|DRAW\|DRAW_RULE\|0")
    bye(a, b)
    return r + "  (FEN cuối có bộ đếm nửa nước = 100: " + fen + ")"


@case("F", "F2 ván xếp hạng → GAME_OVER có điểm Elo ±, đăng nhập lại thấy rating mới")
def _():
    n1, i1, p1 = new_user()
    n2, i2, p2 = new_user()
    a, b = login(n1, p1), login(n2, p2)
    a.send("FIND_MATCH|RANKED")
    a.expect(r"FIND_MATCH_OK\|RANKED")
    b.send("FIND_MATCH|RANKED")
    b.expect(r"FIND_MATCH_OK\|RANKED")
    la = a.expect(r"MATCH_FOUND\|.*\|RANKED\|\d+", 4)
    b.expect(r"MATCH_FOUND\|.*\|RANKED\|\d+", 4)
    room = la.split("|")[1]
    white, black = (a, b) if la.split("|")[2] == "WHITE" else (b, a)
    play(room, white, black, ["e2e4"])
    black.send(f"RESIGN|{room}")
    rw = white.expect(rf"GAME_OVER\|{room}\|WHITE_WIN\|RESIGN\|\+16")
    rb = black.expect(rf"GAME_OVER\|{room}\|WHITE_WIN\|RESIGN\|-16")
    name_w, pw_w = (n1, p1) if white is a else (n2, p2)
    bye(a, b)
    c = C(label=name_w)
    c.send(f"LOGIN|{name_w}|{pw_w}")
    lr = c.expect(r"LOGIN_OK\|1216\|.*")
    bye(c)
    return f"{rw}  /  {rb}  /  {lr}"


@case("F", "F2 đối thủ mất kết nối giữa ván → GAME_OVER|room|<mình thắng>|DISCONNECT")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    play(room, w, bl, ["e2e4"])
    bl.close()
    r = w.expect(rf"GAME_OVER\|{room}\|WHITE_WIN\|DISCONNECT\|0", 4)
    bye(w)
    return r


@case("F", "F2 hết giờ (server test: đồng hồ 3 giây) → GAME_OVER|room|<bên kia thắng>|TIMEOUT")
def _():
    a, b = fresh(PORT_CLOCK), fresh(PORT_CLOCK)
    room, w, bl = game(a, b)
    play(room, w, bl, ["e2e4", "e7e5"])   # white's clock now runs
    r = w.expect(rf"GAME_OVER\|{room}\|BLACK_WIN\|TIMEOUT\|0", 6)
    bl.expect(rf"GAME_OVER\|{room}\|BLACK_WIN\|TIMEOUT\|0", 2)
    bye(a, b)
    return r


@case("F", "F2 trắng không đi nước đầu (server test: 3 giây) → GAME_OVER|room|ABORTED|NO_FIRST_MOVE")
def _():
    a, b = fresh(PORT_CLOCK), fresh(PORT_CLOCK)
    room, w, bl = game(a, b)
    r = w.expect(rf"GAME_OVER\|{room}\|ABORTED\|NO_FIRST_MOVE\|0", 6)
    bl.expect(rf"GAME_OVER\|{room}\|ABORTED\|NO_FIRST_MOVE\|0", 2)
    bye(a, b)
    return r


@case("F", "Sau khi ván kết thúc, gửi MOVE → ERROR|INVALID_STATE; người chơi về IDLE")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    bl.send(f"RESIGN|{room}")
    w.expect(rf"GAME_OVER\|{room}\|.*")
    bl.expect(rf"GAME_OVER\|{room}\|.*")
    w.send(f"MOVE|{room}|e2e4")
    r = w.expect(r"ERROR\|INVALID_STATE\|MOVE")
    w.send("FIND_MATCH|RANDOM")
    w.expect(r"FIND_MATCH_OK\|RANDOM")
    w.send("CANCEL_MATCH")
    w.expect(r"CANCEL_MATCH_OK")
    bye(a, b)
    return r


# =============================================================== E: leaving

@case("E", "E1 LOGOUT → server đóng kết nối, người khác nhận ONLINE_LIST không còn người đó")
def _():
    a, b = fresh(), fresh()
    a.drain()
    b.send("LOGOUT")
    assert b.wait_closed(), "server closes the connection"
    r = a.expect(rf"ONLINE_LIST\|(?!.*{b.id}).*", skip_online=False)
    bye(a)
    return r[:80]


@case("B", "B2 ADD_FRIEND giữa ván RANDOM (hai bên xác nhận) → ADD_FRIEND_OK, ONLINE_LIST có cờ Y, ván vẫn tiếp tục")
def _():
    a, b = fresh(), fresh()
    for player in (a, b):
        player.send("FIND_MATCH|RANDOM")
        player.expect(r"FIND_MATCH_OK\|RANDOM")
    match = a.expect(r"MATCH_FOUND\|.*", 4).split("|")
    room = match[1]
    w, bl = (a, b) if match[2] == "WHITE" else (b, a)
    b.expect(rf"MATCH_FOUND\|{room}\|.*", 4)
    b.send(f"ADD_FRIEND|{a.id}")
    b.expect(rf"FRIEND_SENT\|{a.id}")
    a.expect(rf"FRIEND_REQUEST\|{b.id}\|{b.name}")
    a.send(f"ACCEPT_FRIEND|{b.id}")
    a.expect(rf"ADD_FRIEND_OK\|{b.id}\|{b.name}")
    a.expect(rf"ONLINE_LIST\|.*{b.id}:{b.name}:\d+:PLAYING:Y.*", skip_online=False)
    r = b.expect(rf"ADD_FRIEND_OK\|{a.id}\|{a.name}")
    b.expect(rf"ONLINE_LIST\|.*{a.id}:{a.name}:\d+:PLAYING:Y.*", skip_online=False)
    play(room, w, bl, ["e2e4"])
    bye(a, b)
    return r


@case("E", "E1 LOGOUT giữa ván → ERROR|INVALID_STATE (phải xin thua trước)")
def _():
    a, b = fresh(), fresh()
    room, w, bl = game(a, b)
    w.send("LOGOUT")
    r = w.expect(r"ERROR\|INVALID_STATE\|LOGOUT")
    bye(a, b)
    return r


@case("E", "E1 đang tìm trận rồi mất kết nối → bị bỏ khỏi hàng đợi (người khác tìm không ghép nhầm)")
def _():
    a, b = fresh(), fresh()
    a.send("FIND_MATCH|RANDOM")
    a.expect(r"FIND_MATCH_OK\|RANDOM")
    a.close()
    time.sleep(0.4)
    b.send("FIND_MATCH|RANDOM")
    b.expect(r"FIND_MATCH_OK\|RANDOM")
    b.nothing(1.5)
    b.send("CANCEL_MATCH")
    r = b.expect(r"CANCEL_MATCH_OK")
    bye(b)
    return "không có MATCH_FOUND với người đã rời đi"


@case("D", "Hai phòng cùng mời, bấm đồng ý hai lần chỉ vào phòng thứ nhất")
def _():
    a, b, x = fresh(), fresh(), fresh()
    try:
        friends(a, x)
        friends(b, x)
        codes = []
        for owner in (a, b):
            owner.send("CREATE_ROOM")
            code = owner.expect(r"CREATE_ROOM_OK\|R[0-9A-F]{8}").split("|")[1]
            codes.append(code)
            owner.send(f"INVITE|{code}|{x.id}")
            owner.expect(rf"INVITE_OK\|{x.id}")
            x.expect(rf"INVITED\|{code}\|{owner.id}\|{owner.name}")
        assert codes[0] != codes[1]
        x.send(f"ACCEPT_INVITE|{codes[0]}|{a.id}")
        x.send(f"ACCEPT_INVITE|{codes[1]}|{b.id}")
        x.expect(rf"MATCH_FOUND\|{codes[0]}\|.*")
        a.expect(rf"MATCH_FOUND\|{codes[0]}\|.*")
        x.expect(r"ERROR\|INVALID_STATE\|ACCEPT_INVITE")
        b.expect(rf"INVITE_EXPIRED\|{x.id}\|ACCEPTED_OTHER")
        b.send(f"CLOSE_ROOM|{codes[1]}")
        b.expect(rf"CLOSE_ROOM_OK\|{codes[1]}")
        return str(codes)
    finally:
        bye(a, b, x)


@case("D", "Chủ phòng hủy đúng lúc khách chấp nhận, chỉ một kết quả hợp lệ")
def _():
    from concurrent.futures import ThreadPoolExecutor
    from threading import Barrier
    a, b = fresh(), fresh()
    try:
        friends(a, b)
        a.send("CREATE_ROOM")
        code = a.expect(r"CREATE_ROOM_OK\|R[0-9A-F]{8}").split("|")[1]
        a.send(f"INVITE|{code}|{b.id}")
        a.expect(rf"INVITE_OK\|{b.id}")
        b.expect(rf"INVITED\|{code}\|{a.id}\|{a.name}")
        gate = Barrier(2)

        def simultaneous(client, line):
            gate.wait(timeout=2)
            client.send(line)

        with ThreadPoolExecutor(2) as pool:
            cancel = pool.submit(simultaneous, a, f"CANCEL_INVITE|{code}|{b.id}")
            accept = pool.submit(simultaneous, b, f"ACCEPT_INVITE|{code}|{a.id}")
            cancel.result()
            accept.result()
        first = a.expect(rf"MATCH_FOUND\|{code}\|.*|CANCEL_INVITE_OK\|{b.id}")
        if first.startswith("MATCH_FOUND"):
            b.expect(rf"MATCH_FOUND\|{code}\|.*")
            a.expect(r"ERROR\|INVALID_STATE\|CANCEL_INVITE")
        else:
            b.expect(rf"INVITE_EXPIRED\|{a.id}\|CANCELLED")
            b.expect(r"ERROR\|INVALID_STATE\|ACCEPT_INVITE")
        return first
    finally:
        bye(a, b)


@case("F", "Ba phòng đồng thời, sai phòng bị chặn, MOVED và GAME_OVER chỉ đến đúng cặp")
def _():
    clients = [fresh() for _ in range(6)]
    try:
        rooms = [game(clients[i], clients[i+1]) for i in (0, 2, 4)]
        assert len({r for r, _, _ in rooms}) == 3
        for i, (room, white, black) in enumerate(rooms):
            white.send(f"MOVE|{rooms[(i+1) % 3][0]}|e2e4")
            white.expect(r"ERROR\|INVALID_STATE\|MOVE")
            play(room, white, black, (("d2d4", "d7d5"), ("e2e4", "e7e5"), ("c2c4", "c7c5"))[i])
        for room, white, black in rooms:
            black.send(f"RESIGN|{room}")
            for client in (white, black):
                client.expect(rf"GAME_OVER\|{room}\|WHITE_WIN\|RESIGN\|0")
        for client in clients:
            client.nothing(0.1)
        return ", ".join(r for r, _, _ in rooms)
    finally:
        bye(*clients)


# =============================================================== run

if __name__ == "__main__":
    t0 = time.time()
    for run in CASES:
        run()
    names = {"A": "A. Đăng ký, đăng nhập", "B": "B. Online, bạn bè, xếp hạng", "C": "C. Tìm trận",
             "D": "D. Mời chơi", "E": "E. Rời đi", "F": "F. Trong ván", "G": "G. Lỗi định dạng, trạng thái"}
    out = []
    for g in "ABCDEFG":
        rows = [r for r in results if r[0] == g]
        ok = sum(1 for r in rows if r[2])
        out.append(f"\n== {names[g]}: {ok}/{len(rows)} đạt")
        for _, name, passed, detail in rows:
            out.append(f"  [{'ĐẠT' if passed else 'LỖI'}] {name}")
            if detail:
                out.append(f"         {detail}")
    total = sum(1 for r in results if r[2])
    out.append(f"\nTỔNG: {total}/{len(results)} trường hợp đạt  ({time.time() - t0:.0f} giây)")
    print("\n".join(out))
    sys.exit(0 if results and total == len(results) else 1)
