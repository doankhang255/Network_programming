package hust.chess.common.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class MessageCodecTest {

    // ---------------- round trip ----------------

    @ParameterizedTest
    @FieldSource("hust.chess.common.protocol.Examples#CLIENT")
    void clientExampleRoundTrips(String line) throws ProtocolException {
        Message message = MessageCodec.parseRequest(line);
        assertEquals(line, message.toLine());
        assertEquals(line, MessageCodec.encodeRequest(message));
    }

    @ParameterizedTest
    @FieldSource("hust.chess.common.protocol.Examples#SERVER")
    void serverExampleRoundTrips(String line) throws ProtocolException {
        Message message = MessageCodec.parseServerMessage(line);
        assertEquals(line, message.toLine());
        assertEquals(line, MessageCodec.encodeServerMessage(message));
    }

    @Test
    void examplesCoverEveryTypeInEveryDirection() throws ProtocolException {
        Set<MessageType> requests = EnumSet.noneOf(MessageType.class);
        for (String line : Examples.CLIENT) {
            requests.add(MessageCodec.parseRequest(line).type());
        }
        Set<MessageType> serverMessages = EnumSet.noneOf(MessageType.class);
        for (String line : Examples.SERVER) {
            serverMessages.add(MessageCodec.parseServerMessage(line).type());
        }
        for (MessageType type : MessageType.values()) {
            if (type.isRequest()) {
                assertTrue(requests.contains(type), "no client example for " + type);
            }
            if (type.isSentByServer()) {
                assertTrue(serverMessages.contains(type), "no server example for " + type);
            }
        }
    }

    // ---------------- G1 examples ----------------

    @Test
    void missingFieldIsBadFormatWithType() {
        assertError("REGISTER|alice", ErrorCode.BAD_FORMAT, "REGISTER");
    }

    @Test
    void unknownTypeIsEchoed() {
        assertError("HELLO", ErrorCode.BAD_FORMAT, "HELLO");
        assertError("HELLO|x|y", ErrorCode.BAD_FORMAT, "HELLO");
    }

    @Test
    void badMoveIsBadFormat() {
        assertError("MOVE|1001-1002|z9", ErrorCode.BAD_FORMAT, "MOVE");
        assertError("MOVE|1001-1002|e2e9", ErrorCode.BAD_FORMAT, "MOVE");
        assertError("MOVE|1001-1002|e7e8k", ErrorCode.BAD_FORMAT, "MOVE");
        assertError("MOVE|1001-1002|E2E4", ErrorCode.BAD_FORMAT, "MOVE");
    }

    @Test
    void emptyLineHasEmptyType() {
        assertError("", ErrorCode.BAD_FORMAT, "");
        assertError("\r", ErrorCode.BAD_FORMAT, "");
    }

    // ---------------- field count ----------------

    static Stream<Arguments> wrongFieldCounts() {
        List<Arguments> cases = new ArrayList<>();
        for (MessageType type : MessageType.values()) {
            type.signature(Direction.CLIENT_TO_SERVER).ifPresent(signature -> {
                int n = signature.fixedCount();
                cases.add(Arguments.of(type, lineWithFields(type, n + 1)));
                if (n > 0) {
                    cases.add(Arguments.of(type, lineWithFields(type, n - 1)));
                }
            });
        }
        return cases.stream();
    }

    private static String lineWithFields(MessageType type, int count) {
        StringBuilder line = new StringBuilder(type.name());
        for (int i = 0; i < count; i++) {
            line.append("|1001");
        }
        return line.toString();
    }

    @ParameterizedTest
    @MethodSource("wrongFieldCounts")
    void everyRequestRejectsWrongFieldCount(MessageType type, String line) {
        assertError(line, ErrorCode.BAD_FORMAT, type.name());
    }

    @Test
    void separatorInsideAFieldBecomesAnExtraField() {
        assertError("ADD_FRIEND|10|02", ErrorCode.BAD_FORMAT, "ADD_FRIEND");
        assertError("LOGIN|alice|sec|ret", ErrorCode.BAD_FORMAT, "LOGIN");
    }

    @Test
    void encodeRefusesSeparatorOrLineBreakInsideAField() {
        assertThrows(IllegalArgumentException.class, () -> MessageCodec.encodeRequest(Messages.login("alice", "a|b")));
        assertThrows(IllegalArgumentException.class, () -> MessageCodec.encodeRequest(Messages.login("alice", "a\nb")));
        assertThrows(IllegalArgumentException.class, () -> MessageCodec.encodeServerMessage(Messages.addFriendOk("1002", "b|ob")));
    }

    // ---------------- line length and line endings ----------------

    @Test
    void lineOf1024CharactersIsAcceptedAnd1025IsNot() throws ProtocolException {
        String prefix = "LOGIN|alice|";
        String ok = prefix + "x".repeat(Protocol.MAX_LINE_LENGTH - prefix.length());
        assertEquals(1024, ok.length());
        assertEquals(MessageType.LOGIN, MessageCodec.parseRequest(ok).type());
        assertError(ok + "x", ErrorCode.BAD_FORMAT, "LOGIN");
    }

    @Test
    void encodeRefusesARequestLongerThan1024() {
        assertThrows(IllegalArgumentException.class,
                () -> MessageCodec.encodeRequest(Messages.login("alice", "x".repeat(1100))));
    }

    @Test
    void trailingCarriageReturnIsIgnored() throws ProtocolException {
        Message m = MessageCodec.parseRequest("LOGIN|alice|secret1\r");
        assertEquals("secret1", m.field(1));
    }

    @Test
    void controlCharactersInsideAFieldAreRejected() {
        assertError("LOGIN|al\rice|secret1", ErrorCode.BAD_FORMAT, "LOGIN");
        assertError("LOGIN|alice|sec\tret", ErrorCode.BAD_FORMAT, "LOGIN");
    }

    // ---------------- type and direction ----------------

    @Test
    void typesAreCaseSensitiveAndEchoedAsSent() {
        assertError("login|alice|secret1", ErrorCode.BAD_FORMAT, "login");
    }

    @Test
    void serverMessageSentByClientIsBadFormat() {
        assertError("LOGIN_OK|1200|1001", ErrorCode.BAD_FORMAT, "LOGIN_OK");
        assertError("ONLINE_LIST|0", ErrorCode.BAD_FORMAT, "ONLINE_LIST");
    }

    @Test
    void clientMessageSentByServerIsBadFormat() {
        ProtocolException e = assertThrows(ProtocolException.class,
                () -> MessageCodec.parseServerMessage("MOVE|1001-1002|e2e4"));
        assertEquals("MOVE", e.type());
    }

    @Test
    void leaderboardIsARequestWithoutFieldsAndAnAnswerWithFields() throws ProtocolException {
        assertEquals(List.of(), MessageCodec.parseRequest("LEADERBOARD").fields());
        assertError("LEADERBOARD|1|0", ErrorCode.BAD_FORMAT, "LEADERBOARD");
        assertEquals(2, MessageCodec.parseServerMessage("LEADERBOARD|1|0").fields().size());
        assertThrows(ProtocolException.class, () -> MessageCodec.parseServerMessage("LEADERBOARD"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"HELLO", "LOGIN|a|b", "x|y", "A_B9"})
    void typeOfIsThePartBeforeTheFirstBar(String line) {
        assertEquals(line.split("\\|")[0], MessageCodec.typeOf(line));
    }

    @Test
    void typeOfHidesGarbage() {
        assertEquals("", MessageCodec.typeOf(""));
        assertEquals("", MessageCodec.typeOf("hello world|x"));
        assertEquals("", MessageCodec.typeOf("x".repeat(33)));
        assertEquals("LOGIN", MessageCodec.typeOf("LOGIN\r"));
    }

    // ---------------- field rules ----------------

    @Test
    void idsAndRoomsAreNotCaseSensitive() throws ProtocolException {
        assertEquals("K7X2", MessageCodec.parseRequest("ADD_FRIEND|k7x2").field(0));
        assertEquals("1001-K7X2", MessageCodec.parseRequest("MOVE|1001-k7x2|e2e4").field(0));
        assertEquals("ADD_FRIEND|K7X2", MessageCodec.encodeRequest(Messages.addFriend("k7x2")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADD_FRIEND|99", "ADD_FRIEND|bob", "ADD_FRIEND|10012", "ADD_FRIEND|10-1", "ADD_FRIEND|"})
    void idMustBeFourLettersOrDigits(String line) {
        assertError(line, ErrorCode.BAD_FORMAT, "ADD_FRIEND");
    }

    @ParameterizedTest
    @ValueSource(strings = {"RESIGN|12", "RESIGN|1001", "RESIGN|1001-1001", "RESIGN|1001_1002", "RESIGN|1001-1002-1003"})
    void roomMustBeTwoDifferentIds(String line) {
        assertError(line, ErrorCode.BAD_FORMAT, "RESIGN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"FIND_MATCH|SKILL", "FIND_MATCH|random", "FIND_MATCH|INVITE", "FIND_MATCH|"})
    void findMatchModeIsRandomOrRanked(String line) {
        assertError(line, ErrorCode.BAD_FORMAT, "FIND_MATCH");
    }

    @Test
    void registerAndLoginFieldsAreLeftToTheHandler() throws ProtocolException {
        assertEquals(List.of("a", ""), MessageCodec.parseRequest("REGISTER|a|").fields());
        assertEquals(List.of("", ""), MessageCodec.parseRequest("LOGIN||").fields());
    }

    @Test
    void registerHasNoIdAnyMore() { // test guide A4: the player does not choose an id
        assertError("REGISTER|alice|secret1|1009", ErrorCode.BAD_FORMAT, "REGISTER");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ONLINE_LIST|3|1002:bob:1450:IDLE:Y|K7X2:carol:1500:PLAYING:N",
            "ONLINE_LIST|1|1002:bob:1450:IDLE:Y|K7X2:carol:1500:PLAYING:N",
            "ONLINE_LIST|1|1002:bob:1450:AWAY:N",
            "ONLINE_LIST|1|1002:bob:1450:IDLE",
            "ONLINE_LIST|1|1002:bob:IDLE:N",
            "ONLINE_LIST|1|1002:bob:1450:IDLE:x",
            "ONLINE_LIST|1|1002:bob:1450:IDLE:y",
            "ONLINE_LIST|12|0",
            "ONLINE_LIST",
            "ONLINE_LIST|x"})
    void onlineListCountAndElementsAreChecked(String line) {
        assertThrows(ProtocolException.class, () -> MessageCodec.parseServerMessage(line));
    }

    @Test
    void leaderboardHasAtMost20Rows() {
        StringBuilder line = new StringBuilder("LEADERBOARD|1|21");
        for (int i = 1; i <= 21; i++) {
            line.append('|').append(i).append(":").append(String.format("%04d", i)).append(":p").append(i).append("x:1500");
        }
        assertThrows(ProtocolException.class, () -> MessageCodec.parseServerMessage(line.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "GAME_OVER|1001-1002|DRAW|RESIGN|0",
            "GAME_OVER|1001-1002|WHITE_WIN|AGREED|0",
            "GAME_OVER|1001-1002|WHITE_WIN|RESIGN|12",
            "GAME_OVER|1001-1002|WHITE_WIN|RESIGN|+0",
            "GAME_OVER|1001-1002|WIN|RESIGN|0",
            "GAME_OVER|1001-1002|ABORTED|RESIGN|0",
            "GAME_OVER|1001-1002|WHITE_WIN|NO_FIRST_MOVE|0",
            "GAME_OVER|1001-1002|DRAW|TIMEOUT|0",
            "GAME_OVER|1001-1002|ABORTED|NO_FIRST_MOVE|+5"})
    void gameOverResultReasonAndSignAreChecked(String line) {
        assertThrows(ProtocolException.class, () -> MessageCodec.parseServerMessage(line));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|b|600000|600000",
            "MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P4/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK|600000|600000",
            "MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK|600000|600000",
            "MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR x KQkq - 0 1|BLACK|600000|600000",
            "MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b  - 0 1|BLACK|600000|600000",
            "MOVED|1001-1002|e2e4|startpos|BLACK|600000|600000",
            "MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK",
            "MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK|-1|600000",
            "MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK|600000|1.5"})
    void movedChecksBoardAndTurn(String line) {
        assertThrows(ProtocolException.class, () -> MessageCodec.parseServerMessage(line));
    }

    @Test
    void errorTypeMayBeEmptyButNotGarbage() throws ProtocolException {
        assertEquals("", MessageCodec.parseServerMessage("ERROR|BAD_FORMAT|").field(1));
        assertThrows(ProtocolException.class, () -> MessageCodec.parseServerMessage("ERROR|NOT_IMPLEMENTED|MOVE"));
        assertThrows(ProtocolException.class, () -> MessageCodec.parseServerMessage("ERROR|BAD_FORMAT|a b"));
    }

    @Test
    void toErrorMessageBuildsTheG1Line() {
        ProtocolException e = assertThrows(ProtocolException.class, () -> MessageCodec.parseRequest("REGISTER|alice"));
        assertEquals("ERROR|BAD_FORMAT|REGISTER", MessageCodec.encodeServerMessage(e.toErrorMessage()));
    }

    private static void assertError(String line, ErrorCode code, String type) {
        ProtocolException e = assertThrows(ProtocolException.class, () -> MessageCodec.parseRequest(line), line);
        assertEquals(code, e.code(), line);
        assertEquals(type, e.type(), line);
    }
}
