package dev.apoc.gear.client.gametest;

import static dev.apoc.gear.client.gametest.LoadoutScenes.GROUND;
import static dev.apoc.gear.client.gametest.LoadoutScenes.onServer;
import static dev.apoc.gear.client.gametest.LoadoutScenes.standAt;

import com.mojang.logging.LogUtils;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.Pattern;
import dev.apoc.gear.ground.GroundBackpackEntity;
import dev.apoc.gear.ground.GroundBackpacks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.scores.Team;
import org.lwjgl.glfw.GLFW;

/**
 * -PgearScenes=carriers photographs every look in hand, on a wearer and as a placed pack.
 * -PgearScenes=carriers_fit runs the layering and ground checks. Include apoc-guns to use
 * the actual vests and camouflage models. No such dependency for the standalone scene.
 */
final class CarrierScenes {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final List<Shot> SHOTS = new ArrayList<>();
    private static final List<ServerPlayer> CAST = new ArrayList<>();
    private static final List<GroundBackpackEntity> BAGS = new ArrayList<>();
    private static int frame = -1;
    private static int ticks;

    private record Outfit(ItemStack rig, ItemStack pack, ItemStack chest) {}
    private record Shot(String name, List<Outfit> row, float yaw, boolean ground, boolean night, ItemStack held) {}

    private CarrierScenes() {}

    static void start(boolean fitsOnly) {
        var all = ApocGear.allCarrierStacks();
        var rigs = all.stream().filter(s -> Carrier.is(s, Carrier.Kind.RIG)).toList();
        var packs = all.stream().filter(s -> Carrier.is(s, Carrier.Kind.BACKPACK)).toList();
        if (!fitsOnly) {
            rows(rigs, "rig", false);
            rows(packs, "pack", false);
        }
        List<Outfit> outfits = new ArrayList<>();
        for (String name : List.of("", "minecraft:iron_chestplate", "minecraft:netherite_chestplate",
                "soft_vest", "module_3m", "6b2_vest", "police_vest", "press_vest", "6b23_armor",
                "jpc_carrier", "plate_carrier", "slick_carrier", "6b45_armor", "iotv_armor", "heavy_armor",
                "black_fox_armor", "kirara_armor", "juggernaut_plate_armor", "ghillie_jacket", "sniper_cloak",
                "vyacheslav_grenadier_armor", "anton_recon_carrier", "nikita_assault_carrier", "red_phosphorus_6b23")) {
            ItemStack chest = ItemStack.EMPTY;
            if (!name.isEmpty()) {
                ResourceLocation id = name.contains(":") ? ResourceLocation.parse(name)
                        : ResourceLocation.fromNamespaceAndPath("apoc_guns", name);
                if (!BuiltInRegistries.ITEM.containsKey(id)) continue;
                chest = new ItemStack(BuiltInRegistries.ITEM.get(id));
            }
            int i = outfits.size();
            ItemStack rig = rigs.get(i % rigs.size());
            ItemStack pack = packs.get(i % packs.size());
            if (i >= 12) {
                rig = switch (i % 3) {
                    case 0 -> ApocGear.RIG_6SH117.toStack();
                    case 1 -> ApocGear.SMERSH_RIG.toStack();
                    default -> ApocGear.ALPHA_RIG.toStack();
                };
                pack = switch (i % 3) {
                    case 0 -> Pattern.in(ApocGear.TRIZIP_PACK.toStack(), "camo");
                    case 1 -> ApocGear.HIKING_PACK.toStack();
                    default -> ApocGear.RAID_PACK.toStack();
                };
            }
            outfits.add(new Outfit(rig, pack, chest));
            LogUtils.getLogger().info("Carrier fit {}: {} {}", i, name, ApocGear.rigFit(chest));
        }
        for (int i = 0; i < outfits.size(); i += 3) {
            var row = outfits.subList(i, Math.min(i + 3, outfits.size()));
            for (int yaw : List.of(180, 98, 0)) {
                SHOTS.add(new Shot("fit_" + i / 3 + "_" + yaw, row, yaw, false, false, ItemStack.EMPTY));
            }
        }
        SHOTS.add(new Shot("reflector", List.of(new Outfit(ApocGear.HIGH_VIS_VEST.toStack(), ItemStack.EMPTY, ItemStack.EMPTY),
                new Outfit(ApocGear.POLICE_RIG.toStack(), ItemStack.EMPTY, ItemStack.EMPTY),
                new Outfit(ApocGear.HIGH_VIS_VEST.toStack(), ApocGear.DAYPACK.toStack(), ItemStack.EMPTY)), 180, false, true, ItemStack.EMPTY));
        rows(packs, "ground", true);
        if (!fitsOnly) {
            for (var stack : all) {
                String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
                String pattern = Pattern.of(stack);
                SHOTS.add(new Shot("hand_" + id + (pattern == null ? "" : "_" + pattern), List.of(), 0, false, false, stack));
            }
        }
        onServer(viewer -> {
            var level = viewer.serverLevel();
            level.setDayTime(4600);
            var team = level.getScoreboard().addPlayerTeam("carriers");
            team.setNameTagVisibility(Team.Visibility.NEVER);
            for (int x = -6; x <= 6; x++) {
                for (int z = -2; z <= 7; z++) {
                    level.setBlock(new BlockPos(x, (int) GROUND - 1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                }
            }
            for (int i = 0; i < 3; i++) {
                ServerPlayer actor = LoadoutScenes.mannequin(level, i, 1.12 - 1.12 * i, 4, 180);
                level.getScoreboard().addPlayerToTeam(actor.getScoreboardName(), team);
                CAST.add(actor);
            }
            standAt(viewer, 0, GROUND, -.36, 0, 8);
        });
        SimpleContainer box = new SimpleContainer(36);
        for (int i = 0; i < all.size(); i++) box.setItem(i, all.get(i));
        var inv = MC.player.getInventory();
        MC.options.fov().set(30);
        MC.options.hideGui = false;
        MC.setScreen(new ContainerScreen(new ChestMenu(MenuType.GENERIC_9x4, 1200, inv, box, 4), inv, Component.literal("胸挂与背包")));
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
    }

    private static void rows(List<ItemStack> stacks, String label, boolean ground) {
        for (int i = 0; i < stacks.size(); i += 3) {
            var row = stacks.subList(i, Math.min(i + 3, stacks.size())).stream()
                    .map(s -> Carrier.is(s, Carrier.Kind.RIG) ? new Outfit(s, ItemStack.EMPTY, ItemStack.EMPTY)
                            : new Outfit(ItemStack.EMPTY, s, ItemStack.EMPTY)).toList();
            int yaw = ground ? 0 : label.equals("rig") ? 180 : 0;
            SHOTS.add(new Shot(label + "_" + i / 3, row, yaw, ground, false, ItemStack.EMPTY));
            if (ground) SHOTS.add(new Shot(label + "_" + i / 3 + "_side", row, 46, true, false, ItemStack.EMPTY));
        }
    }

    static void tick() {
        if (frame >= 0 && frame < SHOTS.size() && MC.level != null) {
            // Remote players otherwise turn their torsos toward the previous shot's position.
            float yaw = SHOTS.get(frame).yaw();
            for (var actor : MC.level.players()) {
                if (actor == MC.player) continue;
                actor.yBodyRot = actor.yBodyRotO = yaw;
                actor.setYHeadRot(yaw);
                actor.yHeadRotO = yaw;
            }
        }
        if (++ticks == 22 && frame < 0) MC.gui.getChat().clearMessages(true);
        // Time updates reach the client every 20 ticks. Let the shader exposure settle on both transitions.
        boolean lightChange = frame >= 0 && frame < SHOTS.size() && (SHOTS.get(frame).night()
                || (frame > 0 && SHOTS.get(frame - 1).night()));
        if (ticks < (frame < 0 ? 42 : lightChange ? 55 : 15)) return;
        if (frame == SHOTS.size()) {
            MC.stop();
            return;
        }
        String name = frame < 0 ? "icons" : SHOTS.get(frame).name();
        Screenshot.grab(MC.gameDirectory, "carriers_" + name + ".png", MC.getMainRenderTarget(),
                text -> LogUtils.getLogger().info("Carrier scene {}", text.getString()));
        if (frame < 0) MC.setScreen(null);
        ticks = 0;
        if (++frame == SHOTS.size()) return;
        Shot shot = SHOTS.get(frame);
        MC.options.hideGui = shot.held().isEmpty();
        if (!MC.options.hideGui) MC.options.fov().set(70);
        onServer(viewer -> arrange(viewer, shot));
    }

    private static void arrange(ServerPlayer viewer, Shot shot) {
        var level = viewer.serverLevel();
        BAGS.forEach(GroundBackpackEntity::discard);
        BAGS.clear();
        if (!shot.held().isEmpty()) {
            standAt(viewer, 0, GROUND, -.36, -90, 14);
            viewer.setItemSlot(EquipmentSlot.MAINHAND, shot.held().copy());
            return;
        }
        level.setDayTime(shot.night() ? 18000 : 4600);
        standAt(viewer, 0, GROUND, -.36, 0, shot.ground() ? 16 : 8);
        for (int i = 0; i < CAST.size(); i++) {
            ServerPlayer actor = CAST.get(i);
            double x = ((shot.row().size() - 1) * .5 - i) * 1.1;
            boolean show = !shot.ground() && i < shot.row().size();
            actor.teleportTo(level, x, GROUND, show ? 4 : -9, shot.yaw(), 0);
            actor.setYBodyRot(shot.yaw());
            actor.setYHeadRot(shot.yaw());
            if (i >= shot.row().size()) continue;
            Outfit kit = shot.row().get(i);
            if (show) {
                LoadoutScenes.wear(viewer, actor, EquipmentSlot.CHEST, kit.chest().copy());
                Gear.of(actor).set(GearSlot.RIG, kit.rig().copy());
                Gear.of(actor).set(GearSlot.BACKPACK, kit.pack().copy());
            } else {
                GroundBackpackEntity bag = new GroundBackpackEntity(GroundBackpacks.TYPE.get(), level);
                bag.moveTo(x, GROUND, 4, shot.yaw(), 0);
                bag.setBackpack(kit.pack().copy());
                level.addFreshEntity(bag);
                BAGS.add(bag);
            }
        }
    }
}
