package hust.chess.common.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.StringReader;
import org.junit.jupiter.api.Test;

class BoundedLineReaderTest {

    @Test
    void readsLinesWithBothLineEndings() throws IOException {
        BoundedLineReader reader = new BoundedLineReader(new StringReader("LOGOUT\nLEADERBOARD\r\n"), 100);
        assertEquals("LOGOUT", reader.readLine());
        assertEquals("LEADERBOARD", reader.readLine());
        assertNull(reader.readLine());
    }

    @Test
    void returnsLastLineWithoutNewline() throws IOException {
        BoundedLineReader reader = new BoundedLineReader(new StringReader("LOGOUT"), 100);
        assertEquals("LOGOUT", reader.readLine());
        assertNull(reader.readLine());
    }

    @Test
    void keepsEmptyLines() throws IOException {
        BoundedLineReader reader = new BoundedLineReader(new StringReader("\nLOGOUT\n"), 100);
        assertEquals("", reader.readLine());
        assertEquals("LOGOUT", reader.readLine());
    }

    @Test
    void skipsTooLongLineKeepsItsStartAndContinues() throws IOException {
        BoundedLineReader reader = new BoundedLineReader(new StringReader("MOVE|" + "x".repeat(50) + "\nLOGOUT\n"), 10);
        LineTooLongException e = assertThrows(LineTooLongException.class, reader::readLine);
        assertEquals("MOVE|xxxxx", e.prefix());
        assertEquals(55, e.length());
        assertEquals("LOGOUT", reader.readLine());
    }

    @Test
    void lineOfExactlyMaxLengthIsAccepted() throws IOException {
        BoundedLineReader reader = new BoundedLineReader(new StringReader("abcde\r\nabcdef\n"), 5);
        assertEquals("abcde", reader.readLine());
        assertThrows(LineTooLongException.class, reader::readLine);
    }
}
