package hust.chess.common.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.common.protocol.LineTooLongException;
import hust.chess.common.protocol.Protocol;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

/** Connection prints every line verbatim: just before sending, just after receiving. */
class ConnectionTest {

    /** Records log calls, in order. */
    private static final class RecordingLog implements MessageLog {
        final List<String> entries = new CopyOnWriteArrayList<>();

        @Override
        public void sent(String peer, String line) {
            entries.add(peer + " SEND " + line);
        }

        @Override
        public void received(String peer, String line) {
            entries.add(peer + " RECV " + line);
        }
    }

    private static Connection connection(String input, OutputStream output, MessageLog log) {
        return new Connection(new ByteArrayInputStream(input.getBytes(Protocol.CHARSET)), output, () -> { },
                Protocol.MAX_LINE_LENGTH, log, "server");
    }

    @Test
    void sentLineIsPrintedBeforeItIsWritten() throws IOException {
        RecordingLog log = new RecordingLog();
        List<String> logAtFirstWrite = new CopyOnWriteArrayList<>();
        ByteArrayOutputStream wire = new ByteArrayOutputStream();
        OutputStream spy = new OutputStream() {
            @Override
            public void write(int b) {
                write(new byte[] {(byte) b}, 0, 1);
            }

            @Override
            public void write(byte[] b, int off, int len) {
                if (logAtFirstWrite.isEmpty()) {
                    logAtFirstWrite.addAll(log.entries);
                }
                wire.write(b, off, len);
            }
        };
        Connection connection = connection("", spy, log);

        connection.writeLine("LOGIN|alice|secret1");

        assertEquals(List.of("server SEND LOGIN|alice|secret1"), logAtFirstWrite, "logged before the first byte left");
        assertEquals("LOGIN|alice|secret1\n", wire.toString(Protocol.CHARSET));
    }

    @Test
    void receivedLineIsPrintedVerbatimRightAfterReading() throws IOException {
        RecordingLog log = new RecordingLog();
        Connection connection = connection("REGISTER|alice|secret1|1001\r\nLOGIN|alice|secret1\n", OutputStream.nullOutputStream(), log);

        assertEquals("REGISTER|alice|secret1|1001", connection.readLine());
        assertEquals(List.of("server RECV REGISTER|alice|secret1|1001"), log.entries, "printed before readLine returned");
        assertEquals("LOGIN|alice|secret1", connection.readLine());
        assertNull(connection.readLine());
        assertEquals(2, log.entries.size(), "end of stream is not printed");
    }

    @Test
    void sendAndReceiveAreLoggedInTheOrderTheyHappen() throws IOException {
        RecordingLog log = new RecordingLog();
        Connection connection = connection("LOGIN_OK|1200|1001\nONLINE_LIST|1|0\n", OutputStream.nullOutputStream(), log);
        connection.writeLine("LOGIN|alice|secret1");
        connection.readLine();
        connection.readLine();
        assertEquals(List.of(
                "server SEND LOGIN|alice|secret1",
                "server RECV LOGIN_OK|1200|1001",
                "server RECV ONLINE_LIST|1|0"), log.entries);
    }

    @Test
    void emptyLineIsPrintedToo() throws IOException {
        RecordingLog log = new RecordingLog();
        Connection connection = connection("\nLOGOUT\n", OutputStream.nullOutputStream(), log);
        assertEquals("", connection.readLine());
        assertEquals(List.of("server RECV "), log.entries);
    }

    @Test
    void tooLongLineIsPrintedWithANoteAndReadingContinues() throws IOException {
        RecordingLog log = new RecordingLog();
        String longLine = "MOVE|" + "x".repeat(Protocol.MAX_LINE_LENGTH);
        Connection connection = connection(longLine + "\nLOGOUT\n", OutputStream.nullOutputStream(), log);

        LineTooLongException e = assertThrows(LineTooLongException.class, connection::readLine);
        assertEquals(longLine.substring(0, Protocol.MAX_LINE_LENGTH), e.prefix());
        assertTrue(log.entries.get(0).startsWith("server RECV MOVE|xxx"));
        assertTrue(log.entries.get(0).endsWith("[1029 characters, the rest was dropped]"));
        assertEquals("LOGOUT", connection.readLine());
    }

    @Test
    void lineBreakInsideALineIsRefused() {
        Connection connection = connection("", OutputStream.nullOutputStream(), MessageLog.none());
        assertThrows(IllegalArgumentException.class, () -> connection.writeLine("LOGOUT\nLOGIN|a|b"));
    }

    @Test
    void peerNameCanChangeAfterLogin() throws IOException {
        RecordingLog log = new RecordingLog();
        Connection connection = connection("", OutputStream.nullOutputStream(), log);
        connection.setPeer("client-3 1001/alice");
        connection.writeLine("LOGIN_OK|1200|1001");
        assertEquals(List.of("client-3 1001/alice SEND LOGIN_OK|1200|1001"), log.entries);
    }

    @Test
    void consoleFormatKeepsTheMessageVerbatim() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        MessageLog log = MessageLog.to(new PrintStream(bytes, true, Protocol.CHARSET));
        log.sent("client-3", "LOGIN_OK|1200|1001");
        log.received("client-3", "LOGIN|alice|secret1");
        String[] lines = bytes.toString(Protocol.CHARSET).split("\\R");
        assertTrue(lines[0].matches("\\d\\d:\\d\\d:\\d\\d\\.\\d{3} SEND to   \\[client-3] LOGIN_OK\\|1200\\|1001"), lines[0]);
        assertTrue(lines[1].endsWith("RECV from [client-3] LOGIN|alice|secret1"), lines[1]);
    }
}
