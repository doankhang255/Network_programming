package hust.chess.server.game;

import hust.chess.common.protocol.Values.EndReason;
import hust.chess.common.protocol.Values.GameMode;
import hust.chess.common.protocol.Values.GameResult;

/**
 * One finished game, as saved in the table {@code games} (F2). Times in epoch milliseconds.
 *
 * @param whiteChange       ratingChange of white (0 unless RANKED); black's is {@code blackChange}
 * @param whiteRatingAfter  white's rating after the game (saved only for RANKED)
 * @param startedAt         when MATCH_FOUND was sent
 * @param endedAt           when GAME_OVER was sent
 */
public record GameRecord(String room, String whiteId, String blackId, GameMode mode, GameResult result,
                         EndReason reason, int whiteChange, int blackChange,
                         int whiteRatingAfter, int blackRatingAfter, long startedAt, long endedAt) {

    public boolean ranked() {
        return mode == GameMode.RANKED;
    }
}
