package hust.chess.common.protocol;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Constants and field rules shared by client and server.
 * Source: "Message list – Online Chess" (bản đầy đủ và bản ngắn), 28/11/2026. See PROTOCOL.md.
 */
public final class Protocol {

    public static final int DEFAULT_PORT = 5000;

    /** Separates the type and the fields of a message, and the elements of a list. */
    public static final char SEPARATOR = '|';

    /** Separates the values inside one list element, e.g. {@code 1002:bob:1450:IDLE}. */
    public static final char ELEMENT_SEPARATOR = ':';

    public static final Charset CHARSET = StandardCharsets.UTF_8;

    /**
     * Longest line a client may send, without the newline. Longer lines get ERROR|BAD_FORMAT.
     * Lines sent by the server are not limited to this (decided 29/11): see {@link #MAX_CLIENT_READ_LENGTH}.
     */
    public static final int MAX_LINE_LENGTH = 1024;

    /**
     * Longest line the client accepts from the server. Larger than {@link #MAX_LINE_LENGTH} because
     * an ONLINE_LIST with many players online can go past 1024 characters.
     */
    public static final int MAX_CLIENT_READ_LENGTH = 64 * 1024;

    public static final int INITIAL_RATING = 1200;
    public static final int LEADERBOARD_SIZE = 20;
    public static final int INVITE_TIMEOUT_SECONDS = 30;
    public static final int MATCH_TIMEOUT_SECONDS = 60;
    public static final int MAX_DRAW_OFFERS_PER_GAME = 3;
    /** C2 {@code clock}: seconds each side has, no increment. */
    public static final int CLOCK_SECONDS = 600;
    /** C2/F2: white must make the first move within this many seconds of MATCH_FOUND, or the game is ABORTED. */
    public static final int FIRST_MOVE_SECONDS = 30;

    public static final Pattern USERNAME_PATTERN = Pattern.compile("[A-Za-z0-9_]{3,16}");

    /** Player id as typed: 4 letters or digits, any case. The canonical form is upper case. */
    public static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9]{4}");

    /** Characters of an id the server generates (A1): upper-case letters and digits. */
    public static final String ID_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    public static final int PASSWORD_MIN_LENGTH = 4;
    public static final int PASSWORD_MAX_LENGTH = 32;
    /** Characters a password must not contain: only the field separator (A1 "không chứa |"). */
    public static final String PASSWORD_FORBIDDEN = "|";

    private Protocol() {
    }

    public static boolean isValidUsername(String username) {
        return username != null && USERNAME_PATTERN.matcher(username).matches();
    }

    public static boolean isValidPassword(String password) {
        if (password == null || password.length() < PASSWORD_MIN_LENGTH || password.length() > PASSWORD_MAX_LENGTH) {
            return false;
        }
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (PASSWORD_FORBIDDEN.indexOf(c) >= 0 || Character.isISOControl(c)) {
                return false;
            }
        }
        return true;
    }

    public static boolean isValidId(String id) {
        return id != null && ID_PATTERN.matcher(id).matches();
    }

    /** Usernames are not case-sensitive (Alice = alice): the key used to compare them. */
    public static String usernameKey(String username) {
        return username.toLowerCase(Locale.ROOT);
    }

    /** Ids are not case-sensitive: {@code k7x2} and {@code K7X2} are the same player. */
    public static String normalizeId(String id) {
        return id.toUpperCase(Locale.ROOT);
    }

    /** Game room id: {@code <white id>-<black id>}, e.g. {@code 1001-1002}. */
    public static String roomId(String whiteId, String blackId) {
        return normalizeId(whiteId) + "-" + normalizeId(blackId);
    }
}
