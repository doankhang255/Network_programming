package hust.chess.server.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordHasherTest {

    private final PasswordHasher hasher = new PasswordHasher(PasswordHasher.MIN_ITERATIONS);

    @Test
    void rightPasswordVerifies() {
        assertTrue(hasher.verify("secret1", hasher.hash("secret1")));
    }

    @Test
    void wrongPasswordDoesNot() {
        String stored = hasher.hash("secret1");
        assertFalse(hasher.verify("secret2", stored));
        assertFalse(hasher.verify("Secret1", stored));
        assertFalse(hasher.verify("", stored));
    }

    @Test
    void samePasswordTwiceGivesDifferentHashes() { // random salt
        assertNotEquals(hasher.hash("123456"), hasher.hash("123456"));
    }

    @Test
    void storedFormKeepsTheIterationCount() {
        String stored = new PasswordHasher(2_000).hash("abcd");
        String[] parts = stored.split("\\$");
        assertEquals(4, parts.length);
        assertEquals("pbkdf2-sha256", parts[0]);
        assertEquals("2000", parts[1]);
    }

    @Test
    void oldHashStillVerifiesAfterTheIterationCountChanges() {
        String old = new PasswordHasher(1_000).hash("abcd");
        assertTrue(new PasswordHasher(5_000).verify("abcd", old));
    }

    @Test
    void neverStoresThePasswordItself() {
        assertFalse(hasher.hash("secret1").contains("secret1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "plain123456", "md5$1000$AAAA$AAAA",
            "pbkdf2-sha256$abc$AAAA$AAAA", "pbkdf2-sha256$1000$***$AAAA",
            "pbkdf2-sha256$1000$AAAAAAAAAAAAAAAAAAAAAA==$AAAA",          // hash too short
            "pbkdf2-sha256$10$AAAAAAAAAAAAAAAAAAAAAA==$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", // iterations below the minimum
            "pbkdf2-sha256$1000$$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="})               // empty salt
    void malformedStoredValueIsRejectedNotThrown(String stored) {
        assertFalse(hasher.verify("x", stored));
    }

    @Test
    void nullsAreRejected() {
        assertFalse(hasher.verify(null, hasher.hash("a1b2")));
        assertFalse(hasher.verify("a1b2", null));
    }

    @Test
    void tooFewIterationsIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new PasswordHasher(999));
    }

    @Test
    void nonAsciiPassword() {
        assertTrue(hasher.verify("mật_khẩu", hasher.hash("mật_khẩu")));
        assertFalse(hasher.verify("mat_khau", hasher.hash("mật_khẩu")));
    }
}
