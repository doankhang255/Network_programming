package hust.chess.server.auth;

import hust.chess.common.protocol.Protocol;
import java.security.SecureRandom;
import java.util.Random;

/**
 * Makes player ids for REGISTER (A1): 4 random characters [A-Z0-9]. The store checks that an id is free
 * and asks for another one if not, so the generator itself does not need to remember anything.
 */
@FunctionalInterface
public interface IdGenerator {

    String next();

    /** Random ids (the real server). */
    static IdGenerator random() {
        Random random = new SecureRandom();
        return () -> {
            StringBuilder id = new StringBuilder(4);
            for (int i = 0; i < 4; i++) {
                id.append(Protocol.ID_ALPHABET.charAt(random.nextInt(Protocol.ID_ALPHABET.length())));
            }
            return id.toString();
        };
    }

    /** Ids from a fixed list, then random ones (tests: the ids of the examples, 1001, 1002, ...). */
    static IdGenerator of(String... ids) {
        IdGenerator fallback = random();
        int[] next = {0};
        return () -> {
            synchronized (next) {
                return next[0] < ids.length ? Protocol.normalizeId(ids[next[0]++]) : fallback.next();
            }
        };
    }
}
