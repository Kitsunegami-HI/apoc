package dev.apoc.gear.client.gametest;

import static dev.apoc.gear.client.gametest.LoadoutScenes.GROUND;
import static dev.apoc.gear.client.gametest.LoadoutScenes.onServer;
import static dev.apoc.gear.client.gametest.LoadoutScenes.standAt;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.Pattern;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.Team;
import org.lwjgl.glfw.GLFW;

/**
 * Development only. -PgearScenes=faces for the inventory, worn and hand views.
 * -PgearScenes=faces_fit for just the layering checks. If guns and optics are present, also
 * compare actual helmet mounts raised and lowered, including a bare device on the head.
 */
final class FacewearScenes {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final List<Shot> SHOTS = new ArrayList<>();
    private static final List<ServerPlayer> ROW = new ArrayList<>();
    private static int frame;
    private static int ticks;

    private record Kit(ItemStack mask, ItemStack eyes, String head) {}
    private record Shot(String name, List<Kit> row, ItemStack held, float yaw) {}

    private FacewearScenes() {}

    static void start(boolean fitOnly) {
        List<ItemStack> stacks = ApocGear.allWearableStacks();
        MC.options.fov().set(33);
        if (!fitOnly) {
            for (int i = 0; i < stacks.size(); i += 4) {
                List<Kit> row = new ArrayList<>();
                for (var stack : stacks.subList(i, Math.min(stacks.size(), i + 4))) {
                    boolean eyes = GearSlot.EYES.accepts(stack);
                    row.add(new Kit(eyes ? ItemStack.EMPTY : stack, eyes ? stack : ItemStack.EMPTY, ""));
                }
                show("row_" + i / 4, row);
            }
        }
        ItemStack empty = ItemStack.EMPTY;
        show("mixed", List.of(
                new Kit(ApocGear.BALACLAVA.toStack(), ApocGear.TACTICAL_GOGGLES.toStack(), "minecraft:iron_helmet"),
                new Kit(ApocGear.HALF_RESPIRATOR.toStack(), ApocGear.WELDING_GOGGLES.toStack(), "minecraft:diamond_helmet"),
                new Kit(ApocGear.GP5_GAS_MASK.toStack(), ApocGear.ROUND_GLASSES.toStack(), "minecraft:iron_helmet"),
                new Kit(ApocGear.M50_GAS_MASK.toStack(), ApocGear.AVIATOR_GLASSES.toStack(), "")));
        if (BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("apoc_optics:quad"))) {
            boolean guns = BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("apoc_guns:combat_helmet"));
            String fast = guns ? "apoc_guns:combat_helmet" : "minecraft:iron_helmet";
            String emr = guns ? "apoc_guns:6b47_helmet" : "minecraft:diamond_helmet";
            if (guns) {
                show("armour", List.of(
                        new Kit(ApocGear.SHEMAGH.toStack(), ApocGear.AVIATOR_GLASSES.toStack(), "apoc_guns:altyn_helmet"),
                        new Kit(ApocGear.NEOPRENE_MASK.toStack(), ApocGear.SHOOTING_GLASSES.toStack(), "apoc_guns:maska_helmet"),
                        new Kit(ApocGear.GAS_MASK.toStack(), empty, fast),
                        new Kit(ApocGear.TACTICAL_RESPIRATOR.toStack(), ApocGear.TACTICAL_GOGGLES.toStack(), emr)));
            }
            for (boolean on : new boolean[] {false, true}) {
                show(on ? "down" : "up", List.of(
                        new Kit(ApocGear.M50_GAS_MASK.toStack(), empty, mount(fast, "quad", on)),
                        new Kit(ApocGear.GP5_GAS_MASK.toStack(), empty, mount(emr, "old_binocular", on)),
                        new Kit(ApocGear.GAS_MASK.toStack(), empty, mount("", "new_binocular", on)),
                        new Kit(ApocGear.HALF_RESPIRATOR.toStack(), ApocGear.TACTICAL_GOGGLES.toStack(), mount(fast, "thermal", on))));
                show(on ? "devices_on" : "devices_off", List.of(
                        new Kit(ApocGear.BALACLAVA.toStack(), ApocGear.WELDING_GOGGLES.toStack(), mount(emr, "white_phosphor", on)),
                        new Kit(ApocGear.TACTICAL_RESPIRATOR.toStack(), ApocGear.SHOOTING_GLASSES.toStack(), mount("", "old_monocular", on)),
                        new Kit(ApocGear.HOCKEY_MASK.toStack(), empty, mount(fast, "headlamp", on)),
                        new Kit(ApocGear.SHEMAGH.toStack(), ApocGear.TACTICAL_GOGGLES.toStack(), mount("", "quad", on))));
            }
        }
        if (!fitOnly) {
            for (var stack : stacks) {
                String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
                String pattern = Pattern.of(stack);
                SHOTS.add(new Shot("hand_" + id + (pattern == null ? "" : "_" + pattern), List.of(), stack, 0));
            }
        }
        onServer(viewer -> {
            var level = viewer.serverLevel();
            level.setDayTime(3800);
            var team = level.getScoreboard().addPlayerTeam("facewear");
            team.setNameTagVisibility(Team.Visibility.NEVER);
            for (int i = 0; i < 4; i++) {
                ServerPlayer actor = LoadoutScenes.mannequin(level, i, 1.5 - i, 4, 180);
                level.getScoreboard().addPlayerToTeam(actor.getScoreboardName(), team);
                ROW.add(actor);
            }
            standAt(viewer, 0, GROUND - .05, -.62, 0, 0);
        });
        SimpleContainer items = new SimpleContainer(36);
        for (int i = 0; i < stacks.size(); i++) items.setItem(i, stacks.get(i));
        var inv = MC.player.getInventory();
        MC.options.hideGui = false;
        MC.setScreen(new ContainerScreen(new ChestMenu(MenuType.GENERIC_9x4, 1199, inv, items, 4), inv, Component.literal("面部与眼部装备")));
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
        frame = -1;
    }

    private static void show(String name, List<Kit> row) {
        SHOTS.add(new Shot(name, row, ItemStack.EMPTY, 180));
        SHOTS.add(new Shot(name + "_side", row, ItemStack.EMPTY, 116));
    }

    private static String mount(String helmet, String device, boolean on) {
        if (helmet.isEmpty()) return "apoc_optics:" + device + "[apoc_optics:on=" + on + "]";
        return helmet + "[apoc_optics:mounted={id:\"apoc_optics:" + device + "\",components:{\"apoc_optics:on\":" + on + "}}]";
    }

    static void tick() {
        if (++ticks == 28 && frame < 0) MC.gui.getChat().clearMessages(true);
        if (ticks < (frame < 0 ? 45 : 15)) return;
        if (frame == SHOTS.size()) {
            MC.stop();
            return;
        }
        String name = frame < 0 ? "icons" : SHOTS.get(frame).name();
        Screenshot.grab(MC.gameDirectory, "faces_" + name + ".png", MC.getMainRenderTarget(),
                text -> LogUtils.getLogger().info("Facewear scene {}", text.getString()));
        if (frame < 0) MC.setScreen(null);
        ticks = 0;
        if (++frame == SHOTS.size()) return;
        Shot shot = SHOTS.get(frame);
        MC.options.hideGui = shot.held().isEmpty();
        if (!MC.options.hideGui) MC.options.fov().set(70);
        onServer(viewer -> dress(viewer, shot));
    }

    private static void dress(ServerPlayer viewer, Shot shot) {
        if (!shot.held().isEmpty()) {
            standAt(viewer, 0, GROUND + .2, -.62, 180, 11);
            viewer.setItemSlot(EquipmentSlot.MAINHAND, shot.held().copy());
            return;
        }
        for (int i = 0; i < ROW.size(); i++) {
            ServerPlayer p = ROW.get(i);
            float yaw = shot.yaw();
            p.teleportTo(viewer.serverLevel(), 1.5 - i, GROUND, i < shot.row().size() ? 4 : -8, yaw, 0);
            p.setYBodyRot(yaw);
            p.setYHeadRot(yaw);
            if (i >= shot.row().size()) continue;
            Kit kit = shot.row().get(i);
            ItemStack helmet = ItemStack.EMPTY;
            if (!kit.head().isEmpty()) {
                try {
                    var parsed = new ItemParser(viewer.registryAccess()).parse(new StringReader(kit.head()));
                    helmet = new ItemStack(parsed.item(), 1, parsed.components());
                } catch (CommandSyntaxException e) {
                    throw new IllegalStateException(kit.head(), e);
                }
            }
            LoadoutScenes.wear(viewer, p, EquipmentSlot.HEAD, helmet);
            Gear.of(p).set(GearSlot.FACE, kit.mask().copy());
            Gear.of(p).set(GearSlot.EYES, kit.eyes().copy());
        }
    }
}
