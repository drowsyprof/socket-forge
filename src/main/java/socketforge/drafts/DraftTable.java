package socketforge.drafts;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.Set;
import java.util.TreeSet;
import java.util.function.LongSupplier;

/**
 * The people at a booster draft: whose pick it is, how long they have, and what happens when they are
 * away. The packs, the picks and Forge's AI drafters are the {@link Pod}'s. It follows Forge's own
 * network draft (forge.gamemodes.net.draft.BoosterDraftHost): a pick passes the pack on at once,
 * whatever the others are doing, and when the time runs out the pack's first card is taken.
 *
 * <p>It has no thread and no lock. Whoever holds it calls it from one thread at a time, and calls
 * {@link #tick} about once a second.
 */
public final class DraftTable {
    /** The packs of a draft. Seats are numbered from 0 in the order packs are passed. */
    public interface Pod {
        int size();
        boolean ai(int seat);
        /** How many cards the pack in front of a seat has, or 0 without one. */
        int headSize(int seat);
        /** How many packs are waiting at a seat, with the one in front. */
        int queue(int seat);
        /** Takes a card from the pack in front of a seat, and passes the pack on unless the rules keep it there. */
        void pick(int seat, int index);
        /** Lets one of Forge's AIs pick. False when none has a pack. */
        boolean aiStep();
        /** Whether every pack of the round is empty. */
        boolean roundOver();
        /** Opens the next round's packs. False when there are no more. */
        boolean startRound();
        int round();
        int rounds();
        /** The cards of the pack in front of a seat. */
        JsonArray pack(int seat);
        /** What a seat has picked, by deck section. */
        JsonObject picked(int seat);
        void finish();
    }

    /** How a person's seat is doing. */
    private enum Presence {
        HERE,
        /** Their connection is gone, and they have some time to come back. */
        MISSED,
        /** Cards are taken for them until they come back. */
        AWAY,
        /** They have left for good. */
        LEFT
    }

    private static final class Seat {
        Presence presence = Presence.HERE;
        /** When their pick, or their time to come back, runs out. 0 when nothing does. */
        long until;
        /** Whether they have a pack that they were told of. */
        boolean asked;
        /** Cards picked in this round. */
        int picks;
    }

    private final Pod pod;
    private final long pickTime, graceTime;
    private final LongSupplier now;
    private final Seat[] seats;
    /** The seats of people whose pack or picks have changed since {@link #changed} was last called. */
    private final Set<Integer> changed = new TreeSet<>();
    private int round;
    private boolean over;

    /**
     * @param pickSeconds  how long a pick may take, or 0 for no limit
     * @param graceSeconds how long to wait for someone who lost their connection
     * @param now          the time in milliseconds
     */
    public DraftTable(Pod pod, int pickSeconds, int graceSeconds, LongSupplier now) {
        this.pod = pod;
        this.pickTime = pickSeconds * 1000L;
        this.graceTime = graceSeconds * 1000L;
        this.now = now;
        seats = new Seat[pod.size()];
        for (int i = 0; i < seats.length; i++) if (!pod.ai(i)) seats[i] = new Seat();
        round = pod.round();
    }

    /** Hands out the first packs. */
    public void start() {
        for (int i = 0; i < seats.length; i++) if (seats[i] != null) changed.add(i);
        goOn();
    }

    /** Whether every card has been picked. */
    public boolean over() { return over; }

    public int packs(int seat) { return over ? 0 : pod.queue(seat); }

    /** The seats of people with something new to see since the last call. */
    public Set<Integer> changed() {
        Set<Integer> out = new TreeSet<>(changed);
        changed.clear();
        return out;
    }

    public boolean hasChanges() { return !changed.isEmpty(); }

    /** What a person sees of the draft: the fields of `draftPack` that come from the table. */
    public JsonObject view(int seat) {
        JsonObject o = new JsonObject();
        o.addProperty("round", pod.round());
        o.addProperty("rounds", pod.rounds());
        o.addProperty("pick", seats[seat].picks + 1);
        o.addProperty("pass", DraftPass.direction(pod.round()));
        o.add("pack", pod.headSize(seat) == 0 ? new JsonArray() : pod.pack(seat));
        if (seats[seat].asked && seats[seat].until != 0) o.addProperty("seconds", Math.max(0, (seats[seat].until - now.getAsLong() + 999) / 1000));
        o.add("picked", pod.picked(seat));
        return o;
    }

    /** Someone's pick. False when it isn't the one they have to make now, or there is no such card. */
    public boolean pick(int seat, int round, int pick, int index) {
        Seat s = seats[seat];
        if (over || round != pod.round() || pick != s.picks + 1 || index < 0 || index >= pod.headSize(seat)) return false;
        take(seat, index);
        goOn();
        return true;
    }

    /** A person lost their connection. */
    public void missed(int seat) {
        Seat s = seats[seat];
        if (over || s.presence != Presence.HERE) return;
        s.presence = graceTime > 0 ? Presence.MISSED : Presence.AWAY;
        s.until = graceTime > 0 ? now.getAsLong() + graceTime : 0;
        s.asked = false;
        goOn();
    }

    /** They are back, and get the time of a whole pick. */
    public void back(int seat) {
        Seat s = seats[seat];
        if (over || s.presence == Presence.HERE || s.presence == Presence.LEFT) return;
        s.presence = Presence.HERE;
        s.until = 0;
        goOn();
    }

    /** They have left the draft. Cards are taken for them to the end. */
    public void left(int seat) {
        seats[seat].presence = Presence.LEFT;
        seats[seat].asked = false;
        if (!over) goOn();
    }

    /** Looks whose time has run out. */
    public void tick() {
        if (over) return;
        boolean any = false;
        for (int i = 0; i < seats.length; i++) {
            Seat s = seats[i];
            if (s == null || s.until == 0 || now.getAsLong() < s.until) continue;
            if (s.presence == Presence.MISSED) { s.presence = Presence.AWAY; s.until = 0; any = true; }
            else if (s.presence == Presence.HERE && s.asked) { take(i, 0); any = true; }
        }
        if (any) goOn();
    }

    private void take(int seat, int index) {
        pod.pick(seat, index);
        Seat s = seats[seat];
        s.picks++;
        s.asked = false;
        s.until = 0;
        changed.add(seat);
    }

    /** Goes on until only people who are here have packs to pick from, or the draft is over. */
    private void goOn() {
        while (true) {
            if (pod.roundOver()) {
                if (!pod.startRound()) {
                    over = true;
                    pod.finish();
                    return;
                }
            }
            if (pod.round() != round) {
                round = pod.round();
                for (Seat s : seats) if (s != null) s.picks = 0;
            }
            boolean picked = false;
            while (pod.aiStep()) picked = true;
            for (int i = 0; i < seats.length; i++) {
                Seat s = seats[i];
                if (s == null || pod.headSize(i) == 0 || s.presence != Presence.AWAY && s.presence != Presence.LEFT) continue;
                take(i, 0);
                picked = true;
            }
            if (!picked && !pod.roundOver()) break;
        }
        for (int i = 0; i < seats.length; i++) {
            Seat s = seats[i];
            if (s == null || s.presence != Presence.HERE || s.asked || pod.headSize(i) == 0) continue;
            s.asked = true;
            s.until = pickTime > 0 ? now.getAsLong() + pickTime : 0;
            changed.add(i);
        }
    }
}
