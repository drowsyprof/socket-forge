package socketforge.records;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * A game's id in messages, such as `20261125-143012-0003`: when the server started, and the game's
 * number since then. Sorted as text, ids are in the order the games started, across restarts too.
 */
public final class GameId {
    private static final String SERVER = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));

    private GameId() { }

    /** @param again how many games were played under this number before: a match Forge plays on with one view keeps its number */
    public static String of(int number, int again) {
        String id = String.format("%s-%04d", SERVER, number);
        return again == 0 ? id : id + "-" + (again + 1);
    }

    /** The game's number since the server started. */
    public static int number(String id) { return Integer.parseInt(id.split("-")[2]); }
}
