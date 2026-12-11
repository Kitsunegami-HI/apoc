package dev.apoc.facility.client;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.light.LampBlock;
import dev.apoc.facility.light.LampBlockEntity;
import dev.apoc.facility.light.LampKind;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.fx.client.beam.LightBeam;
import dev.apoc.fx.client.beam.LightBeams;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** The beams one sees coming from the searchlights that are on, drawn by apoc-fx. */
@EventBusSubscriber(modid = ApocFacility.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SearchlightBeams {
    private static final int COLOR = 0xFFF2D6;
    private static final float STRENGTH = 0.9f;
    /** Its radius at the lens, and how much wider it is a block further on. */
    private static final float LENS = 0.3f, WIDENING = 0.085f;
    /** From the middle of the lamp to its glass: the model's. */
    private static final double FRONT = 5.2 / 16;
    /** A beam dies away over its last part, and should not before what it falls on: it goes on this many times as far. */
    private static final double BEYOND = 1.5;
    /** Ticks until a beam is worked out anew: a wall may have come or gone. */
    private static final int LASTS = 20;

    /** A beam, when it was worked out, and for which state of its lamp. */
    private record Known(LightBeam beam, long at, BlockState state) {}

    private static final Map<LampBlockEntity, Known> KNOWN = new IdentityHashMap<>();

    private SearchlightBeams() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> LightBeams.register(SearchlightBeams::collect));
    }

    private static void collect(float partialTick, Consumer<LightBeam> beams) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        // Whatever is left over from another level goes; the lamps of this one leave by themselves.
        LampBlockEntity.SEEN.removeIf(lamp -> lamp.isRemoved() || lamp.getLevel() != level);
        KNOWN.keySet().retainAll(LampBlockEntity.SEEN);
        long now = level.getGameTime();
        for (LampBlockEntity lamp : LampBlockEntity.SEEN) {
            BlockState state = lamp.getBlockState();
            if (!(state.getBlock() instanceof LampBlock block) || block.kind() != LampKind.SEARCHLIGHT || state.getValue(PowerState.STATE) != PowerState.ON) continue;
            if (!lamp.getBlockPos().closerToCenterThan(eye, LightBeam.FAR)) continue;
            Known known = KNOWN.get(lamp);
            if (known == null || known.state() != state || now - known.at() >= LASTS || now < known.at()) {
                known = new Known(of(level, lamp, state.getValue(PowerStateBlock.FACING)), now, state);
                KNOWN.put(lamp, known);
            }
            beams.accept(known.beam());
        }
    }

    private static LightBeam of(Level level, LampBlockEntity lamp, Direction facing) {
        LampKind.Beam beam = LampKind.Beam.of(level, lamp.getBlockPos(), facing);
        Vec3 from = LampKind.Beam.lens(lamp.getBlockPos()).add(Vec3.atLowerCornerOf(facing.getNormal()).scale(FRONT));
        double length = beam.hit() == null ? LampKind.RANGE : beam.hit().getLocation().distanceTo(from) * BEYOND;
        return new LightBeam(from, from.add(beam.way().scale(length)), LENS, LENS + (float) length * WIDENING, COLOR, STRENGTH);
    }
}
