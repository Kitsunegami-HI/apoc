package dev.apoc.facility.radiation;

import com.mojang.logging.LogUtils;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.reactor.ReactorData;
import dev.apoc.facility.reactor.Reactors;
import dev.apoc.facility.sea.SeaBlocks;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * What a radiation source's block entity data says, all of it optional: {@code radius}, how far it reaches (12 blocks
 * without it), and {@code strength}, the dose a second at its middle (10 without it). With {@code flare} it is not always
 * as strong: {@code quiet}, {@code rise}, {@code bright} and {@code fall} in ticks, and the {@code strength} at its
 * brightest ({@link Flare}). One with {@code radiator} is what is in the pipes of the radiator under it: it gives its dose
 * only while that is on, and that is warm by it ({@link #warmth}).
 *
 * <p>One that has a {@code glow} may have a {@code reactor}, too ({@link ReactorData}): it can blow up ({@link Reactors}), and what is done to it
 * before, and what has become of it after, counts for its dose here. What is found near it goes by the {@link #most} it has as it was built.
 *
 * <p>A client is told nothing of it. Only of one that flares and has a {@code glow} ({@link Glow}) it is told that, and when it
 * flares: enough for the light and the sound of it, and neither how far it reaches nor how strong it is.
 */
public class RadiationSourceBlockEntity extends BlockEntity {
    private static final Logger LOG = LogUtils.getLogger();
    private static final double RADIUS = 12, STRENGTH = 10;
    private static final double MAX_RADIUS = 128, MAX_STRENGTH = 1_000_000;
    /** What is left of its strength at the edge of its reach. */
    private static final double AT_THE_EDGE = 0.1;

    private double radius = RADIUS;
    private double strength = STRENGTH;
    /** Whether it is in the pipes of the radiator under it. */
    private boolean radiator;
    /** How it flares; null if it does not. */
    private @Nullable Flare flare;
    /** What its data says is to be seen and heard of it; and the same in the world, if it flares. Null for nothing. */
    private @Nullable Glow glow;
    private @Nullable Shown shown;
    /** How it blows up; null if it does not. */
    private @Nullable ReactorData reactor;

    /** On the client: those there are, for what is seen and heard of some. */
    public static final Set<RadiationSourceBlockEntity> SEEN = new ReferenceOpenHashSet<>();

    /** What is seen and heard of a source: when, and where in the world. */
    public record Shown(Flare flare, Glow glow) {}

    public RadiationSourceBlockEntity(BlockPos pos, BlockState state) {
        super(FacilityBlocks.RADIATION_SOURCE_ENTITY.get(), pos, state);
    }

    /** The dose someone at {@code pos} takes from it in a second, whatever stands between. */
    double at(Vec3 pos) {
        if (radiator && !flows()) return 0;
        if (reactor() != null && level instanceof ServerLevel server) {
            Reactors.Dose after = Reactors.dose(server, worldPosition);
            if (after != null) return after.at(pos, strength);
            return Mth.lerp(Reactors.course(server, worldPosition).share(server.getGameTime(), flare), strength, flare.strength()) * reaching(pos);
        }
        double now = flare == null || level == null ? strength : Mth.lerp(flare.share(level.getGameTime()), strength, flare.strength());
        return now * reaching(pos);
    }

    /** Whether the radiator under it is on. */
    private boolean flows() {
        BlockState under = level == null ? null : level.getBlockState(worldPosition.below());
        return under != null && under.is(SeaBlocks.RADIATOR) && under.getValue(PowerState.STATE) == PowerState.ON;
    }

    /** What part of the warmth of the radiator under it reaches {@code pos}, 0 if there is none that is on: all of it within a block and a half, none from where its dose ends. */
    double warmth(Vec3 pos) {
        if (!radiator || !flows()) return 0;
        double distance = pos.distanceTo(centre());
        return Math.clamp((radius - distance) / Math.max(0.5, radius - 1.5), 0, 1);
    }

    /** The most {@link #at} ever is there. */
    double most(Vec3 pos) {
        return (flare == null ? strength : Math.max(strength, flare.strength())) * reaching(pos);
    }

    /** How it blows up; null if it does not, for want of that or of a pit. */
    public @Nullable ReactorData reactor() {
        return shown == null ? null : reactor;
    }

    /** What is seen and heard of a {@link #reactor()}, in the world. */
    public Glow placedGlow() {
        return Objects.requireNonNull(shown).glow();
    }

    /** What is seen and heard of it; null for nothing: it does not flare, or does not ask for it. */
    public @Nullable Shown shown() {
        return shown;
    }

    private void show() {
        shown = flare == null || glow == null ? null : new Shown(flare, glow.placed(Vec3.atCenterOf(worldPosition), getBlockState().getValue(RadiationSourceBlock.FACING)));
    }

    /** It may be turned where it stands. */
    @Override
    @SuppressWarnings("deprecation")
    public void setBlockState(BlockState state) {
        super.setBlockState(state);
        show();
    }

    /** The middle of what gives it: the radiator's, for one in there. */
    private Vec3 centre() {
        return Vec3.atCenterOf(radiator ? worldPosition.below() : worldPosition);
    }

    /** What part of its strength reaches {@code pos}. */
    private double reaching(Vec3 pos) {
        double distance = pos.distanceTo(centre());
        return distance > radius ? 0 : 1 - (1 - AT_THE_EDGE) * distance / radius;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) RadiationSources.loaded(server, this);
        else SEEN.add(this);
    }

    /** Broken, or unloaded with its chunk. */
    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel server) RadiationSources.unloaded(server, this);
        else SEEN.remove(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (shown == null) return tag;
        CompoundTag when = flare.save();
        when.remove("strength");
        tag.put("flare", when);
        tag.put("glow", glow.save());
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return shown == null ? null : ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (radius != RADIUS) tag.putDouble("radius", radius);
        if (strength != STRENGTH) tag.putDouble("strength", strength);
        if (radiator) tag.putBoolean("radiator", true);
        if (flare != null) tag.put("flare", flare.save());
        if (glow != null) tag.put("glow", glow.save());
        if (reactor != null) tag.put("reactor", reactor.save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        radius = number(tag, "radius", RADIUS, 1, MAX_RADIUS);
        strength = number(tag, "strength", STRENGTH, 0, MAX_STRENGTH);
        radiator = tag.getBoolean("radiator");
        CompoundTag flares = tag.getCompound("flare");
        Flare read = Flare.of(flares, number(flares, "strength", strength, 0, MAX_STRENGTH));
        flare = read.round() == read.quiet() ? null : read;
        glow = !tag.contains("glow") ? null : Glow.CODEC.parse(NbtOps.INSTANCE, tag.get("glow"))
                .resultOrPartial(e -> LOG.warn("The glow of the radiation source at {} makes no sense: {}", worldPosition.toShortString(), e)).orElse(null);
        reactor = !tag.contains("reactor") ? null : ReactorData.CODEC.parse(NbtOps.INSTANCE, tag.get("reactor"))
                .resultOrPartial(e -> LOG.warn("The reactor of the radiation source at {} makes no sense: {}", worldPosition.toShortString(), e)).orElse(null);
        show();
    }

    private static double number(CompoundTag tag, String name, double otherwise, double least, double most) {
        double value = tag.contains(name, Tag.TAG_ANY_NUMERIC) ? tag.getDouble(name) : otherwise;
        return Double.isFinite(value) ? Math.clamp(value, least, most) : otherwise;
    }
}
