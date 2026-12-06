package hust.chess.server.lobby;

import hust.chess.common.protocol.Protocol;
import java.time.Duration;

/**
 * Timings of the Lobby and of the games. {@link #standard()} is the spec; shorter values are only for tests and demos.
 *
 * @param scanInterval     how often the matchmaking queue is scanned (spec: 5 s), besides every FIND_MATCH
 * @param widenStep        RANKED range grows by 50 for every full step of waiting (spec: 10 s)
 * @param matchTimeout     MATCH_TIMEOUT after this long in the queue (spec: 60 s)
 * @param inviteTimeout    INVITE_EXPIRED after this long without an answer (spec: 30 s)
 * @param clock            time of each side in a game, no increment (spec: 10 min); sent as {@code clock} in MATCH_FOUND
 * @param firstMoveTimeout white must make the first move within this time after MATCH_FOUND, or the game is ABORTED (spec: 30 s)
 */
public record LobbyConfig(Duration scanInterval, Duration widenStep, Duration matchTimeout, Duration inviteTimeout,
                          Duration clock, Duration firstMoveTimeout) {

    /** RANKED: start range (rating points). */
    public static final int BASE_RANGE = 100;
    /** RANKED: added to the range for every {@code widenStep} of waiting. */
    public static final int RANGE_STEP = 50;

    public LobbyConfig {
        for (Duration d : new Duration[] {scanInterval, widenStep, matchTimeout, inviteTimeout, clock, firstMoveTimeout}) {
            if (d.isZero() || d.isNegative()) {
                throw new IllegalArgumentException("durations must be positive");
            }
        }
        if (clock.toMillis() % 1000 != 0) {
            throw new IllegalArgumentException("the clock is sent in whole seconds");
        }
    }

    /** The lobby timings with the standard game clock (10 min) and first-move limit (30 s). */
    public LobbyConfig(Duration scanInterval, Duration widenStep, Duration matchTimeout, Duration inviteTimeout) {
        this(scanInterval, widenStep, matchTimeout, inviteTimeout,
                Duration.ofSeconds(Protocol.CLOCK_SECONDS), Duration.ofSeconds(Protocol.FIRST_MOVE_SECONDS));
    }

    public static LobbyConfig standard() {
        return new LobbyConfig(Duration.ofSeconds(5), Duration.ofSeconds(10),
                Duration.ofSeconds(Protocol.MATCH_TIMEOUT_SECONDS), Duration.ofSeconds(Protocol.INVITE_TIMEOUT_SECONDS));
    }

    /** The same timings with another game clock and first-move limit. */
    public LobbyConfig withGameTimes(Duration newClock, Duration newFirstMoveTimeout) {
        return new LobbyConfig(scanInterval, widenStep, matchTimeout, inviteTimeout, newClock, newFirstMoveTimeout);
    }

    /** {@code clock} field of MATCH_FOUND. */
    public int clockSeconds() {
        return (int) clock.toSeconds();
    }

    /** RANKED range after waiting {@code waitedMillis}: 100 + 50 × floor(waited / widenStep). */
    public int rankedRange(long waitedMillis) {
        return BASE_RANGE + RANGE_STEP * (int) (Math.max(0, waitedMillis) / widenStep.toMillis());
    }
}
