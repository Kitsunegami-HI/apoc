package dev.apoc.instance.line;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.HordeService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.entity.EntityTypeTest;

/** What they have to do at a station of the dream before the trams come ({@link Stage}): one of three, as its data says ({@link Station#fight}). */
abstract class Fight {
    private static final ResourceLocation CAUSE = ApocInstance.id("last_tram");
    /** Hordes of as many as are asked for ({@code data/apoc_instance/apoc_mobs/horde/dream.json}): who has to be dealt with, or comes in between. */
    private static final Optional<ResourceLocation> FEW = Optional.of(ApocInstance.id("dream"));

    enum Kind implements StringRepresentable {
        /** The tram is a while off, and a horde comes at once. */
        HOLD("hold"),
        /** Whoever is there has to be dealt with. */
        CLEAR("clear"),
        /** The power is off: it has to be put on again at its boxes, out among the houses, and each time that is heard. */
        RELIGHT("relight");

        static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        Fight begin() {
            return switch (this) {
                case HOLD -> new Hold();
                case CLEAR -> new Clear();
                case RELIGHT -> new Relight();
            };
        }
    }

    /**
     * Where it is fought, and by whom.
     *
     * @param middle the gate, on the platform
     * @param number the how manieth station it is, from 1
     * @param tier   how hard it is, 1 to 5
     */
    record Place(ServerLevel level, Instance instance, Station station, List<ServerPlayer> inside, BlockPos middle, int number, int tier, Voice voice) {}

    /** For how many ticks it has gone on. */
    int ticks;
    private final List<UUID> hordes = new ArrayList<>();

    /** One tick more of it. Whether it is over. */
    final boolean tick(Place at) {
        ticks++;
        return goes(at);
    }

    abstract boolean goes(Place at);

    /** What there is to do, for the bottom of their screens. */
    abstract Component hint();

    /** The lamps of the trams are to be seen: those that were called have had enough. */
    final void over(Place at) {
        for (UUID horde : hordes) HordeService.get().dismiss(at.level, horde);
        hordes.clear();
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("ticks", ticks);
        return tag;
    }

    void load(CompoundTag tag) {
        ticks = tag.getInt("ticks");
    }

    static int hurried(int ticks) {
        return Math.max(1, ticks / Stage.hurry);
    }

    /** So many come for everybody there, and with {@code mix} none a whole horde: what hordes are without one, many times as many the harder it is. */
    final void come(Place at, int size, Optional<ResourceLocation> mix) {
        if (size <= 0) return;
        HordeService.get().request(at.level, new HordeService.Request(at.middle, size, at.tier, mix, CAUSE), at.inside.stream().map(Entity::getUUID).toList())
                .ifPresentOrElse(hordes::add, () -> LogUtils.getLogger().info("Nobody comes to {}: no infected, or the world has none spawn", at.instance));
    }

    private static Component says(String of, Object... with) {
        return Component.translatable("apoc_instance.line.hint." + of, with);
    }

    // ---- Hold out.

    static final class Hold extends Fight {
        private int left = Integer.MAX_VALUE;

        @Override
        boolean goes(Place at) {
            if (ticks == 1) come(at, (8 + 4 * at.number) * at.inside.size(), Optional.empty());
            int lasts = hurried((at.station.seconds() + 5 * (at.number - 1)) * 20);
            left = Math.max(0, lasts - ticks) * Stage.hurry / 20;
            return ticks >= lasts;
        }

        /** By tens: nobody there has a watch. */
        @Override
        Component hint() {
            return left <= 10 ? says("hold_now") : says("hold", Mth.positiveCeilDiv(Math.min(left, 1200), 10) * 10);
        }
    }

    // ---- Nobody left.

    static final class Clear extends Fight {
        /** Before that nobody is missed: they come as the station is walked into. With a few left the loudspeaker calls them, every so often; and for the last that are stuck somewhere the tram does not wait for ever. In ticks. */
        private static final int COME = 200, CALLS = 300, STUCK = 1800;
        /** How far off the loudspeaker is heard, in blocks. */
        private static final float LOUD = 128;

        /** Everyone seen there who has not died yet, and where. */
        private final Map<UUID, BlockPos> foes = new HashMap<>();
        /** The most there have been; for how long there have been as many as now. */
        private int most, since;
        private boolean more;

        @Override
        boolean goes(Place at) {
            if (ticks % 10 == 1) count(at);
            since++;
            // The further on, and the more of them there are, the less it stays at those who were there.
            if (!more && most > 0 && foes.size() <= most / 2) {
                more = true;
                come(at, 4 * (at.number - 1) + 4 * (at.inside.size() - 1), FEW);
            }
            // However hurried: who has just been put there is not to be found at once.
            if (foes.isEmpty()) return ticks >= Math.max(60, hurried(COME));
            if (foes.size() > Math.max(3, most / 5)) return false;
            if (ticks % hurried(CALLS) == 0) {
                at.voice.says(at.level, at.middle, Voice.Line.COMING);
                NoiseEvent.post(at.level, at.middle.above(3).getCenter(), LOUD, ApocInstance.id("loudspeaker"), null);
            }
            return since >= hurried(STUCK);
        }

        private void count(Place at) {
            int had = foes.size();
            for (Mob one : at.level.getEntities(EntityTypeTest.forClass(Mob.class), e -> e instanceof Enemy && e.isAlive() && at.instance.holds(at.level, e.blockPosition()))) {
                foes.put(one.getUUID(), one.blockPosition());
            }
            // One in a part nobody is near, that does not run, is there still.
            foes.entrySet().removeIf(foe -> at.level.getEntity(foe.getKey()) instanceof Mob one ? !one.isAlive() : at.level.isPositionEntityTicking(foe.getValue()));
            most = Math.max(most, foes.size());
            if (foes.size() != had) since = 0;
        }

        @Override
        Component hint() {
            return foes.isEmpty() ? says("clear_first") : says("clear", foes.size());
        }
    }

    // ---- The power.

    static final class Relight extends Fight {
        /** How long the lights take to go on from one box, and how long all of them burn before the trams are sent for. In ticks. */
        private static final int SPREADS = 140, BURNS = 120;
        /** How far off a box is heard as it is thrown, in blocks. */
        private static final float LOUD = 96;

        private final Set<String> on = new HashSet<>();
        private final Lights lights = new Lights();
        private int all, burns;

        @Override
        boolean goes(Place at) {
            List<String> boxes = at.station.boxes();
            all = boxes.size();
            if (ticks % 5 == 0) for (String box : boxes) {
                BlockPos pos = at.instance.place(box).orElse(null);
                if (pos == null || on.contains(box) || !at.level.isLoaded(pos) || !thrown(at.level, pos)) continue;
                on.add(box);
                at.level.playSound(null, pos, TramStops.POWER.get(), SoundSource.BLOCKS, 4, 1);
                // Those there hear it, and others come for it: at the far end three times as many as near home.
                NoiseEvent.post(at.level, pos.getCenter(), LOUD, ApocInstance.id("power"), null);
                come(at, (4 + 2 * at.number) * (at.tier + 1) / 2 * at.inside.size(), FEW);
            }
            lights.tick(at.level, at.instance, boxes, on, hurried(SPREADS));
            return on.size() >= all && ++burns >= hurried(SPREADS + BURNS);
        }

        /** Whether the box at {@code pos}, or beside it, is on, in whichever way it says so. */
        private static boolean thrown(ServerLevel level, BlockPos pos) {
            for (BlockPos by : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
                BlockState state = level.getBlockState(by);
                if (state.is(Lights.BOXES) && state.getProperties().stream().anyMatch(p -> Set.of("state", "powered", "lit").contains(p.getName()) && Set.of("on", "true").contains(said(state, p)))) return true;
            }
            return false;
        }

        /** What {@code state} says of {@code property}, as it is written in commands. */
        private static <T extends Comparable<T>> String said(BlockState state, Property<T> property) {
            return property.getName(state.getValue(property));
        }

        @Override
        Component hint() {
            return on.size() < all ? says("relight", on.size(), all) : says("relit");
        }

        @Override
        CompoundTag save() {
            CompoundTag tag = super.save();
            ListTag names = new ListTag();
            on.forEach(box -> names.add(StringTag.valueOf(box)));
            tag.put("on", names);
            return tag;
        }

        @Override
        void load(CompoundTag tag) {
            super.load(tag);
            for (Tag box : tag.getList("on", Tag.TAG_STRING)) on.add(box.getAsString());
        }
    }
}
