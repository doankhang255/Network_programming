package hust.chess.server.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SchemaTest {

    @Test
    void splitsOnSemicolonAtLineEndAndDropsComments() {
        List<String> s = Schema.statements("-- c1\nCREATE TABLE a (\n  x INT -- note\n);\n\n-- c2\nCREATE TABLE b (y INT);\n");
        assertEquals(2, s.size());
        assertTrue(s.get(0).startsWith("CREATE TABLE a ("));
        assertTrue(s.get(0).endsWith(")"));
        assertEquals("CREATE TABLE b (y INT)", s.get(1));
    }

    @Test
    void lastStatementWithoutSemicolonIsKept() {
        assertEquals(List.of("SELECT 1"), Schema.statements("SELECT 1"));
    }
}
