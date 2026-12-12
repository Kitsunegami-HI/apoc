package dev.apoc.facility.medical;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;

/**
 * A wrecked ambulance, 2 cells wide, 3 high (it stands 2.75 blocks) and 5 long: a cab with a short hood and the patient
 * box behind it. Its art is drawn whole and cut into its cells by tools/art (medical_facility_kit.py, vehicle.py).
 */
public final class AmbulanceBlock extends WreckVehicleBlock {
    public static final MapCodec<AmbulanceBlock> CODEC = simpleCodec(AmbulanceBlock::new);
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 29);
    /** Hood, cab and box, down to the ground so nothing goes under it; in pixels, across, up, back from the nose. */
    private static final List<AABB> BODY = List.of(
            new AABB(1, 0, 0, 31, 20, 16),
            new AABB(1, 0, 16, 31, 36, 34),
            new AABB(0, 0, 34, 32, 44, 80));

    public AmbulanceBlock(Properties properties) {
        super(2, 3, 5, BODY, properties);
    }

    @Override
    protected IntegerProperty part() {
        return PART;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }
}
