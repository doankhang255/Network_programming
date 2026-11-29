package hust.chess.server.dispatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.server.FakeSink;
import hust.chess.server.TestWorld;
import hust.chess.server.session.SessionState;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Parse errors, state errors and account messages through the dispatcher. */
class MessageDispatcherTest {

    private TestWorld world;
    private FakeSink client;

    @BeforeEach
    void setUp() {
        world = new TestWorld().withExampleAccounts();
        client = world.connect();
    }

    @Test
    void registerThenLoginLikeThePdfSession() {
        world.send(client, "REGISTER|eve|secret5|1002");
        assertEquals("REGISTER_FAIL|ID_TAKEN", client.last());
        world.send(client, "REGISTER|eve|secret5|3001");
        assertEquals("REGISTER_OK", client.last());
        assertEquals(SessionState.CONNECTED, world.state(client), "must still LOGIN after REGISTER");

        world.send(client, "LOGIN|eve|secret5");
        assertEquals(List.of("REGISTER_FAIL|ID_TAKEN", "REGISTER_OK", "LOGIN_OK|1200|3001", "ONLINE_LIST|1|0"), client.lines());
        assertEquals(SessionState.IDLE, world.state(client));
        assertEquals("3001/eve", client.identity());
    }

    @Test
    void registerChecksEveryRule() {
        world.send(client, "REGISTER|al|pass1|1001");
        assertEquals("REGISTER_FAIL|INVALID_USERNAME", client.last());
        world.send(client, "REGISTER|eve|abc|3001");
        assertEquals("REGISTER_FAIL|INVALID_PASSWORD", client.last());
        world.send(client, "REGISTER|eve|ab:cd|3001");
        assertEquals("REGISTER_FAIL|INVALID_PASSWORD", client.last());
        world.send(client, "REGISTER|eve|" + "x".repeat(33) + "|3001");
        assertEquals("REGISTER_FAIL|INVALID_PASSWORD", client.last());
        world.send(client, "REGISTER|eve|secret5|30_1");
        assertEquals("REGISTER_FAIL|INVALID_ID", client.last());
        world.send(client, "REGISTER|bob|secret5|3001");
        assertEquals("REGISTER_FAIL|USERNAME_TAKEN", client.last());
        world.send(client, "REGISTER|eve|secret5|k7x2");
        assertEquals("REGISTER_FAIL|ID_TAKEN", client.last(), "ids are not case-sensitive");
    }

    @Test
    void wrongPasswordKeepsTheConnectionUsable() {
        world.send(client, "LOGIN|bob|wrong");
        assertEquals("LOGIN_FAIL|WRONG_CREDENTIALS", client.last());
        assertEquals(SessionState.CONNECTED, world.state(client));
        world.send(client, "LOGIN|bob|secret2");
        assertEquals("LOGIN_OK|1450|1002", client.lines().get(1));
    }

    @Test
    void secondLoginOfTheSameAccountIsRefusedAndTheFirstStays() {
        world.send(client, "LOGIN|bob|secret2");
        FakeSink other = world.connect();
        world.send(other, "LOGIN|bob|secret2");
        assertEquals(List.of("LOGIN_FAIL|ALREADY_ONLINE"), other.lines());
        assertFalse(client.isClosed(), "the first connection is not kicked");
        assertEquals(SessionState.IDLE, world.state(client));
        assertEquals(SessionState.CONNECTED, world.state(other));
    }

    @Test
    void secondLoginOnTheSameConnectionIsInvalidState() {
        world.send(client, "LOGIN|bob|secret2");
        world.send(client, "LOGIN|bob|secret2");
        assertEquals("ERROR|INVALID_STATE|LOGIN", client.last());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADD_FRIEND|1002", "LEADERBOARD", "FIND_MATCH|RANDOM", "CANCEL_MATCH", "INVITE|1002",
            "ACCEPT_INVITE|1002", "DECLINE_INVITE|1002", "LOGOUT", "MOVE|1001-1002|e2e4", "OFFER_DRAW|1001-1002",
            "ACCEPT_DRAW|1001-1002", "DECLINE_DRAW|1001-1002", "RESIGN|1001-1002"})
    void everythingButRegisterAndLoginIsInvalidBeforeLogin(String line) {
        world.send(client, line);
        assertEquals("ERROR|INVALID_STATE|" + line.split("\\|")[0], client.last());
        assertEquals(SessionState.CONNECTED, world.state(client), "an error never changes the state");
    }

    @Test
    void gameMessagesWhileIdleAreInvalidState() {
        world.send(client, "LOGIN|bob|secret2");
        world.send(client, "MOVE|1001-1002|e2e4");
        assertEquals("ERROR|INVALID_STATE|MOVE", client.last());
        world.send(client, "RESIGN|1001-1002");
        assertEquals("ERROR|INVALID_STATE|RESIGN", client.last());
        world.send(client, "CANCEL_MATCH");
        assertEquals("ERROR|INVALID_STATE|CANCEL_MATCH", client.last());
    }

    @Test
    void badLinesGetBadFormatWithTheirTypeBeforeAnyStateCheck() {
        world.send(client, "REGISTER|alice");
        assertEquals("ERROR|BAD_FORMAT|REGISTER", client.last());
        world.send(client, "HELLO");
        assertEquals("ERROR|BAD_FORMAT|HELLO", client.last());
        world.send(client, "");
        assertEquals("ERROR|BAD_FORMAT|", client.last());
        world.send(client, "MOVE|1001-1002|z9");
        assertEquals("ERROR|BAD_FORMAT|MOVE", client.last());
        assertEquals(SessionState.CONNECTED, world.state(client));
    }

    @Test
    void logoutWhilePlayingIsRefused() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        world.send(alice, "FIND_MATCH|RANDOM");
        world.send(bob, "FIND_MATCH|RANDOM");
        world.send(alice, "LOGOUT");
        assertEquals("ERROR|INVALID_STATE|LOGOUT", alice.last(), "must RESIGN before LOGOUT");
        assertFalse(alice.isClosed());
    }

    @Test
    void logoutWhileSearchingIsAllowed() {
        FakeSink alice = world.login("alice", "secret1");
        world.send(alice, "FIND_MATCH|RANKED");
        world.send(alice, "LOGOUT");
        assertTrue(alice.isClosed());
        assertEquals(0, world.lobby.queueSize());
    }
}
