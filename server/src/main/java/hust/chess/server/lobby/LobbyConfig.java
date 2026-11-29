package hust.chess.server.lobby;

import hust.chess.common.protocol.Protocol;
import java.time.Duration;

/**
 * Timings of the Lobby. {@link #standard()} is the spec; shorter values are only for tests and demos.
 *
 * @param scanInterval  how often the matchmaking queue is scanned (spec: 5 s), besides every FIND_MATCH
 * @param widenStep     RANKED range grows by 50 for every full step of waiting (spec: 10 s)
 * @param matchTimeout  MATCH_TIMEOUT after this long in the queue (spec: 60 s)
 * @param inviteTimeout INVITE_EXPIRED after this long without an answer (spec: 30 s)
 */
public record LobbyConfig(Duration scanInterval, Duration widenStep, Duration matchTimeout, Duration inviteTimeout) {

    /** RANKED: start range (rating points). */
    public static final int BASE_RANGE = 100;
    /** RANKED: added to the range for every {@code widenStep} of waiting. */
    public static final int RANGE_STEP = 50;

    public LobbyConfig {
        for (Duration d : new Duration[] {scanInterval, widenStep, matchTimeout, inviteTimeout}) {
            if (d.isZero() || d.isNegative()) {
                throw new IllegalArgumentException("durations must be positive");
            }
        }
    }

    public static LobbyConfig standard() {
        return new LobbyConfig(Duration.ofSeconds(5), Duration.ofSeconds(10),
                Duration.ofSeconds(Protocol.MATCH_TIMEOUT_SECONDS), Duration.ofSeconds(Protocol.INVITE_TIMEOUT_SECONDS));
    }

    /** RANKED range after waiting {@code waitedMillis}: 100 + 50 × floor(waited / widenStep). */
    public int rankedRange(long waitedMillis) {
        return BASE_RANGE + RANGE_STEP * (int) (Math.max(0, waitedMillis) / widenStep.toMillis());
    }
}
