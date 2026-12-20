package hust.chess.server.lobby;

import hust.chess.common.protocol.ErrorCode;
import hust.chess.common.protocol.LeaderboardRow;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.MessageType;
import hust.chess.common.protocol.Messages;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.Values.AddFriendFail;
import hust.chess.common.protocol.Values.Colour;
import hust.chess.common.protocol.Values.GameMode;
import hust.chess.common.protocol.Values.InviteExpired;
import hust.chess.common.protocol.Values.InviteFail;
import hust.chess.common.protocol.Values.LoginFail;
import hust.chess.common.protocol.Values.MatchMode;
import hust.chess.common.protocol.Values.RegisterFail;
import hust.chess.server.auth.UserAccount;
import hust.chess.server.auth.UserStore;
import hust.chess.server.dispatch.ServerValidator;
import hust.chess.server.friend.FriendStore;
import hust.chess.server.game.GameRoom;
import hust.chess.server.session.Session;
import hust.chess.server.session.SessionState;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The Lobby ("Xử lý đồng thời" in the full message list): one thread that keeps the shared data
 * (who is online, the matchmaking queue, invitations, open game rooms) and handles its work one task
 * at a time, taken from a queue. Reader threads and timers only put tasks into that queue
 * ({@link #submit}). Only this thread sends ONLINE_LIST.
 *
 * <p>Handles A1, A2, B1–B3, C1–C3, D1–D5, E1 and lost connections. Game messages (F) go to the
 * player's {@link GameRoom}, which tells the Lobby when the game is over.
 *
 * <p>Every method except {@link #submit} must run on the Lobby thread.
 */
public final class Lobby implements GameRoom.Listener {

    private static final Logger LOG = Logger.getLogger(Lobby.class.getName());

    /** A pending invitation (D). A player has at most one invitation out, and may receive several. */
    private static final class Invitation {
        final Session inviter;
        final Session invitee;
        Scheduler.Timer timer;

        Invitation(Session inviter, Session invitee) {
            this.inviter = inviter;
            this.invitee = invitee;
        }

        Session other(Session player) {
            return player == inviter ? invitee : inviter;
        }
    }

    private final UserStore users;
    private final FriendStore friends;
    private final LobbyConfig config;
    private final Scheduler scheduler;
    private final Executor executor;
    private final BooleanSupplier firstPlaysWhite;

    private final Map<String, Session> online = new HashMap<>();
    /** Friends of each online player, read from the FriendStore once at LOGIN and kept up to date by ADD_FRIEND. */
    private final Map<String, Set<String>> friendsOfOnline = new HashMap<>();
    private final Matchmaker matchmaker;
    private final Map<Session, Scheduler.Timer> matchTimers = new HashMap<>();
    /** The invitation each player has out, by inviter id (at most one). */
    private final Map<String, Invitation> outgoing = new HashMap<>();
    /** The invitations each player has received, by invitee id, then by inviter id in the order they came. */
    private final Map<String, Map<String, Invitation>> incoming = new HashMap<>();
    private final Map<String, GameRoom> rooms = new HashMap<>();
    public static final Duration RANDOM_WINDOW = Duration.ofMillis(500);
    private final Map<String, String> waitingRooms = new HashMap<>();
    private long nextRoom = 1;

    private String newRoomId() {
        return "R%08X".formatted(nextRoom++ & 0xffff_ffffL);
    }

    private Scheduler.Timer randomTimer;
    private Scheduler.Timer scanTimer;
    private ExecutorService ownThread;
    private Consumer<RuntimeException> onTaskFailure = e -> LOG.log(Level.SEVERE, "Lobby task failed", e);

    /**
     * @param executor        runs Lobby tasks one at a time (the Lobby thread; tests use {@code Runnable::run})
     * @param firstPlaysWhite colour choice for a new game: true = the first player (longer waiting / inviter) is white
     */
    public Lobby(UserStore users, FriendStore friends, LobbyConfig config, Scheduler scheduler,
                 Executor executor, BooleanSupplier firstPlaysWhite) {
        this.users = users;
        this.friends = friends;
        this.config = config;
        this.scheduler = scheduler;
        this.executor = executor;
        this.firstPlaysWhite = firstPlaysWhite;
        this.matchmaker = new Matchmaker(config);
    }

    /** The real Lobby: its own thread, real clock, random colours; the queue scan timer is running. */
    public static Lobby start(UserStore users, FriendStore friends, LobbyConfig config) {
        return start(users, friends, config, () -> ThreadLocalRandom.current().nextBoolean());
    }

    /** Like {@link #start(UserStore, FriendStore, LobbyConfig)} with a chosen colour rule (tests). */
    public static Lobby start(UserStore users, FriendStore friends, LobbyConfig config, BooleanSupplier firstPlaysWhite) {
        ExecutorService thread = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "lobby");
            t.setDaemon(true);
            return t;
        });
        Lobby lobby = new Lobby(users, friends, config, Scheduler.system(), thread, firstPlaysWhite);
        lobby.ownThread = thread;
        lobby.startTimers();
        return lobby;
    }

    /** What to do when a task throws (default: log it and go on). Tests make it fail loudly. */
    public void onTaskFailure(Consumer<RuntimeException> handler) {
        this.onTaskFailure = handler;
    }

    /** Starts scanning the matchmaking queue every {@code scanInterval}. */
    public void startTimers() {
        scanTimer = scheduler.every(config.scanInterval(), () -> submit(this::scan));
    }

    public void stop() {
        if (randomTimer != null) {
            randomTimer.cancel();
        }
        if (scanTimer != null) {
            scanTimer.cancel();
        }
        if (ownThread != null) {
            ownThread.shutdownNow();
        }
    }

    /** Puts a task into the Lobby queue. Safe to call from any thread. */
    public void submit(Runnable task) {
        try {
            executor.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    onTaskFailure.accept(e);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            LOG.fine("Lobby stopped: task ignored"); // the server is shutting down (connections closing)
        }
    }

    // =========================== entry points ===========================

    /**
     * A request routed to the Lobby. The state is checked here, on the Lobby thread, because it may
     * have changed since the reader thread read the line (e.g. CANCEL_MATCH just after MATCH_FOUND).
     */
    public void handle(Session player, Message message) {
        MessageType type = message.type();
        if (!ServerValidator.allowed(player, message)) {
            invalidState(player, type);
            return;
        }
        if (type == MessageType.FIND_MATCH && waitingRooms.containsKey(player.id())) {
            invalidState(player, type);
            return;
        }
        if (type == MessageType.INVITE || type == MessageType.CANCEL_INVITE
                || type == MessageType.ACCEPT_INVITE || type == MessageType.DECLINE_INVITE) {
            String owner = type == MessageType.INVITE || type == MessageType.CANCEL_INVITE
                    ? player.id() : message.field(message.fields().size() - 1);
            String requested = message.fields().size() == 2 ? message.field(0) : null;
            if (!java.util.Objects.equals(requested, waitingRooms.get(owner))) {
                invalidState(player, type);
                return;
            }
        }
        switch (type) {
            case REGISTER -> register(player, message);
            case LOGIN -> login(player, message);
            case LOGOUT -> logout(player);
            case ADD_FRIEND -> addFriend(player, message.field(0));
            case LEADERBOARD -> leaderboard(player);
            case FIND_MATCH -> findMatch(player, message.enumField(0, MatchMode.class));
            case CANCEL_MATCH -> cancelMatch(player);
            case ACCEPT_FRIEND, DECLINE_FRIEND -> answerFriend(player, message);
            case CREATE_ROOM -> {
                if (waitingRooms.containsKey(player.id()) || outgoing.containsKey(player.id())) {
                    player.send(Message.of(MessageType.CREATE_ROOM_FAIL, "BUSY"));
                } else {
                    String room = newRoomId();
                    waitingRooms.put(player.id(), room);
                    player.send(Message.of(MessageType.CREATE_ROOM_OK, room));
                }
            }
            case CLOSE_ROOM -> {
                if (!waitingRooms.remove(player.id(), message.field(0))) {
                    invalidState(player, type);
                    return;
                }
                Invitation pending = outgoing.get(player.id());
                if (pending != null) {
                    cancelInvite(player, pending.invitee.id());
                }
                player.send(Message.of(MessageType.CLOSE_ROOM_OK, message.field(0)));
            }
            case INVITE -> invite(player, message.field(message.fields().size() - 1));
            case ACCEPT_INVITE -> acceptInvite(player, message.field(message.fields().size() - 1));
            case DECLINE_INVITE -> declineInvite(player, message.field(message.fields().size() - 1));
            case CANCEL_INVITE -> cancelInvite(player, message.field(message.fields().size() - 1));
            default -> invalidState(player, type);
        }
    }

    /**
     * The connection is gone. While PLAYING the player loses (F2, reason DISCONNECT, under the room's lock);
     * in any case: leave the queue, end all invitations (the other players get INVITE_EXPIRED|id|LEFT),
     * leave the online list and send ONLINE_LIST to everybody (E1 steps 1, 2, 3, 5). Safe to call twice.
     */
    public void disconnected(Session player) {
        player.setState(SessionState.DISCONNECTED);
        GameRoom room = player.room();
        if (room != null) {
            room.playerDisconnected(player);
        }
        if (leave(player)) {
            broadcastOnlineList();
        }
    }

    /** From a game room (any thread): the game is over. Drops the room and sends ONLINE_LIST to everybody (F2 step 5). */
    @Override
    public void gameEnded(GameRoom room) {
        submit(() -> {
            rooms.remove(room.id());
            if (!room.endedByDisconnect()) { // after a lost connection, disconnected() sends the list once
                broadcastOnlineList();
            }
        });
    }

    // =========================== A. accounts ===========================

    /**
     * A1. Order of checks: username, password, username free (not case-sensitive). The server generates
     * a random id and returns it in REGISTER_OK|id. Stays CONNECTED: the player must LOGIN.
     */
    private void register(Session player, Message message) {
        player.send(registerAnswer(message));
    }

    /**
     * A1 without the Lobby's data: checks, hashes the password and saves the account (the store is thread-safe
     * and the username UNIQUE), so it may run on the client's reader thread. Safe to call from any thread.
     */
    public Message registerAnswer(Message message) {
        String username = message.field(0);
        String password = message.field(1);
        Optional<RegisterFail> failure = ServerValidator.credentials(message);
        if (failure.isPresent()) {
            return Messages.registerFail(failure.get());
        }
        UserStore.Registration registration = users.register(username, password);
        return registration.result() == UserStore.RegisterResult.OK
                ? Messages.registerOk(registration.id())
                : Messages.registerFail(RegisterFail.USERNAME_TAKEN);
    }

    /** A2 first half: the password check (the slow hash). Safe to call from any thread. */
    public Optional<UserAccount> authenticate(Message login) {
        if (ServerValidator.credentials(login).isPresent()) {
            return Optional.empty();
        }
        return users.authenticate(login.field(0), login.field(1));
    }

    /** A2 with the password checked here, on the Lobby thread (option "hash in the Lobby"). */
    private void login(Session player, Message message) {
        completeLogin(player, authenticate(message));
    }

    /**
     * A2 second half, on the Lobby thread, one at a time: the account already online → ALREADY_ONLINE (the first
     * login stays); OK → IDLE, LOGIN_OK, ONLINE_LIST to everybody. The state is checked again here: the
     * password was checked on another thread.
     */
    public void completeLogin(Session player, Optional<UserAccount> account) {
        if (player.state() != SessionState.CONNECTED) {
            invalidState(player, MessageType.LOGIN);
            return;
        }
        if (account.isEmpty()) {
            player.send(Messages.loginFail(LoginFail.WRONG_CREDENTIALS));
            return;
        }
        if (online.containsKey(account.get().id())) {
            player.send(Messages.loginFail(LoginFail.ALREADY_ONLINE));
            return;
        }
        online.put(account.get().id(), player);
        String id = account.get().id();
        Set<String> confirmed = new HashSet<>(friends.friendsOf(id));
        Set<String> received = new HashSet<>(friends.followersOf(id));
        confirmed.retainAll(received);
        received.removeAll(confirmed);
        friendsOfOnline.put(id, confirmed);
        player.loggedIn(account.get());
        player.send(Messages.loginOk(account.get().rating(), account.get().id()));
        for (String sender : received) {
            users.findById(sender).ifPresent(u -> player.send(Message.of(MessageType.FRIEND_REQUEST, sender, u.username())));
        }
        broadcastOnlineList();
    }

    /** E1: no answer. Leave the queue, end the invitations (LEFT), leave the online list, close, ONLINE_LIST to all. */
    private void logout(Session player) {
        player.setState(SessionState.DISCONNECTED);
        boolean wasOnline = leave(player);
        player.close();
        if (wasOnline) {
            broadcastOnlineList();
        }
    }

    /** Steps shared by LOGOUT and a lost connection. @return true if the player was in the online list */
    private boolean leave(Session player) {
        if (matchmaker.remove(player)) {
            cancelMatchTimer(player);
        }
        if (player.id() != null && online.get(player.id()) == player) {
            waitingRooms.remove(player.id());
        }
        endInvitations(player, InviteExpired.LEFT);
        String id = player.id();
        if (id != null && online.remove(id, player)) {
            friendsOfOnline.remove(id);
            return true;
        }
        return false;
    }

    // =========================== B. online list, friends, leaderboard ===========================

    /** One directed edge is pending. The recipient alone may add the reverse edge. */
    private void addFriend(Session player, String friendId) {
        if (users.findById(friendId).isEmpty()) {
            player.send(Messages.addFriendFail(AddFriendFail.USER_NOT_FOUND));
        } else if (friendId.equals(player.id())) {
            player.send(Messages.addFriendFail(AddFriendFail.SELF_TARGET));
        } else if (friendsOfOnline.get(player.id()).contains(friendId)) {
            player.send(Messages.addFriendFail(AddFriendFail.ALREADY_FRIEND));
        } else if (friends.isFriend(friendId, player.id()) || !friends.add(player.id(), friendId)) {
            invalidState(player, MessageType.ADD_FRIEND);
        } else {
            player.send(Message.of(MessageType.FRIEND_SENT, friendId));
            Session target = online.get(friendId);
            if (target != null) {
                target.send(Message.of(MessageType.FRIEND_REQUEST, player.id(), player.username()));
            }
        }
    }

    private void answerFriend(Session player, Message request) {
        String id = request.field(0);
        String me = player.id();
        if (!friends.isFriend(id, me) || friends.isFriend(me, id)) {
            invalidState(player, request.type());
            return;
        }
        Session other = online.get(id);
        if (request.type() == MessageType.DECLINE_FRIEND) {
            friends.remove(id, me);
            player.send(Message.of(MessageType.FRIEND_DECLINED, id));
            if (other != null) {
                other.send(Message.of(MessageType.FRIEND_DECLINED, me));
            }
            return;
        }
        if (!friends.add(me, id)) {
            invalidState(player, request.type());
            return;
        }
        friendsOfOnline.get(me).add(id);
        player.send(Messages.addFriendOk(id, users.findById(id).orElseThrow().username()));
        if (other != null) {
            friendsOfOnline.get(id).add(me);
            other.send(Messages.addFriendOk(me, player.username()));
            Snapshot current = snapshot();
            sendOnlineList(current, player);
            sendOnlineList(current, other);
        }
    }

    /** B3: top 20 and the player's own rank (may be above 20). */
    private void leaderboard(Session player) {
        UserStore.Leaderboard board = users.leaderboard(player.id(), Protocol.LEADERBOARD_SIZE);
        List<LeaderboardRow> rows = new ArrayList<>();
        for (int i = 0; i < board.top().size(); i++) {
            UserAccount account = board.top().get(i);
            rows.add(new LeaderboardRow(i + 1, account.id(), account.username(), account.rating()));
        }
        player.send(Messages.leaderboard(Math.max(board.myRank(), 1), rows));
    }

    /** Order of ONLINE_LIST inside each group (friends, others): name not case-sensitive, then id. */
    private static final Comparator<Session> BY_NAME = Comparator
            .comparing((Session p) -> p.username().toLowerCase(Locale.ROOT))
            .thenComparing(Session::id);

    /**
     * Everybody online sorted by name, each with the start of their ONLINE_LIST element
     * ({@code id:name:rating:status:}); only the friend flag differs from one receiver to another.
     * Built once per change and shared by all receivers.
     */
    private record Snapshot(List<Session> players, String[] elements) {
    }

    private Snapshot snapshot() {
        List<Session> players = new ArrayList<>(online.values());
        players.sort(BY_NAME);
        String[] elements = new String[players.size()];
        for (int i = 0; i < elements.length; i++) {
            Session p = players.get(i);
            elements[i] = p.id() + ':' + p.username() + ':' + p.rating() + ':' + p.status() + ':';
        }
        return new Snapshot(players, elements);
    }

    /**
     * B1 for one receiver: everybody online except the receiver; friends (friend = Y) first, then the others,
     * each group by name. The friend ids come from RAM (read at LOGIN), not from the database.
     * One pass over the shared snapshot: O(N) per receiver.
     */
    private static String onlineListLine(Snapshot snapshot, Session receiver, Set<String> myFriends) {
        int count = snapshot.players().size() - (snapshot.players().contains(receiver) ? 1 : 0);
        StringBuilder friendsPart = new StringBuilder(32 * count + 16).append("ONLINE_LIST|").append(count);
        StringBuilder othersPart = new StringBuilder(32 * count);
        for (int i = 0; i < snapshot.elements().length; i++) {
            Session p = snapshot.players().get(i);
            if (p == receiver) {
                continue;
            }
            if (myFriends.contains(p.id())) {
                friendsPart.append('|').append(snapshot.elements()[i]).append('Y');
            } else {
                othersPart.append('|').append(snapshot.elements()[i]).append('N');
            }
        }
        return friendsPart.append(othersPart).toString();
    }

    private void sendOnlineList(Snapshot snapshot, Session receiver) {
        receiver.sendOnlineList(onlineListLine(snapshot, receiver,
                friendsOfOnline.getOrDefault(receiver.id(), Set.of())));
    }

    /**
     * B1 cases (1) and (2): someone logged in, logged out, lost the connection or changed status
     * (IDLE, SEARCHING, PLAYING): everybody online gets the whole list again.
     */
    private void broadcastOnlineList() {
        Snapshot snapshot = snapshot();
        for (Session session : snapshot.players()) {
            sendOnlineList(snapshot, session);
        }
    }

    // =========================== C. matchmaking ===========================

    /**
     * C1: end all invitations of the player (sent and received; the other players get INVITE_EXPIRED|id|SEARCHING,
     * the player himself knows from FIND_MATCH_OK), join the queue, start the 60 s timer, SEARCHING.
     */
    private void findMatch(Session player, MatchMode mode) {
        endInvitations(player, InviteExpired.SEARCHING);
        player.send(Messages.findMatchOk(mode));
        Matchmaker.Entry entry = matchmaker.add(player, mode, player.rating(), scheduler.now());
        matchTimers.put(player, scheduler.schedule(config.matchTimeout(), () -> submit(() -> matchTimedOut(entry))));
        player.setState(SessionState.SEARCHING);
        broadcastOnlineList();
        if (mode == MatchMode.RANKED) {
            scan();
        } else if (randomTimer == null && matchmaker.hasRandomPair()) {
            // Later arrivals do not reset the deadline. Read the live queue after
            // cancellations and disconnects have been processed by the lobby.
            randomTimer = scheduler.schedule(RANDOM_WINDOW, () -> submit(() -> {
                randomTimer = null;
                startMatches(matchmaker.matchRandom(ThreadLocalRandom.current()));
            }));
        }
    }

    /** Timer task: still in the queue after 60 s → MATCH_TIMEOUT, back to IDLE. Ignored if already matched or cancelled. */
    private void matchTimedOut(Matchmaker.Entry entry) {
        Session player = entry.session();
        if (matchmaker.entryOf(player).orElse(null) != entry) {
            return;
        }
        matchmaker.remove(player);
        matchTimers.remove(player);
        player.send(Messages.matchTimeout(entry.mode()));
        player.setState(SessionState.IDLE);
        broadcastOnlineList();
    }

    /** C3. A late CANCEL_MATCH (already matched or timed out) is refused by the state check in {@link #handle}. */
    private void cancelMatch(Session player) {
        matchmaker.remove(player);
        cancelMatchTimer(player);
        player.send(Messages.cancelMatchOk());
        player.setState(SessionState.IDLE);
        broadcastOnlineList();
    }

    /** Runs on every ranked request and every {@code scanInterval}. */
    void scan() {
        startMatches(matchmaker.matchRanked(scheduler.now()));
    }

    private void startMatches(List<Matchmaker.Pair> pairs) {
        for (Matchmaker.Pair pair : pairs) {
            cancelMatchTimer(pair.first().session());
            cancelMatchTimer(pair.second().session());
            GameMode mode = pair.first().mode() == MatchMode.RANKED ? GameMode.RANKED : GameMode.RANDOM;
            startGame(pair.first().session(), pair.second().session(), mode);
        }
    }

    private void cancelMatchTimer(Session player) {
        Scheduler.Timer timer = matchTimers.remove(player);
        if (timer != null) {
            timer.cancel();
        }
    }

    /**
     * C2: random colours, server-issued room code, both PLAYING, white's first-move timer starts,
     * MATCH_FOUND to each (with the clock), every other invitation of the two players ends (the other players get
     * INVITE_EXPIRED|id|ACCEPTED_OTHER), then one ONLINE_LIST to everybody after both changed state.
     */
    private void startGame(Session first, Session second, GameMode mode) {
        boolean firstWhite = firstPlaysWhite.getAsBoolean();
        Session white = firstWhite ? first : second;
        Session black = firstWhite ? second : first;
        String code = waitingRooms.remove(first.id());
        waitingRooms.remove(second.id());
        if (code == null) {
            code = newRoomId();
        }
        GameRoom room = new GameRoom(white, black, mode, users, this, new hust.chess.server.game.ChesslibRules(),
                scheduler, config.clock(), config.firstMoveTimeout(), code);
        rooms.put(room.id(), room);
        white.startGame(room);
        black.startGame(room);
        // before MATCH_FOUND leaves: white may answer with a MOVE (reader thread) while this task still runs,
        // and starting the room after that move would replace black's clock by the first-move timer
        room.start();
        int clock = config.clockSeconds();
        white.send(Messages.matchFound(room.id(), Colour.WHITE, black.username(), black.rating(), mode, clock));
        black.send(Messages.matchFound(room.id(), Colour.BLACK, white.username(), white.rating(), mode, clock));
        endInvitations(white, InviteExpired.ACCEPTED_OTHER);
        endInvitations(black, InviteExpired.ACCEPTED_OTHER);
        broadcastOnlineList();
    }

    // =========================== D. invitations ===========================

    /**
     * D1: only a confirmed friend (B2), online and not SEARCHING / PLAYING.
     * Checks in this order, first failure wins: USER_NOT_FOUND, SELF_TARGET, NOT_FRIEND, OFFLINE,
     * INVITE_PENDING (the inviter already has an invitation out, even to the same player), BUSY (the invitee is
     * SEARCHING or PLAYING). A player may receive several invitations at once, each with its own 30 s timer.
     * If the invitee has already invited the inviter, the two invitations meet: the game starts at once
     * (MATCH_FOUND to both, no INVITE_OK).
     */
    private void invite(Session inviter, String inviteeId) {
        InviteFail fail = null;
        Session invitee = online.get(inviteeId);
        if (users.findById(inviteeId).isEmpty()) {
            fail = InviteFail.USER_NOT_FOUND;
        } else if (inviteeId.equals(inviter.id())) {
            fail = InviteFail.SELF_TARGET;
        } else if (!friendsOfOnline.get(inviter.id()).contains(inviteeId)) {
            fail = InviteFail.NOT_FRIEND;
        } else if (invitee == null) {
            fail = InviteFail.OFFLINE;
        } else if (outgoing.containsKey(inviter.id())) {
            fail = InviteFail.INVITE_PENDING;
        } else if (invitee.state() != SessionState.IDLE) {
            fail = InviteFail.BUSY;
        }
        if (fail != null) {
            inviter.send(Messages.inviteFail(fail));
            return;
        }
        Invitation reverse = received(inviter).get(inviteeId);
        if (reverse != null) { // the invitee invited the inviter first: both want this game
            removeInvitation(reverse);
            startGame(invitee, inviter, GameMode.INVITE);
            return;
        }
        Invitation invitation = new Invitation(inviter, invitee);
        outgoing.put(inviter.id(), invitation);
        incoming.computeIfAbsent(inviteeId, k -> new LinkedHashMap<>()).put(inviter.id(), invitation);
        invitation.timer = scheduler.schedule(config.inviteTimeout(), () -> submit(() -> inviteTimedOut(invitation)));
        inviter.send(Messages.inviteOk(inviteeId));
        String room = waitingRooms.get(inviter.id());
        invitee.send(room == null ? Messages.invited(inviter.id(), inviter.username())
                : Message.of(MessageType.INVITED, room, inviter.id(), inviter.username()));
    }

    /**
     * D2: the invitee accepts one of the invitations he received → MATCH_FOUND (mode INVITE) for both; every other
     * invitation of the two players ends with ACCEPTED_OTHER (in {@link #startGame}).
     * No such invitation (expired, cancelled, never sent) → ERROR|INVALID_STATE.
     */
    private void acceptInvite(Session invitee, String inviterId) {
        Invitation invitation = received(invitee).get(inviterId);
        if (invitation == null) {
            invalidState(invitee, MessageType.ACCEPT_INVITE);
            return;
        }
        removeInvitation(invitation);
        startGame(invitation.inviter, invitee, GameMode.INVITE);
    }

    /** D3: the inviter gets INVITE_DECLINED|inviteeId; the invitee gets nothing. Other invitations stay. */
    private void declineInvite(Session invitee, String inviterId) {
        Invitation invitation = received(invitee).get(inviterId);
        if (invitation == null) {
            invalidState(invitee, MessageType.DECLINE_INVITE);
            return;
        }
        removeInvitation(invitation);
        invitation.inviter.send(Messages.inviteDeclined(invitee.id()));
    }

    /**
     * D5: the inviter takes his invitation back → CANCEL_INVITE_OK|inviteeId to him, INVITE_EXPIRED|inviterId|CANCELLED
     * to the invitee. No invitation out to that player (already accepted, declined or expired) → ERROR|INVALID_STATE.
     */
    private void cancelInvite(Session inviter, String inviteeId) {
        Invitation invitation = outgoing.get(inviter.id());
        if (invitation == null || !invitation.invitee.id().equals(inviteeId)) {
            invalidState(inviter, MessageType.CANCEL_INVITE);
            return;
        }
        removeInvitation(invitation);
        inviter.send(Messages.cancelInviteOk(inviteeId));
        invitation.invitee.send(Messages.inviteExpired(inviter.id(), InviteExpired.CANCELLED));
    }

    /** D4 timer task: 30 s without answer → INVITE_EXPIRED|otherId|TIMEOUT to both. Ignored if it already ended. */
    private void inviteTimedOut(Invitation invitation) {
        if (outgoing.get(invitation.inviter.id()) != invitation) {
            return;
        }
        removeInvitation(invitation);
        invitation.inviter.send(Messages.inviteExpired(invitation.invitee.id(), InviteExpired.TIMEOUT));
        invitation.invitee.send(Messages.inviteExpired(invitation.inviter.id(), InviteExpired.TIMEOUT));
    }

    /**
     * D4 because this player starts a game, sends FIND_MATCH, logs out or loses the connection: every invitation he
     * sent or received ends, and each other player gets INVITE_EXPIRED|thisId|reason. This player gets nothing
     * (he caused it: MATCH_FOUND / FIND_MATCH_OK tell him, or he is gone).
     */
    private void endInvitations(Session player, InviteExpired reason) {
        if (player.id() == null) {
            return;
        }
        List<Invitation> all = new ArrayList<>(received(player).values());
        Invitation sent = outgoing.get(player.id());
        if (sent != null) {
            all.add(0, sent);
        }
        for (Invitation invitation : all) {
            removeInvitation(invitation);
            invitation.other(player).send(Messages.inviteExpired(player.id(), reason));
        }
    }

    /** The invitations the player has received, by inviter id (read-only view, may be empty). */
    private Map<String, Invitation> received(Session player) {
        Map<String, Invitation> map = player.id() == null ? null : incoming.get(player.id());
        return map == null ? Map.of() : map;
    }

    private void removeInvitation(Invitation invitation) {
        outgoing.remove(invitation.inviter.id(), invitation);
        Map<String, Invitation> map = incoming.get(invitation.invitee.id());
        if (map != null) {
            map.remove(invitation.inviter.id(), invitation);
            if (map.isEmpty()) {
                incoming.remove(invitation.invitee.id());
            }
        }
        if (invitation.timer != null) {
            invitation.timer.cancel();
        }
    }

    private static void invalidState(Session player, MessageType type) {
        player.send(Messages.error(ErrorCode.INVALID_STATE, type.name()));
    }

    // =========================== for tests (Lobby thread only) ===========================

    public int onlineCount() {
        return online.size();
    }

    public int queueSize() {
        return matchmaker.size();
    }

    public int roomCount() {
        return rooms.size();
    }

    /** Whether the player has an invitation out or has received one. */
    public boolean hasInvitation(String playerId) {
        return outgoing.containsKey(playerId) || incoming.containsKey(playerId);
    }

    /** How many invitations the player has received and not yet answered. */
    public int receivedCount(String playerId) {
        return incoming.getOrDefault(playerId, Map.of()).size();
    }
}
