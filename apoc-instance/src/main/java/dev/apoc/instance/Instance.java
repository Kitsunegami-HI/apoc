package dev.apoc.instance;

import dev.apoc.instance.blueprint.Blueprint;
import dev.apoc.instance.world.Plot;
import dev.apoc.instance.world.Setting;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.ChunkPos;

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

    // Not saved: how far it has got in its phase.
    CompletableFuture<Blueprint> blueprint;
    Work work;
    final long began = System.nanoTime();
    final List<Runnable> whenOpen = new ArrayList<>();

    /** What is being done in a phase; once a tick until it says it is done. */
    interface Work {
        boolean done();
    }

    Instance(int id, ResourceLocation kind, Setting setting, Plot plot, int chunksWide, int chunksDeep, Phase phase, int empty) {
        this.id = id;
        this.kind = kind;
        this.setting = setting;
        this.plot = plot;
        this.chunksWide = chunksWide;
        this.chunksDeep = chunksDeep;
        this.phase = phase;
        this.empty = empty;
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
        return tag;
    }

    static Instance load(CompoundTag tag) {
        int[] plot = tag.getIntArray("plot"), chunks = tag.getIntArray("chunks");
        Setting setting = tag.getString("setting").equals(Setting.INDOORS.getSerializedName()) ? Setting.INDOORS : Setting.OPEN_AIR;
        return new Instance(tag.getInt("id"), ResourceLocation.parse(tag.getString("kind")), setting, new Plot(plot[0], plot[1], plot[2], plot[3]), chunks[0], chunks[1],
                Phase.CODEC.byName(tag.getString("phase"), Phase.STRIKING), tag.getInt("empty"));
    }

    @Override
    public String toString() {
        return "#" + id + " (" + kind + ")";
    }
}
