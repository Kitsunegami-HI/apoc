package dev.apoc.companion;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.util.RandomSource;

/**
 * The companions' lines, as each character's table has them (design doc: companions, squad AI, 台词; 千两's, which the lead
 * approved on 2026-12-18, are the pack folder's {@code 方案/千两 小队台词（AGY 草稿）.md}): all in the lang files, each
 * event's as {@code <prefix>.<event>.<n>} and, said quietly, {@code <prefix>.<event>.quiet.<n>}, n from 1; the prefix is
 * the character's ({@code apoc_companion.line.senryou} for 千两). {@code {clock}}, {@code {name}} and the like are left in
 * them for the game to fill in. Every character's table has as many lines for each event as {@link #COUNT} and {@link
 * #QUIET} say; it may leave an event out (the lead, 2026-12-20: 琴葉's, 猫屋敷's and 狐坂 茜's have only what goes with a
 * player's doings for now, no resting chat), and a line her table has not goes unsaid (her clients show no subtitle). Who
 * says what, when and to whom is {@link dev.apoc.companion.speech.Speech}'s.
 */
public final class Lines {
    /** 千两's prefix, with the dot. */
    public static final String PREFIX = "apoc_companion.line.senryou.";
    /** Taken on; her rounds running low and out; her medicine running low; her owner changing her look. */
    public static final String RECRUITED = "recruited", LOW_AMMO = "low_ammo", OUT_OF_AMMO = "out_of_ammo", LOW_MEDS = "low_meds",
            OUTFIT_SHOP = "outfit_shop", OUTFIT_FIELD = "outfit_field";
    /** An order taken: one each (design doc: 复诵). */
    public static final String ACK_MOVE = "ack_move", ACK_FOLLOW = "ack_follow", ACK_HOLD = "ack_hold", ACK_REGROUP = "ack_regroup",
            ACK_RETREAT = "ack_retreat", ACK_FOCUS = "ack_focus", ACK_ROE_FREE = "ack_roe_free", ACK_ROE_LEAD = "ack_roe_lead",
            ACK_ROE_HOLD = "ack_roe_hold", ACK_STACK = "ack_stack";
    /** Halted, crouching to watch; resting, a word or two; going to help someone up ({@code {name}}). */
    public static final String SALVAGE = "salvage", TRAIL = "trail", HOMECOMING = "homecoming";
    public static final String AT_EASE = "at_ease", AFTER_MEAL = "after_meal";
    public static final String HALT_WATCH = "halt_watch", REST_CHAT = "rest_chat", REVIVING = "reviving";
    /**
     * In a fight: a contact called out ({@code {clock}}, {@code {distance}}, {@code {kind}}, {@code {height}}) and answered;
     * reloading; one of them down; the fight over; a grenade, a flashbang, smoke thrown; pinned down where she was to go.
     */
    public static final String CONTACT = "contact", CONTACT_REPLY = "contact_reply", RELOADING = "reloading", ENEMY_DOWN = "enemy_down",
            FIGHT_OVER = "fight_over", FRAG_OUT = "frag_out", FLASH_OUT = "flash_out", SMOKE_OUT = "smoke_out", CANT_REACH = "cant_reach";
    /**
     * Casualties (design doc: 实际做法：救治): treating herself, asking another to watch her way ({@code {sector}}); treating
     * another; a squad player gone down; hit; gone down herself; helped up again.
     */
    public static final String COVER_ME = "cover_me", HEALING_OTHER = "healing_other", PLAYER_DOWNED = "player_downed", HURT = "hurt", DOWNED = "downed",
            REVIVED_THANKS = "revived_thanks";

    /**
     * Going in through a door (design doc: 实际做法：突入): the countdown on the word, and the go; a charge stuck on, back off;
     * nobody carries what the way in wants ({@code {item}}); a side of the room clear ({@code {sector}}), the room clear.
     */
    public static final String BREACH_COUNTDOWN = "breach_countdown", BREACH_GO = "breach_go", CHARGE_SET = "charge_set", NO_ITEM = "no_item",
            CLEAR_SIDE = "clear_side", ROOM_CLEAR = "room_clear";
    /**
     * Ordered to bring one held round ({@code {name}}) while she does not lie on a surgery bed: she has to be laid on one
     * first (lib 1.31.0; the lead, 2026-12-19).
     */
    public static final String NEEDS_BED = "needs_bed";
    /**
     * Sent to lie down in a bed (the lead, 2026-12-19): the order taken; the bed taken by somebody else when she would lie
     * down in it.
     */
    public static final String ACK_BED = "ack_bed", BED_TAKEN = "bed_taken";
    /** Her armour mended with the last thing she had that mends armour (design doc: 修护甲; the lead, 2026-12-19). */
    public static final String OUT_OF_REPAIRS = "out_of_repairs";
    /**
     * Guns that jam (design doc: 卡壳; the lead, 2026-12-19): hers jammed in a fight, called at once; taking up the cover of
     * one of them whose gun is jammed (a companion clearing hers, or her player).
     */
    public static final String JAMMED = "jammed", COVERING = "covering";
    /**
     * Her two guns (design doc: 副武器; the lead, 2026-12-19): her sidearm drawn in a fight, her gun empty or jammed with them
     * on her; the gun in her hand worn out, done for.
     */
    public static final String SIDEARM = "sidearm", GUN_BROKEN = "gun_broken";

    /**
     * What she says when a captain first talks to her, waiting aboard to be asked along ({@link
     * dev.apoc.companion.character.Recruitment#ASK}): shown in her screen, not spoken; {@link #GREETINGS} of them. Only the characters
     * who join when asked have them.
     */
    public static final String FOUND_LOOT = "found_loot", PACK_FULL = "pack_full";
    public static final String GREETING = "greeting";
    public static final int GREETINGS = 2;

    /** How many lines each event has, in every character's table. */
    static final Map<String, Integer> COUNT = Map.ofEntries(
            Map.entry(FOUND_LOOT, 1), Map.entry(PACK_FULL, 1),
            Map.entry(RECRUITED, 4), Map.entry(LOW_AMMO, 4), Map.entry(OUT_OF_AMMO, 4), Map.entry(LOW_MEDS, 4), Map.entry(OUTFIT_SHOP, 4),
            Map.entry(OUTFIT_FIELD, 4), Map.entry(ACK_MOVE, 4), Map.entry(ACK_FOLLOW, 4), Map.entry(ACK_HOLD, 4), Map.entry(ACK_REGROUP, 4),
            Map.entry(ACK_RETREAT, 4), Map.entry(ACK_FOCUS, 4), Map.entry(ACK_ROE_FREE, 4), Map.entry(ACK_ROE_LEAD, 4), Map.entry(ACK_ROE_HOLD, 4),
            Map.entry(AT_EASE, 2), Map.entry(AFTER_MEAL, 2),
            Map.entry(ACK_STACK, 4), Map.entry(HALT_WATCH, 4), Map.entry(REST_CHAT, 8), Map.entry(REVIVING, 4), Map.entry(CONTACT, 4),
            Map.entry(CONTACT_REPLY, 4), Map.entry(RELOADING, 4), Map.entry(ENEMY_DOWN, 4), Map.entry(FIGHT_OVER, 4), Map.entry(FRAG_OUT, 4),
            Map.entry(FLASH_OUT, 4), Map.entry(SMOKE_OUT, 4), Map.entry(CANT_REACH, 4), Map.entry(COVER_ME, 4), Map.entry(HEALING_OTHER, 4),
            Map.entry(PLAYER_DOWNED, 4), Map.entry(HURT, 4), Map.entry(DOWNED, 4), Map.entry(REVIVED_THANKS, 4),
            Map.entry(BREACH_COUNTDOWN, 4), Map.entry(BREACH_GO, 4), Map.entry(CHARGE_SET, 4), Map.entry(NO_ITEM, 4), Map.entry(CLEAR_SIDE, 4),
            Map.entry(ROOM_CLEAR, 4), Map.entry(NEEDS_BED, 4), Map.entry(ACK_BED, 4), Map.entry(BED_TAKEN, 4), Map.entry(OUT_OF_REPAIRS, 4),
            Map.entry(JAMMED, 4), Map.entry(COVERING, 4), Map.entry(SIDEARM, 4), Map.entry(GUN_BROKEN, 4));
    /** How many quiet lines each event that has them has. */
    static final Map<String, Integer> QUIET = Map.of(ACK_MOVE, 3, ACK_FOLLOW, 3, ACK_HOLD, 3, ACK_REGROUP, 3, ACK_ROE_HOLD, 3, ACK_STACK, 3,
            HALT_WATCH, 3, CONTACT, 3);

    private Lines() {}

    /** How many lines {@code event} has, said aloud or quietly; 0 for none. */
    public static int count(String event, boolean quiet) {
        if (!quiet && (SALVAGE.equals(event) || TRAIL.equals(event) || HOMECOMING.equals(event))) return 2;
        return (quiet ? QUIET : COUNT).getOrDefault(event, 0);
    }

    /**
     * One of {@code event}'s lines at random, not the {@code not}-th (the one she said last time; 0 for none): its number,
     * from 1; 0 if the event has none.
     */
    public static int pick(String event, boolean quiet, int not, RandomSource random) {
        int n = count(event, quiet);
        if (n <= 0) return 0;
        if (n == 1) return 1;
        int pick = 1 + random.nextInt(not >= 1 && not <= n ? n - 1 : n);
        return not >= 1 && not <= n && pick >= not ? pick + 1 : pick;
    }

    /**
     * One of {@code event}'s lines at random from {@code prefer} (the recorded ones, or those not recorded: speech.Speech),
     * not the {@code not}-th if another of them will do; from all its lines, as {@link #pick(String, boolean, int,
     * RandomSource)}, if none of {@code prefer} is one of them.
     */
    public static int pick(String event, boolean quiet, int not, List<Integer> prefer, RandomSource random) {
        int n = count(event, quiet);
        List<Integer> from = new ArrayList<>();
        for (int p : prefer) if (p >= 1 && p <= n && !from.contains(p)) from.add(p);
        if (from.isEmpty()) return pick(event, quiet, not, random);
        if (from.size() > 1) from.remove(Integer.valueOf(not));
        return from.get(random.nextInt(from.size()));
    }

    /** The translation key of line {@code n} of {@code event}, of the character whose lines are {@code prefix} (no dot). */
    public static String key(String prefix, String event, boolean quiet, int n) {
        return prefix + "." + event + (quiet ? ".quiet." : ".") + n;
    }
}
