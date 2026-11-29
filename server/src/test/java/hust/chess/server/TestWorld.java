package hust.chess.server;

import hust.chess.common.protocol.MessageCodec;
import hust.chess.common.protocol.ProtocolException;
import hust.chess.server.auth.InMemoryUserStore;
import hust.chess.server.dispatch.MessageDispatcher;
import hust.chess.server.friend.InMemoryFriendStore;
import hust.chess.server.lobby.Lobby;
import hust.chess.server.lobby.LobbyConfig;
import hust.chess.server.session.Session;
import hust.chess.server.session.SessionState;

/**
 * A whole server without sockets: dispatcher, Lobby running tasks immediately on the calling thread
 * (so everything is deterministic), fake clock, in-memory stores. Colours: the first player
 * (longer waiting / inviter) is white unless told otherwise.
 */
public final class TestWorld {

    public final InMemoryUserStore users = new InMemoryUserStore();
    public final InMemoryFriendStore friends = new InMemoryFriendStore();
    public final FakeScheduler clock = new FakeScheduler();
    public final Lobby lobby;
    public final MessageDispatcher dispatcher;

    public TestWorld() {
        this(LobbyConfig.standard(), true);
    }

    public TestWorld(LobbyConfig config, boolean firstPlaysWhite) {
        lobby = new Lobby(users, friends, config, clock, Runnable::run, () -> firstPlaysWhite);
        lobby.onTaskFailure(e -> {
            throw e; // a hidden bug (e.g. a malformed message) must fail the test
        });
        lobby.startTimers();
        dispatcher = new MessageDispatcher(lobby);
    }

    /** The players of the message-list examples. */
    public TestWorld withExampleAccounts() {
        users.add("alice", "secret1", "1001", 1200);
        users.add("bob", "secret2", "1002", 1450);
        users.add("carol", "secret3", "K7X2", 1500);
        users.add("dung", "secret4", "2001", 1480);
        return this;
    }

    public FakeSink connect() {
        FakeSink sink = new FakeSink();
        dispatcher.onConnected(sink);
        return sink;
    }

    /** Connects and logs in; the lines received so far are cleared. */
    public FakeSink login(String username, String password) {
        FakeSink sink = connect();
        send(sink, "LOGIN|" + username + "|" + password);
        if (!sink.lines().get(0).startsWith("LOGIN_OK")) {
            throw new AssertionError("login failed: " + sink.lines());
        }
        sink.clear();
        return sink;
    }

    /** One line from a client, exactly as the server would read it. */
    public void send(FakeSink from, String line) {
        try {
            dispatcher.onMessage(from, MessageCodec.parseRequest(line));
        } catch (ProtocolException e) {
            dispatcher.onProtocolError(from, e);
        }
    }

    public void disconnect(FakeSink sink) {
        dispatcher.onDisconnected(sink);
    }

    public Session session(FakeSink sink) {
        return dispatcher.sessionOf(sink).orElseThrow();
    }

    public SessionState state(FakeSink sink) {
        return session(sink).state();
    }

    public static void clearAll(FakeSink... sinks) {
        for (FakeSink sink : sinks) {
            sink.clear();
        }
    }
}
