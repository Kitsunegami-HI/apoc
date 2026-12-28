package dev.apoc.companion.client.squad;

import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.PingKind;
import dev.apoc.companion.squad.SquadPayloads;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/**
 * What this client knows of the squad's commands: the marks squad mates (and the player) made, one each; the lines for
 * orders with no spot and for rules of engagement; and the player's own rule and selection. Client side.
 */
public final class SquadClient {
    /** How long a line stays, and fades over its last part, in milliseconds. */
    static final long NOTE_MS = 6000, NOTE_FADE_MS = 1500;
    /** How many lines at most. */
    static final int NOTES_MAX = 5;

    /**
     * A mark on the screen.
     *
     * @param pos   where; for one on an entity, its feet when the mark was made, as long as the client does not have it
     * @param order the order it carries, or null for a mark only
     * @param to    whom the order is for: null for the whole squad
     * @param born  when it came, and {@code until} when it goes (milliseconds)
     */
    record Shown(UUID author, String name, PingKind kind, Vec3 pos, int entity, @Nullable OrderKind order, @Nullable Component to, long born, long until) {}

    /** A line: what was said, and when (milliseconds). */
    record Note(Component text, long born) {}

    private static final Map<UUID, Shown> MARKS = new LinkedHashMap<>();
    private static final List<Note> NOTES = new ArrayList<>();
    private static Engagement engagement = Engagement.DEFAULT;
    private static boolean downtime;
    static int searching, valueMode = 1;
    private static int selected = -1;
    private static @Nullable Component selectedName;
    /** When the player's rule or selection last changed (milliseconds). */
    private static long changed = Long.MIN_VALUE / 2;

    private SquadClient() {}

    /** The door or wall the player's own standing order sends his companions in through: its spot, and whether a door's. */
    private record Breach(Vec3 pos, boolean door) {}

    private static @Nullable Breach breach;

    public static void mark(SquadPayloads.MarkPayload p) {
        long now = Util.getMillis();
        own(p.author(), p.order().orElse(null), p.pos(), p.kind() == PingKind.DOOR);
        MARKS.put(p.author(), new Shown(p.author(), p.name(), p.kind(), p.pos(), p.entity(), p.order().orElse(null), p.to().orElse(null),
                now, now + p.ticks() * 50L));
        sound(p.kind() == PingKind.ENEMY ? 2.0f : p.kind() == PingKind.DOWNED ? 0.8f : 1.5f, 0.45f);
    }

    public static void note(SquadPayloads.NotePayload p) {
        own(p.author(), p.order().orElse(null), null, false);
        Component text;
        if (p.engagement().isPresent()) {
            text = Component.translatable("apoc_companion.squad.note.engagement", p.name(), Labels.engagement(p.engagement().get()));
        } else if (p.order().isPresent()) {
            text = Component.translatable("apoc_companion.squad.note.order", p.name(), Labels.recipient(p.to().orElse(null)), Labels.order(p.order().get()));
        } else return;
        NOTES.add(new Note(text, Util.getMillis()));
        while (NOTES.size() > NOTES_MAX) NOTES.removeFirst();
        sound(1.2f, 0.35f);
    }

    public static void state(SquadPayloads.StatePayload p) {
        if (p.downtime() != downtime || p.engagement() != engagement || p.selected() != selected) changed = Util.getMillis();
        if (p.selected() != selected) sound(p.selected() >= 0 ? 1.8f : 1.0f, 0.3f);
        downtime = p.downtime();
        searching = p.searching();
        valueMode = p.valueMode();
        engagement = p.engagement();
        selected = p.selected();
        selectedName = p.selectedName().orElse(null);
    }

    /** The player's own standing orders: a way in he ordered is kept (for the wheel's word), any other standing order ends it. */
    private static void own(UUID author, @Nullable OrderKind order, @Nullable Vec3 pos, boolean door) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !author.equals(mc.player.getUUID()) || order == null || order.slot() != OrderKind.Slot.STANDING) return;
        breach = order.breach() && pos != null ? new Breach(pos, door) : null;
    }

    /** Whether the player's own standing order sends his companions in through the door or wall {@code on} is on. */
    static boolean ordered(Aiming.Aimed on) {
        Breach b = breach;
        if (b == null || on.aim().what() != dev.apoc.companion.squad.Seen.What.BLOCK) return false;
        net.minecraft.core.BlockPos at = on.aim().block(), was = net.minecraft.core.BlockPos.containing(b.pos());
        Minecraft mc = Minecraft.getInstance();
        if (b.door()) {
            if (on.kind() != PingKind.DOOR || mc.level == null) return false;
            return dev.apoc.companion.squad.Sightings.doorBase(at, mc.level.getBlockState(at)).equals(was);
        }
        return on.kind() == PingKind.GROUND && Math.abs(at.getX() - was.getX()) + Math.abs(at.getZ() - was.getZ()) <= 1 && Math.abs(at.getY() - was.getY()) <= 2;
    }

    private static void sound(float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), pitch, volume));
    }

    /** The marks still showing at {@code now}, those gone dropped. */
    static List<Shown> marks(long now) {
        MARKS.values().removeIf(m -> now >= m.until());
        return List.copyOf(MARKS.values());
    }

    /** The lines still showing at {@code now}, oldest first. */
    static List<Note> notes(long now) {
        NOTES.removeIf(n -> now - n.born() >= NOTE_MS);
        return List.copyOf(NOTES);
    }

    static Engagement engagement() {
        return engagement;
    }

    /** The network id of the companion the player has selected; -1 for none. */
    static boolean downtime() { return downtime; }

    static int selected() {
        return selected;
    }

    static @Nullable Component selectedName() {
        return selectedName;
    }

    static long changed() {
        return changed;
    }

    /** Leaving a world: all of it goes. */
    static void clear() {
        MARKS.clear();
        NOTES.clear();
        downtime = false;
        searching = 0;
        valueMode = 1;
        engagement = Engagement.DEFAULT;
        selected = -1;
        selectedName = null;
        changed = Long.MIN_VALUE / 2;
        breach = null;
    }
}
