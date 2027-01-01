package dev.apoc.companion.speech;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.SquadView;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * What companions say, as subtitles (design doc: companions, squad AI, 台词: 先做字幕，按事件触发；同一时间只有一个人说，有冷却):
 * a line of the event's from her character's table, at random and not the one she said last time, shown with her name to
 * her squad's players within {@link #HEARD} blocks. One speaker at a time in a squad: a line said while another shows waits
 * its turn ({@link #WAIT} at most), or, mere chatter, is dropped; an answer to an order cuts in on what is being said, so
 * orders are answered at once. Each event has its wait before she says it again, and she leaves a gap before
 * chatting. Said quietly (her player sneaks, or holds fire), the event's quiet lines where it has them, in a whisper on
 * the screen.
 *
 * <p>Voiced (design doc: companions, 配音): where her character's {@link VoiceTable} has recordings of the event's lines,
 * one of those is said, and heard as well as shown; then not again in her voice for the event's {@link Rule#voiceAgain}
 * (times her {@link dev.apoc.companion.character.Persona#chatter}: the quiet ones keep their voice longer), the event's
 * lines not recorded shown meanwhile. A recorded line shows as long as it runs and holds the squad's turn that long too,
 * but no more than {@link #VOICE_HOLD} past the line's own time: what waits then cuts her off, as an order or a warning
 * does at once.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Speech {
    /** How far off her squad's players see what she says (blocks). */
    public static final double HEARD = 32;
    /** How long a line may wait for its turn (ticks): a few lines' worth. */
    static final int WAIT = 200;
    /** Between a word of chatter and her line before it, at least (ticks). */
    static final int OWN_GAP = 40;
    /** A recorded line holds the squad's turn this much past the line's own time at most (ticks). */
    static final int VOICE_HOLD = 100;
    /** A recorded line's subtitle stays this much after it ends (ticks). */
    static final int VOICE_TAIL = 10;

    /** How a line is taken when another is showing. */
    enum Weight {
        /** Dropped. */
        CHATTER,
        /** Waits its turn. */
        NORMAL,
        /** Waits its turn, and comes before her own gap: an answer to an order. */
        ORDER,
        /** Cuts in on what is being said, as an answer to an order does, but leaves the rest waiting: a warning (a grenade out). */
        URGENT
    }

    /**
     * @param again      ticks before she says the event again
     * @param ticks      how long it shows
     * @param voiceAgain ticks before she says it in her voice again (times her chatter)
     */
    record Rule(int again, int ticks, Weight weight, int voiceAgain) {
        /** With the voice's wait of its weight: chatter rarely, an answer to an order now and then, a warning often. */
        Rule(int again, int ticks, Weight weight) {
            this(again, ticks, weight, switch (weight) {
                case CHATTER -> 2400;
                case NORMAL -> 1200;
                case ORDER -> 600;
                case URGENT -> 300;
            });
        }

        /** How sure it is to be heard over what she is saying (see the client's voices). */
        int priority() {
            return switch (weight) {
                case CHATTER -> Reactions.CHATTER;
                case NORMAL, ORDER -> Reactions.LINE;
                case URGENT -> Reactions.URGENT;
            };
        }
    }

    private static final Rule DEFAULT = new Rule(600, 60, Weight.NORMAL);
    private static final Map<String, Rule> RULES = new HashMap<>();

    static {
        for (String ack : List.of(Lines.ACK_MOVE, Lines.ACK_FOLLOW, Lines.ACK_HOLD, Lines.ACK_REGROUP, Lines.ACK_RETREAT, Lines.ACK_FOCUS,
                Lines.ACK_ROE_FREE, Lines.ACK_ROE_LEAD, Lines.ACK_ROE_HOLD, Lines.ACK_STACK, Lines.ACK_BED)) {
            RULES.put(ack, new Rule(0, 50, Weight.ORDER));
        }
        RULES.put(Lines.REVIVING, new Rule(200, 50, Weight.ORDER));
        // Taken on: in her voice whenever, it is once.
        RULES.put(Lines.RECRUITED, new Rule(0, 80, Weight.ORDER, 0));
        RULES.put(Lines.OUTFIT_SHOP, new Rule(100, 70, Weight.NORMAL));
        RULES.put(Lines.OUTFIT_FIELD, new Rule(100, 70, Weight.NORMAL));
        RULES.put(Lines.HALT_WATCH, new Rule(1200, 50, Weight.NORMAL));
        RULES.put(Lines.REST_CHAT, new Rule(0, 110, Weight.CHATTER));
        RULES.put(Lines.SALVAGE, new Rule(300, 45, Weight.NORMAL));
        RULES.put(Lines.TRAIL, new Rule(200, 55, Weight.ORDER));
        RULES.put(Lines.HOMECOMING, new Rule(1200, 60, Weight.CHATTER));
        RULES.put(Lines.AT_EASE, new Rule(600, 80, Weight.CHATTER));
        RULES.put(Lines.AFTER_MEAL, new Rule(400, 60, Weight.CHATTER));
        RULES.put(Lines.CONTACT, new Rule(100, 60, Weight.NORMAL));
        RULES.put(Lines.CONTACT_REPLY, new Rule(200, 45, Weight.NORMAL));
        RULES.put(Lines.RELOADING, new Rule(200, 40, Weight.NORMAL));
        RULES.put(Lines.ENEMY_DOWN, new Rule(300, 40, Weight.CHATTER));
        RULES.put(Lines.FOUND_LOOT, new Rule(160, 45, Weight.NORMAL));
        RULES.put(Lines.PACK_FULL, new Rule(300, 45, Weight.NORMAL));
        RULES.put(Lines.FIGHT_OVER, new Rule(1200, 60, Weight.NORMAL, 2400));
        for (String warning : List.of(Lines.FRAG_OUT, Lines.FLASH_OUT, Lines.SMOKE_OUT)) RULES.put(warning, new Rule(0, 45, Weight.URGENT));
        RULES.put(Lines.CANT_REACH, new Rule(300, 50, Weight.URGENT));
        // Casualties: one of them down, or a player, cuts in; the rest wait their turn.
        RULES.put(Lines.DOWNED, new Rule(200, 50, Weight.URGENT));
        RULES.put(Lines.PLAYER_DOWNED, new Rule(200, 50, Weight.URGENT));
        RULES.put(Lines.HURT, new Rule(300, 40, Weight.NORMAL));
        RULES.put(Lines.REVIVED_THANKS, new Rule(200, 50, Weight.NORMAL));
        RULES.put(Lines.COVER_ME, new Rule(400, 50, Weight.NORMAL));
        RULES.put(Lines.HEALING_OTHER, new Rule(300, 50, Weight.NORMAL));
        // Going in: the countdown answers the word as an order is answered; the go and a charge stuck on cut in, as warnings.
        RULES.put(Lines.BREACH_COUNTDOWN, new Rule(0, 45, Weight.ORDER));
        RULES.put(Lines.BREACH_GO, new Rule(0, 30, Weight.URGENT));
        RULES.put(Lines.CHARGE_SET, new Rule(0, 45, Weight.URGENT));
        RULES.put(Lines.NO_ITEM, new Rule(100, 50, Weight.NORMAL));
        // Answering an order to bring one held round off a surgery bed, as an order is answered.
        RULES.put(Lines.NEEDS_BED, new Rule(100, 50, Weight.ORDER));
        // Sent to a bed somebody else lies in: as the order is answered.
        RULES.put(Lines.BED_TAKEN, new Rule(100, 50, Weight.ORDER));
        RULES.put(Lines.CLEAR_SIDE, new Rule(60, 40, Weight.NORMAL));
        // A jam: hers cuts in, as a warning does; the one who covers her (or her player) waits her turn.
        RULES.put(Lines.JAMMED, new Rule(100, 40, Weight.URGENT));
        RULES.put(Lines.COVERING, new Rule(200, 40, Weight.NORMAL));
        // Her guns: her sidearm drawn cuts in, as a warning does; her gun worn out cuts in too, said once for it anyway.
        RULES.put(Lines.SIDEARM, new Rule(100, 35, Weight.URGENT));
        RULES.put(Lines.GUN_BROKEN, new Rule(200, 50, Weight.URGENT));
        RULES.put(Lines.ROOM_CLEAR, new Rule(100, 50, Weight.NORMAL));
    }

    /**
     * What she has said: when she last said each event, which of its lines, and when she last said anything; when she
     * last said each in her voice; and the sounds she makes ({@link Reactions}).
     */
    public static final class Voice {
        final Map<String, Long> said = new HashMap<>();
        final Map<String, Integer> line = new HashMap<>();
        long spoke = Long.MIN_VALUE / 2;
        final Map<String, Long> voiced = new HashMap<>();
        final Reactions.State body = new Reactions.State();
    }

    /** A squad's turn to speak: who has it until when, and the lines waiting. */
    static final class Channel {
        long busyUntil = Long.MIN_VALUE / 2;
        final ArrayDeque<Waiting> waiting = new ArrayDeque<>();
    }

    /** A line as it is to be said: its translation key; its recording and how long that runs (null and 0: shown only). */
    record Line(String key, @Nullable ResourceLocation voice, int voiceTicks) {
        static Line shown(String key) {
            return new Line(key, null, 0);
        }
    }

    /** A line taken and waiting its turn. */
    record Waiting(CompanionEntity her, String event, Line line, Map<String, Component> fills, boolean quiet, Rule rule, long until) {}

    private static final Map<UUID, Channel> CHANNELS = new HashMap<>();

    private Speech() {}

    private static final String ASIDE = "bond_aside";

    /** Personal remarks respect squad turn-taking but only reach the owner. No queue, no competing with orders. */
    public static boolean aside(CompanionEntity her, String key) {
        if (her.reserve()) return false;
        if (!(her.level() instanceof ServerLevel level) || !(her.getOwner() instanceof ServerPlayer owner)
                || owner.distanceToSqr(her) > 144 || Squads.orders(owner).engagement().quiet()
                || owner.connection == null || !owner.connection.hasChannel(dev.apoc.companion.hub.BondReport.TYPE)
                || !owner.connection.hasChannel(SubtitlePayload.TYPE)) return false;
        long now = level.getGameTime();
        if (now - her.voice().spoke < OWN_GAP || now - her.voice().said.getOrDefault(ASIDE, Long.MIN_VALUE / 2) < 120) return false;
        return take(her, ASIDE, Line.shown(key), Map.of(), true, new Rule(120, 80, Weight.CHATTER), now, () -> {});
    }

    /**
     * She says a line of {@code event} ({@link Lines}), with {@code fills} for its placeholders (without braces). Whether
     * it was taken: shown now, or waiting its turn; not when she said it too lately, or it is chatter and another speaks.
     */
    public static boolean say(CompanionEntity her, String event, Map<String, Component> fills) {
        if (!(her.level() instanceof ServerLevel level) || Lines.count(event, false) <= 0) return false;
        if (her.reserve() && (event.equals(Lines.REST_CHAT) || event.equals(Lines.AT_EASE) || event.equals(Lines.AFTER_MEAL)
                || event.equals(Lines.HOMECOMING) || event.equals(Lines.OUTFIT_FIELD) || event.equals(Lines.OUTFIT_SHOP))) return false;
        Rule rule = RULES.getOrDefault(event, DEFAULT);
        long now = level.getGameTime();
        Voice voice = her.voice();
        Long last = voice.said.get(event);
        if (last != null && now - last < rule.again()) return false;
        if (rule.weight() == Weight.CHATTER && now - voice.spoke < OWN_GAP) return false;
        boolean quiet = quiet(her);
        boolean hasQuiet = quiet && Lines.count(event, true) > 0;
        // Her voice, if the event's lines have recordings and she has not said one of them too lately: one of those;
        // otherwise one of the others, shown only (the recorded ones would sound the same again and again).
        VoiceTable table = VoiceTable.of(her.character());
        List<Integer> recorded = table.voiced(event, hasQuiet);
        Long lastVoiced = voice.voiced.get(event);
        boolean inVoice = !recorded.isEmpty() && (lastVoiced == null || now - lastVoiced >= voiceAgain(her, rule));
        List<Integer> prefer = inVoice ? recorded : unrecorded(event, hasQuiet, recorded);
        int n = Lines.pick(event, hasQuiet, voice.line.getOrDefault(event + (hasQuiet ? ".quiet" : ""), 0), prefer, her.getRandom());
        String key = her.reserve() && event.equals(Lines.RECRUITED)
                ? "apoc_companion.reserve.ready." + her.character().getPath()
                : Lines.key(her.persona().lines(), event, hasQuiet, n);
        int voiceTicks = inVoice ? table.lineTicks(event, hasQuiet, n) : 0;
        Line line = voiceTicks > 0 ? new Line(key, VoiceTable.lineSound(her.character(), event, hasQuiet, n), voiceTicks) : Line.shown(key);
        return take(her, event, line, fills, quiet, rule, now, () -> voice.line.put(event + (hasQuiet ? ".quiet" : ""), n));
    }

    /** How long she keeps her voice for {@code rule}'s event after saying it in her voice: the quieter she is, the longer. */
    static long voiceAgain(CompanionEntity her, Rule rule) {
        return Math.round(rule.voiceAgain() * (double) her.persona().chatter());
    }

    /** The numbers of {@code event}'s lines not in {@code recorded}. */
    private static List<Integer> unrecorded(String event, boolean quiet, List<Integer> recorded) {
        List<Integer> out = new ArrayList<>();
        for (int i = 1; i <= Lines.count(event, quiet); i++) if (!recorded.contains(i)) out.add(i);
        return out;
    }

    /**
     * She says a plain line, {@code key} (a translation key, not of her table: what no line is written for yet), with
     * {@code fills} for its placeholders; not again within {@code again} ticks.
     */
    public static boolean sayText(CompanionEntity her, String key, Map<String, Component> fills, int again) {
        if (!(her.level() instanceof ServerLevel level)) return false;
        long now = level.getGameTime();
        Long last = her.voice().said.get(key);
        if (last != null && now - last < again) return false;
        return take(her, key, Line.shown(key), fills, quiet(her), new Rule(again, 60, Weight.NORMAL), now, () -> {});
    }

    /**
     * She says {@code key} (a translation key), a line of a story and not of her table, shown for {@code ticks}: at once, as an
     * answer to an order is said, for the story has its own time for each.
     */
    public static void tell(CompanionEntity her, String key, int ticks) {
        if (her.level() instanceof ServerLevel level) take(her, key, Line.shown(key), Map.of(), quiet(her), new Rule(0, ticks, Weight.ORDER), level.getGameTime(), () -> {});
    }

    private static boolean take(CompanionEntity her, String event, Line line, Map<String, Component> fills, boolean quiet, Rule rule, long now,
                                Runnable picked) {
        Channel channel = CHANNELS.computeIfAbsent(channelOf(her), k -> new Channel());
        boolean free = now >= channel.busyUntil && channel.waiting.isEmpty();
        if (!free && (rule.weight() == Weight.ORDER || rule.weight() == Weight.URGENT)) {
            // An answer to an order does not wait: it cuts in on what was being said (still one voice at a time), an
            // answer to an order before it too, which the new order has made old. A warning cuts in the same way.
            if (rule.weight() == Weight.ORDER) channel.waiting.removeIf(w -> w.rule().weight() == Weight.ORDER);
            show(channel, her, event, line, fills, quiet, rule, now);
        } else if (!free) {
            if (rule.weight() == Weight.CHATTER) return false;
            for (Waiting w : channel.waiting) if (w.her() == her && w.event().equals(event)) return false;
            channel.waiting.add(new Waiting(her, event, line, Map.copyOf(fills), quiet, rule, now + WAIT));
        } else {
            show(channel, her, event, line, fills, quiet, rule, now);
        }
        picked.run();
        her.voice().said.put(event, now);
        if (line.voice() != null) her.voice().voiced.put(event, now);
        her.spoke(event);
        return true;
    }

    private static void show(Channel channel, CompanionEntity her, String event, Line line, Map<String, Component> fills, boolean quiet, Rule rule, long now) {
        // Recorded: shown as long as it runs, the squad's turn held as long, up to VOICE_HOLD past the line's own time.
        boolean silent = dev.apoc.companion.brain.FireControl.silent(her);
        quiet |= silent;
        boolean voiced = !silent && line.voice() != null;
        int shows = voiced ? Math.max(rule.ticks(), line.voiceTicks() + VOICE_TAIL) : rule.ticks();
        channel.busyUntil = now + (voiced ? Math.min(shows, rule.ticks() + VOICE_HOLD) : rule.ticks());
        her.voice().spoke = now;
        her.saying(event, voiced ? line.voiceTicks() : rule.ticks());
        List<String> names = new ArrayList<>(fills.keySet());
        List<Component> values = new ArrayList<>();
        for (String name : names) values.add(fills.get(name));
        SubtitlePayload payload = new SubtitlePayload(her.getId(), her.getDisplayName(), line.key(), names, values, quiet, shows,
                voiced ? line.voice().toString() : "", rule.priority());
        List<ServerPlayer> heard = new ArrayList<>();
        List<ServerPlayer> audience = ASIDE.equals(event)
                ? her.getOwner() instanceof ServerPlayer owner ? List.of(owner) : List.of()
                : hearers(her);
        for (ServerPlayer p : audience) {
            heard.add(p);
            if (p.connection != null && p.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(p, payload);
        }
        NeoForge.EVENT_BUS.post(new LineSpoken(her, event, line.key(), quiet, shows, now, List.copyOf(heard), Map.copyOf(fills), voiced ? line.voice() : null));
    }

    /** Her squad's players near her: her owner's online squad, in her world, within {@link #HEARD}. */
    static List<ServerPlayer> hearers(CompanionEntity her) {
        if (!(her.getOwner() instanceof ServerPlayer owner)) return List.of();
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : SquadView.get().onlineSquad(owner)) {
            if (p.level() == her.level() && p.distanceToSqr(her) <= HEARD * HEARD) out.add(p);
        }
        return out;
    }

    /** Whether she speaks quietly now: her owner sneaks, or has her hold fire. */
    public static boolean quiet(CompanionEntity her) {
        if (!(her.getOwner() instanceof ServerPlayer owner)) return false;
        return owner.isShiftKeyDown() || Squads.orders(owner).engagement().quiet();
    }

    /** Her squad's turn to speak is kept by its key; she has one of her own when her owner is away. */
    private static UUID channelOf(CompanionEntity her) {
        UUID owner = her.getOwnerUUID();
        if (owner == null) return her.getUUID();
        return her.getOwner() instanceof ServerPlayer player ? SquadBrains.squadKey(player) : owner;
    }

    /** Whether someone in {@code her}'s squad is speaking now. */
    public static boolean busy(CompanionEntity her) {
        Channel channel = CHANNELS.get(channelOf(her));
        return channel != null && (her.level().getGameTime() < channel.busyUntil || !channel.waiting.isEmpty());
    }

    /** Lines waiting their turn take it as it comes; those waited too long are dropped, and those of one who is out cold by then. */
    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (CHANNELS.isEmpty()) return;
        for (Iterator<Map.Entry<UUID, Channel>> it = CHANNELS.entrySet().iterator(); it.hasNext(); ) {
            Channel channel = it.next().getValue();
            Waiting next;
            while ((next = channel.waiting.peek()) != null) {
                long now = next.her().level().getGameTime();
                if (now < channel.busyUntil) break;
                channel.waiting.poll();
                if (now > next.until() || next.her().isRemoved() || !next.her().isAlive() || MedicalApi.get().isOut(next.her())) continue;
                show(channel, next.her(), next.event(), next.line(), next.fills(), next.quiet(), next.rule(), now);
                break;
            }
        }
        if (CHANNELS.size() > 64) CHANNELS.values().removeIf(c -> c.waiting.isEmpty());
    }

    /** Fills for a line with {@code {name}}. */
    public static Map<String, Component> name(Component name) {
        Map<String, Component> fills = new LinkedHashMap<>();
        fills.put("name", name);
        return fills;
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        CHANNELS.clear();
    }

    /** For tests: until when (game time) what is showing holds {@code her} squad's turn, the lines waiting aside. */
    public static long heldUntil(CompanionEntity her) {
        Channel channel = CHANNELS.get(channelOf(her));
        return channel == null ? Long.MIN_VALUE / 2 : channel.busyUntil;
    }

    /** For tests: whether {@code her} said {@code event} within the last {@code ticks}. */
    public static boolean saidWithin(CompanionEntity her, String event, long ticks) {
        Long last = her.voice().said.get(event);
        return last != null && her.level().getGameTime() - last <= ticks;
    }

    /** For tests: when {@code her} last said anything shown, in game time. */
    public static @Nullable Long lastSpoke(CompanionEntity her) {
        long spoke = her.voice().spoke;
        return spoke == Long.MIN_VALUE / 2 ? null : spoke;
    }
}
