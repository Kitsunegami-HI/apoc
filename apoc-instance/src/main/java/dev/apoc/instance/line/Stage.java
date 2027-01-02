package dev.apoc.instance.line;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.Visits;
import dev.apoc.lib.event.RepelEvent;
import dev.apoc.lib.service.Trams;
import dev.apoc.lib.service.Trams.Onward;
import dev.apoc.lib.service.Trams.Side;
import dev.apoc.lib.service.Trams.Track;
import dev.apoc.lib.service.Trams.Tram;
import dev.apoc.lib.service.Trams.Trip;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

/**
 * A station of the dream, while somebody is in it: they come in by tram, it is quiet for a moment, then there is something to be
 * done ({@link Fight}) till the trams come: one that goes on, to the next and harder, and one that goes back to where they got
 * on. Kept with the instance it is; a restart finds it where it was, its trams sent for again.
 */
public final class Stage {
    private static final Logger LOG = LogUtils.getLogger();
    /** How long it is quiet first; how long a tram waits once somebody is in it, and how long before it leaves that is said; in ticks. */
    private static final int QUIET = 200, BOARDS = 600, SAYS = 330;
    /** For tests and scenes: how many times as fast all that waiting goes by. */
    public static int hurry = 1;
    /** With nobody in it for so long it is over; where a tram has left somebody behind, the next comes so long after; in ticks. */
    private static final int DESERTED = 200, AGAIN = 200;
    /** How far about the platform the infected turn away as the trams come, and as long as it stands, in blocks. */
    private static final int CLEARS = 64;
    /** How much harder each is than the one before, in tiers. */
    private static final double HARDER = 0.5;

    enum Step {
        /** They are on their way in. */
        COMING, QUIET, FIGHTS, DONE
    }

    /**
     * What of it is kept.
     *
     * @param number  the how manieth it is, from 1
     * @param tier    how hard it is, 1 to 5 as the regions, and on beyond
     * @param station which it is
     * @param seen    those they have been to
     * @param from    the stop where they got on, and its track
     */
    public record Kept(int number, double tier, ResourceLocation station, List<ResourceLocation> seen, GlobalPos from, Direction way, boolean left, int before, int after) {
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("number").forGetter(Kept::number),
                Codec.DOUBLE.fieldOf("tier").forGetter(Kept::tier),
                ResourceLocation.CODEC.fieldOf("station").forGetter(Kept::station),
                ResourceLocation.CODEC.listOf().fieldOf("seen").forGetter(Kept::seen),
                GlobalPos.CODEC.fieldOf("from").forGetter(Kept::from),
                Direction.CODEC.fieldOf("way").forGetter(Kept::way),
                Codec.BOOL.fieldOf("left").forGetter(Kept::left),
                Codec.INT.fieldOf("before").forGetter(Kept::before),
                Codec.INT.fieldOf("after").forGetter(Kept::after)).apply(i, Kept::new));

        Track track() {
            return new Track(from.pos(), way, left ? Side.LEFT : Side.RIGHT, before, after);
        }

        /** The first from a stop: as hard as the region that lies in. */
        static Kept first(ResourceLocation station, double tier, ServerLevel level, Track track) {
            return new Kept(1, tier, station, List.of(station), GlobalPos.of(level.dimension(), track.stop()), track.way(), track.doors() == Side.LEFT, track.before(), track.after());
        }

        Kept next(ResourceLocation station) {
            List<ResourceLocation> all = new ArrayList<>(seen);
            all.add(station);
            return new Kept(number + 1, tier + HARDER, station, all, from, way, left, before, after);
        }
    }

    private final Kept kept;
    private Step step;
    private int ticks, deserted;
    private final Voice voice = new Voice();
    /** Once it is done: when a tram is sent for again at the soonest. */
    private int due;
    private @Nullable Fight fight;
    private boolean peopled;
    /** The trams that stand there, or come. */
    private @Nullable Tram on, back;
    private @Nullable Instance next;

    Stage(Kept kept, Step step) {
        this.kept = kept;
        this.step = step;
    }

    // ---- Going there.

    /**
     * Begins to put up the next one on the way from {@code kept}, or the first from a stop. Empty if there is none, or no room
     * for it.
     */
    private static @Nullable Instance open(MinecraftServer server, java.util.function.Function<ResourceLocation, Kept> how, int number, List<ResourceLocation> seen) {
        ResourceLocation id = Station.All.draw(number, seen, server.overworld().getRandom()).orElse(null);
        if (id == null) {
            LOG.warn("There is no station for the last tram's stage {}", number);
            return null;
        }
        Instances.Opened opened = Instances.of(server).open(Station.All.of(id).orElseThrow().instance(), null);
        if (opened.instance() == null) {
            LOG.warn("The last tram does not get to {}: {}", id, opened.why().getString());
            return null;
        }
        opened.instance().stage(new Stage(how.apply(id), Step.COMING));
        return opened.instance();
    }

    static @Nullable Instance first(ServerLevel level, Track track, double tier) {
        return open(level.getServer(), id -> Kept.first(id, tier, level, track), 1, List.of());
    }

    /** Where a tram comes in with them, once it stands. */
    static Optional<Onward> onward(@Nullable Instance instance) {
        if (instance == null || instance.phase() != Instance.Phase.OPEN || instance.stage() == null) return Optional.empty();
        Stage stage = instance.stage();
        ServerLevel level = instance.level().orElse(null);
        Track track = stage.station().flatMap(station -> stage.track(instance, station.on())).orElse(null);
        return level == null || track == null ? Optional.empty() : Optional.of(new Onward(level, track, stage.new Arrival(instance)));
    }

    Optional<Station> station() {
        return Station.All.of(kept.station());
    }

    private Optional<Track> track(Instance instance, Station.Rails rails) {
        return instance.place(rails.at()).map(at -> new Track(at.below(), Direction.fromYRot(instance.facing(rails.at()).y), rails.left() ? Side.LEFT : Side.RIGHT, rails.before(), rails.after()));
    }

    /** How hard it is, as the regions' tiers go: what is found there, and the infected, go by it. */
    public int tier() {
        return Mth.clamp((int) Math.round(kept.tier()), 1, 5);
    }

    public int number() {
        return kept.number();
    }

    public Step step() {
        return step;
    }

    public Optional<Tram> on() {
        return Optional.ofNullable(on);
    }

    public Optional<Tram> back() {
        return Optional.ofNullable(back);
    }

    /** What is kept of it. */
    public CompoundTag save() {
        CompoundTag tag = (CompoundTag) Kept.CODEC.encodeStart(NbtOps.INSTANCE, kept).getOrThrow();
        tag.putString("step", step.name());
        tag.putInt("ticks", ticks);
        if (fight != null) tag.put("fight", fight.save());
        return tag;
    }

    public static @Nullable Stage load(CompoundTag tag) {
        return Kept.CODEC.parse(NbtOps.INSTANCE, tag).resultOrPartial(LOG::error).map(kept -> {
            Stage stage = new Stage(kept, Step.valueOf(tag.getString("step")));
            stage.ticks = tag.getInt("ticks");
            if (tag.contains("fight")) stage.station().ifPresent(station -> {
                stage.fight = station.fight().begin();
                stage.fight.load(tag.getCompound("fight"));
            });
            return stage;
        }).orElse(null);
    }

    // ---- While it stands.

    private void go(Step to) {
        step = to;
        ticks = 0;
    }

    /** One tick, with its instance open. Whether it is over. */
    public boolean tick(ServerLevel level, Instance instance) {
        Station station = station().orElse(null);
        List<ServerPlayer> inside = Instances.of(level.getServer()).inside(instance);
        if (station == null) return inside.isEmpty();
        if (!inside.isEmpty()) {
            peopled = true;
            deserted = 0;
        } else if (peopled && ++deserted > DESERTED) return true;
        if (inside.isEmpty()) return false;
        ticks++;
        BlockPos middle = instance.kind().flatMap(kind -> instance.place(kind.gate())).orElse(inside.getFirst().blockPosition());
        switch (step) {
            // Who was offline while the tram came in, or the server was.
            case COMING -> {
                if (ticks > 1200 / hurry) go(Step.QUIET);
            }
            case QUIET -> {
                if (ticks < QUIET / hurry) break;
                go(Step.FIGHTS);
                voice.says(level, middle, Voice.Line.COMING);
            }
            case FIGHTS -> {
                if (fight == null) fight = station.fight().begin();
                Fight.Place at = new Fight.Place(level, instance, station, inside, middle, kept.number(), tier(), voice);
                if (!fight.tick(at)) break;
                go(Step.DONE);
                fight.over(at);
                fight = null;
                station.lost().ifPresent(lost -> leave(level, instance, lost));
            }
            case DONE -> {
                if (ticks % 20 == 1) RepelEvent.post(level, middle.getCenter(), CLEARS, 40);
                // Whoever is left there has both ways at any time.
                if (on != null && back != null || ticks < due || !voice.says(level, middle, Voice.Line.COMING)) break;
                due = ticks + AGAIN;
                if (on == null) track(instance, station.on()).flatMap(track -> Trams.get().send(level, track, new On(instance))).ifPresent(tram -> on = tram);
                if (back == null) track(instance, station.back()).flatMap(track -> Trams.get().send(level, track, new Back(instance))).ifPresent(tram -> back = tram);
            }
        }
        return false;
    }

    /** What was not there before stands on the platform. */
    private void leave(ServerLevel level, Instance instance, Station.Lost lost) {
        BlockPos pos = instance.place(lost.at()).orElse(null);
        if (pos == null || !level.getBlockState(pos).canBeReplaced()) return;
        BlockState block = lost.block();
        if (block.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) block = block.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.fromYRot(instance.facing(lost.at()).y));
        level.setBlockAndUpdate(pos, block);
        BlockEntity holds = level.getBlockEntity(pos);
        if (holds == null || !ModList.get().isLoaded("apoc_raid")) return;
        // As the drawings have it (docs/structures.md): apoc-raid fills it as it is opened.
        CompoundTag worth = new CompoundTag(), components = new CompoundTag(), tag = new CompoundTag();
        worth.putInt("base", lost.worth(kept.number()));
        components.put("apoc_raid:loot", worth);
        tag.put("components", components);
        holds.loadWithComponents(tag, level.registryAccess());
        holds.setChanged();
    }

    /** What there is to do there now, for the bottom of their screens. */
    public Optional<Component> hint() {
        return switch (step) {
            case FIGHTS -> Optional.ofNullable(fight).map(Fight::hint);
            case DONE -> on == null && back == null ? Optional.empty() : Optional.of(Component.translatable("apoc_instance.line.hint.done"));
            default -> Optional.empty();
        };
    }

    /** What is being done there, while it is. */
    Optional<Fight> fight() {
        return Optional.ofNullable(fight);
    }

    /** With them in it, in to the first platform. It lets them out, and leaves empty. */
    private final class Arrival implements Trip {
        private final Instance instance;

        Arrival(Instance instance) {
            this.instance = instance;
        }

        @Override
        public Component board() {
            return Component.translatable("apoc_instance.line.board.on");
        }

        @Override
        public boolean goes(Tram tram) {
            return tram.stood() > 60 && tram.riders().isEmpty() && tram.entity().level().getEntitiesOfClass(Entity.class, tram.entity().getBoundingBoxForCulling(), Entity::isVehicle).isEmpty();
        }

        @Override
        public Optional<Onward> onward(Tram tram) {
            return Optional.empty();
        }

        @Override
        public void brought(ServerPlayer player, Tram tram) {
            player.setData(Visits.IN, instance.id());
            Direction out = kept.left() ? kept.way().getCounterClockWise() : kept.way().getClockWise();
            player.setData(Visits.GOT_ON, GlobalPos.of(kept.from().dimension(), kept.from().pos().above().relative(out, 3)));
        }

        @Override
        public void over(Tram tram) {
            if (step == Step.COMING) go(Step.QUIET);
        }
    }

    /** One that stands till somebody is in it, and then for a while longer. */
    private abstract class Waiting implements Trip {
        final Instance instance;
        /** For how long somebody has been in it, and how long it is since it was said that it leaves; -1 before that. */
        private int boarded, said = -1;

        Waiting(Instance instance) {
            this.instance = instance;
        }

        /** All the companions in the station, and none in another. */
        @Override
        public boolean leaves(Entity one) {
            return one.level() instanceof ServerLevel level && instance.holds(level, one.blockPosition());
        }

        @Override
        public boolean goes(Tram tram) {
            if (tram.riders().isEmpty()) {
                boarded = 0;
                said = -1;
                return false;
            }
            boarded++;
            if (said < 0) {
                // The one loudspeaker is for both trams: the other's may have to be heard out first.
                if (boarded >= (BOARDS - SAYS) / hurry && voice.says((ServerLevel) tram.entity().level(), tram.entity().blockPosition().above(3), Voice.Line.LEAVING)) said = 0;
                return false;
            }
            if (++said < SAYS / hurry) return false;
            leaves();
            return true;
        }

        abstract void leaves();
    }

    private final class On extends Waiting {
        On(Instance instance) {
            super(instance);
        }

        @Override
        public Component board() {
            return Component.translatable("apoc_instance.line.board.on");
        }

        @Override
        void leaves() {
            // Whoever is late gets to where the others are, as long as those are at it.
            if (next != null && next.phase().compareTo(Instance.Phase.CLOSING) < 0 && next.stage() != null && next.stage().step != Step.DONE) return;
            instance.level().ifPresent(level -> next = open(level.getServer(), kept::next, kept.number() + 1, kept.seen()));
        }

        @Override
        public Optional<Onward> onward(Tram tram) {
            return Stage.onward(next);
        }

        @Override
        public void over(Tram tram) {
            on = null;
            due = ticks + AGAIN;
        }
    }

    private final class Back extends Waiting {
        Back(Instance instance) {
            super(instance);
        }

        @Override
        public Component board() {
            return Component.translatable("apoc_instance.line.board.back");
        }

        @Override
        void leaves() {
            instance.level().map(level -> level.getServer().getLevel(kept.from().dimension())).ifPresent(level -> TramStops.load(level, kept.track()));
        }

        @Override
        public Optional<Onward> onward(Tram tram) {
            ServerLevel home = instance.level().map(level -> level.getServer().getLevel(kept.from().dimension())).orElse(null);
            return home == null || !TramStops.loaded(home, kept.track()) ? Optional.empty() : Optional.of(new Onward(home, kept.track(), new Home()));
        }

        @Override
        public void over(Tram tram) {
            back = null;
            due = ticks + AGAIN;
        }
    }

    /** Back at the stop where they got on. */
    static final class Home implements Trip {
        @Override
        public Component board() {
            return Component.translatable("apoc_instance.line.board.home");
        }

        @Override
        public boolean goes(Tram tram) {
            return tram.stood() > 60 && tram.riders().isEmpty() && tram.entity().level().getEntitiesOfClass(Entity.class, tram.entity().getBoundingBoxForCulling(), Entity::isVehicle).isEmpty();
        }

        @Override
        public Optional<Onward> onward(Tram tram) {
            return Optional.empty();
        }

        @Override
        public void brought(ServerPlayer player, Tram tram) {
            player.removeData(Visits.IN);
            player.removeData(Visits.GOT_ON);
        }
    }
}
