package dev.apoc.instance;

import dev.apoc.instance.blueprint.Blueprint;
import dev.apoc.instance.blueprint.Marker;
import dev.apoc.instance.line.Stage;
import dev.apoc.instance.story.Stories;
import dev.apoc.instance.story.Story;
import dev.apoc.instance.world.Plot;
import dev.apoc.instance.world.Setting;
import dev.apoc.lib.service.SquadView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec2;

/** One instance: which kind, where, and how far it has got. What runs it is {@link Instances}. */
public final class Instance {
    /** What it goes through, in this order. Saved: a server that stopped in the middle of one begins it again. */
    public enum Phase implements StringRepresentable {
        /** Its chunks are being made. */
        BUILDING("building"),
        /** It stands, and can be gone into. */
        OPEN("open"),
        /** Over: whoever is in it is sent out, and what the level has listed of it is taken off the lists. */
        CLOSING("closing"),
        /** Its chunks are left alone till they are out of memory, and struck out of the save. */
        STRIKING("striking");

        private static final StringRepresentable.EnumCodec<Phase> CODEC = StringRepresentable.fromEnum(Phase::values);
        private final String name;

        Phase(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        public Component label() {
            return Component.translatable("apoc_instance.phase." + name);
        }
    }

    private final int id;
    private final ResourceLocation kind;
    private final Setting setting;
    private final Plot plot;
    private final int chunksWide, chunksDeep;
    Phase phase;
    /** How long nobody alive has been in it, in ticks. */
    int empty;
    /** Who had it opened, whose squad it is for; null for one opened by command, which is nobody's. */
    private final @Nullable UUID opener;
    /** Who was in the opener's squad when that was last seen: for while the opener is offline. */
    private final Set<UUID> squad = new HashSet<>();
    /** The markers of its deploy points that are switched on. */
    private final Set<String> active = new HashSet<>();
    /** What it is to those the last tram has brought here; null if it is none of its stations. */
    private @Nullable Stage stage;

    // Not saved: how far it has got in its phase.
    CompletableFuture<Blueprint> blueprint;
    Work work;
    final long began = System.nanoTime();
    final List<Runnable> whenOpen = new ArrayList<>();

    /** What is being done in a phase; once a tick until it says it is done. */
    interface Work {
        boolean done();
    }

    Instance(int id, ResourceLocation kind, Setting setting, Plot plot, int chunksWide, int chunksDeep, Phase phase, int empty, @Nullable UUID opener) {
        this.id = id;
        this.kind = kind;
        this.setting = setting;
        this.plot = plot;
        this.chunksWide = chunksWide;
        this.chunksDeep = chunksDeep;
        this.phase = phase;
        this.empty = empty;
        this.opener = opener;
    }

    /** Its number: never given again in this world. */
    public int id() {
        return id;
    }

    public ResourceLocation kindId() {
        return kind;
    }

    /** What it is; empty if a data pack no longer has it. */
    public Optional<InstanceKind> kind() {
        return InstanceKinds.of(kind);
    }

    public Component name() {
        return kind().map(InstanceKind::name).orElseGet(() -> Component.literal(kind.toString()));
    }

    public Setting setting() {
        return setting;
    }

    public Plot plot() {
        return plot;
    }

    public Phase phase() {
        return phase;
    }

    public int emptyTicks() {
        return empty;
    }

    /** Whether it is over: closing, or being struck out. */
    public boolean over() {
        return phase.compareTo(Phase.CLOSING) >= 0;
    }

    public @Nullable Stage stage() {
        return stage;
    }

    public void stage(Stage stage) {
        this.stage = stage;
    }

    /** How good what is found in it is, 1 to 5. */
    public int tier() {
        return stage != null ? stage.tier() : kind().map(InstanceKind::tier).orElse(1);
    }

    /** The level it is in; empty before the server has made that. */
    public Optional<ServerLevel> level() {
        return Optional.ofNullable(net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer()).map(setting::level);
    }

    /** What happens in it, if anything does. */
    public Optional<Story> story() {
        return kind().flatMap(InstanceKind::story).flatMap(Stories::of);
    }

    /**
     * Whether {@code player} may go in: whoever had it opened, and, unless it is a {@link InstanceKind#solo solo} one, those
     * in a squad with them; while they are offline, those who were when that was last seen.
     */
    public boolean admits(ServerPlayer player) {
        if (opener == null) return false;
        if (opener.equals(player.getUUID())) return true;
        if (kind().filter(InstanceKind::solo).isPresent()) return false;
        ServerPlayer first = player.server.getPlayerList().getPlayer(opener);
        if (first == null) return squad.contains(player.getUUID());
        boolean with = SquadView.get().sameSquad((Player) first, player);
        if (with) squad.add(player.getUUID());
        else squad.remove(player.getUUID());
        return with;
    }

    /** The markers of its deploy points that are switched on. */
    public Set<String> active() {
        return Collections.unmodifiableSet(active);
    }

    /** Switches the deploy point at the marker {@code at} on, for good. False if it was on. */
    boolean activate(String at) {
        return active.add(at);
    }

    /** Which of its deploy points stands at {@code pos}. */
    Optional<InstanceKind.DeployPoint> deployPoint(BlockPos pos) {
        Blueprint building = blueprint().orElse(null);
        if (building == null) return Optional.empty();
        return kind().stream().flatMap(kind -> kind.deployPoints().stream())
                .filter(point -> building.marker(point.at()).filter(marker -> building.place(marker, corner()).equals(pos)).isPresent()).findFirst();
    }

    /** Where the marker {@code name} of its building is; empty if there is none, or the building has not been read. */
    public Optional<BlockPos> place(String name) {
        return blueprint().flatMap(building -> building.marker(name).map(marker -> building.place(marker, corner())));
    }

    /** The way one faces at the marker {@code name}, as commands have it; south for one that does not say. */
    public Vec2 facing(String name) {
        return new Vec2(0, blueprint().flatMap(building -> building.marker(name)).map(Marker::yaw).orElse(0F));
    }

    /** The chunk its building begins at. */
    public ChunkPos corner() {
        return plot.corner(chunksWide, chunksDeep);
    }

    /** Whether {@code building} is as big as the one it was given its ground for. */
    boolean fits(Blueprint building) {
        return building.chunksWide() == chunksWide && building.chunksDeep() == chunksDeep;
    }

    /** The chunks its building is in. */
    public Stream<ChunkPos> chunks() {
        return around(0);
    }

    /** Those, and so many round them on every side. */
    Stream<ChunkPos> around(int margin) {
        return chunks(corner(), chunksWide, chunksDeep, margin);
    }

    static Stream<ChunkPos> chunks(ChunkPos corner, int wide, int deep, int margin) {
        return ChunkPos.rangeClosed(new ChunkPos(corner.x - margin, corner.z - margin), new ChunkPos(corner.x + wide - 1 + margin, corner.z + deep - 1 + margin));
    }

    /** Whether {@code pos} of {@code level} is on its ground: in it, or in the emptiness round it. */
    public boolean holds(ServerLevel level, BlockPos pos) {
        return level.dimension() == setting.dimension() && plot.holds(new ChunkPos(pos));
    }

    /** Whether {@code pos} is in the chunks its building is in, not in the emptiness round them. */
    boolean stands(BlockPos pos) {
        int x = (pos.getX() >> 4) - corner().x, z = (pos.getZ() >> 4) - corner().z;
        return x >= 0 && x < chunksWide && z >= 0 && z < chunksDeep;
    }

    /** Its building, if it has been read. */
    public Optional<Blueprint> blueprint() {
        return blueprint != null && blueprint.isDone() && !blueprint.isCompletedExceptionally() ? Optional.of(blueprint.join()) : Optional.empty();
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("id", id);
        tag.putString("kind", kind.toString());
        tag.putString("setting", setting.getSerializedName());
        tag.putIntArray("plot", new int[] {plot.x(), plot.z(), plot.wide(), plot.deep()});
        tag.putIntArray("chunks", new int[] {chunksWide, chunksDeep});
        tag.putString("phase", phase.getSerializedName());
        tag.putInt("empty", empty);
        if (opener != null) tag.putUUID("opener", opener);
        ListTag with = new ListTag(), on = new ListTag();
        squad.forEach(id -> with.add(NbtUtils.createUUID(id)));
        active.forEach(at -> on.add(StringTag.valueOf(at)));
        tag.put("squad", with);
        tag.put("active", on);
        if (stage != null) tag.put("stage", stage.save());
        return tag;
    }

    static Instance load(CompoundTag tag) {
        int[] plot = tag.getIntArray("plot"), chunks = tag.getIntArray("chunks");
        Setting setting = Setting.named(tag.getString("setting"));
        Instance instance = new Instance(tag.getInt("id"), ResourceLocation.parse(tag.getString("kind")), setting, new Plot(plot[0], plot[1], plot[2], plot[3]), chunks[0], chunks[1],
                Phase.CODEC.byName(tag.getString("phase"), Phase.STRIKING), tag.getInt("empty"), tag.hasUUID("opener") ? tag.getUUID("opener") : null);
        tag.getList("squad", Tag.TAG_INT_ARRAY).forEach(id -> instance.squad.add(NbtUtils.loadUUID(id)));
        tag.getList("active", Tag.TAG_STRING).forEach(at -> instance.active.add(at.getAsString()));
        if (tag.contains("stage")) instance.stage = Stage.load(tag.getCompound("stage"));
        return instance;
    }

    @Override
    public String toString() {
        return "#" + id + " (" + kind + ")";
    }
}
