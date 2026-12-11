package dev.apoc.fx.client.gametest;

import dev.apoc.fx.client.light.LocalLight;
import dev.apoc.fx.client.light.LocalLights;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Development only: dim underground bunker corridor scenes for verifying {@link LocalLights} (red emergency corridor,
 * broken flickering overhead lamp, and zero wall bleed from an adjacent sealed room).
 */
final class LightScenes {
    static final int WAIT = 30;
    private static final Vec3 STAND = new Vec3(40.5, -59.0, 13.5);
    private static final List<LocalLight> SHOWN = new ArrayList<>();
    private static boolean registered;

    private LightScenes() {}

    static void clear() {
        SHOWN.clear();
    }

    /** Builds the enclosed dim bunker corridor and adjacent sealed side room. */
    static void build(ServerLevel level) {
        // 1. Adjacent sealed side room (x=33..37, y=-60..-56, z=5..14), completely sealed from the corridor at x=38.
        for (int x = 33; x <= 37; x++) {
            for (int z = 5; z <= 14; z++) {
                for (int y = -60; y <= -56; y++) {
                    boolean shell = x == 33 || z == 5 || z == 14 || y == -60 || y == -56;
                    level.setBlockAndUpdate(new BlockPos(x, y, z),
                            shell ? Blocks.DEEPSLATE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }

        // 2. Main enclosed corridor (x=38..42, y=-60..-56, z=0..21; interior x=39..41, y=-59..-57, z=1..20).
        for (int x = 38; x <= 42; x++) {
            for (int z = 0; z <= 21; z++) {
                boolean rib = z % 4 == 0;
                for (int y = -60; y <= -56; y++) {
                    boolean wall = x == 38 || x == 42 || z == 0 || z == 21;
                    boolean floorOrCeil = y == -60 || y == -56;
                    BlockState state;
                    if (wall || floorOrCeil) {
                        if (x == 38 && z >= 5 && z <= 14) {
                            state = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
                        } else if (rib) {
                            state = Blocks.GRAY_CONCRETE.defaultBlockState();
                        } else if (y == -60) {
                            state = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
                        } else if ((x + y + z) % 5 == 0) {
                            state = Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
                        } else {
                            state = Blocks.STONE_BRICKS.defaultBlockState();
                        }
                    } else {
                        state = Blocks.AIR.defaultBlockState();
                    }
                    level.setBlockAndUpdate(new BlockPos(x, y, z), state);
                }
            }
        }

        // Decorative iron-bar vent grates recessed into the concrete ribs on the east wall and ceiling.
        for (int z : new int[] {6, 14}) {
            level.setBlockAndUpdate(new BlockPos(42, -57, z), Blocks.IRON_BARS.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(43, -57, z), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(42, -58, z), Blocks.STONE_BRICKS.defaultBlockState());
        }
        level.setBlockAndUpdate(new BlockPos(40, -56, 7), Blocks.IRON_BARS.defaultBlockState());
        level.setBlockAndUpdate(new BlockPos(40, -55, 7), Blocks.DEEPSLATE_BRICKS.defaultBlockState());

        // 3. Subtle dim vanilla light blocks so wall textures remain legible without washing out local lights.
        placeDimLight(level, 40, -57, 4, 3);
        placeDimLight(level, 40, -57, 10, 4);
        placeDimLight(level, 40, -57, 16, 3);

        // 4. Armored stand inside the corridor to verify 3D entity illumination.
        ArmorStand stand = EntityType.ARMOR_STAND.create(level);
        if (stand != null) {
            stand.moveTo(STAND.x, STAND.y, STAND.z, 180, 0);
            stand.setShowArms(true);
            stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            stand.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            stand.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            stand.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
            stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            level.addFreshEntity(stand);
        }
    }

    private static void placeDimLight(ServerLevel level, int x, int y, int z, int levelVal) {
        Block block = Blocks.LIGHT;
        level.setBlockAndUpdate(new BlockPos(x, y, z), block.defaultBlockState().setValue(LightBlock.LEVEL, levelVal));
    }

    private static void ensureRegistered() {
        if (!registered) {
            LocalLights.register((partialTick, lights) -> SHOWN.forEach(lights));
            registered = true;
        }
    }

    private static void enterBasement() {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(18000);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
                p.teleportTo(level, 40.5, -59.0, 2.5, 0, 4);
            }
        });
    }

    /** Dim basement baseline with no LocalLights active. */
    static void baseline() {
        ensureRegistered();
        SHOWN.clear();
        enterBasement();
    }

    /** Single crimson emergency lamp in the corridor + a bright cyan lamp behind the solid wall at x=38. */
    static void redCorridor() {
        ensureRegistered();
        SHOWN.clear();
        enterBasement();
        SHOWN.add(LocalLight.point(new Vec3(40.5, -57.2, 11.5), 0xFF1810, 14f, 1.35f, 0.90f, 0.65f));
        // Sealed behind the 1-block wall at x=38: should produce zero cyan bleed in the main corridor.
        SHOWN.add(LocalLight.point(new Vec3(35.5, -57.5, 9.5), 0x00FFFF, 12f, 1.50f, 0.90f, 0.50f));
    }

    /** Broken cold-white overhead spotlight caught at its bright peak, plus a faint red lamp down the hall. */
    static void flickerOn() {
        ensureRegistered();
        SHOWN.clear();
        enterBasement();
        SHOWN.add(LocalLight.spot(new Vec3(40.5, -57.1, 7.5), new Vec3(0, -1, 0), 32f, 68f, 0xD4EEFF, 10f, 1.25f, 0.50f, 0.35f));
        SHOWN.add(LocalLight.point(new Vec3(40.5, -57.2, 17.5), 0xFF1A10, 10f, 0.95f, 0.85f, 0.50f));
    }

    /** Same setup with the broken overhead spotlight dropped into its dark trough. */
    static void flickerOff() {
        ensureRegistered();
        SHOWN.clear();
        enterBasement();
        SHOWN.add(LocalLight.spot(new Vec3(40.5, -57.1, 7.5), new Vec3(0, -1, 0), 32f, 68f, 0xD4EEFF, 10f, 0.05f, 0.50f, 0.35f));
        SHOWN.add(LocalLight.point(new Vec3(40.5, -57.2, 17.5), 0xFF1A10, 10f, 0.95f, 0.85f, 0.50f));
    }
}
