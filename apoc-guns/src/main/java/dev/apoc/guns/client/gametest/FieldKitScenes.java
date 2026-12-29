package dev.apoc.guns.client.gametest;

import static dev.apoc.guns.client.gametest.ArmourScenes.GROUND;
import static dev.apoc.guns.client.gametest.ArmourScenes.onServer;
import static dev.apoc.guns.client.gametest.ArmourScenes.standAt;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.armour.Pattern;
import dev.apoc.lib.service.GearQuery;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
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
 * -PgunsScenes=field: compare inventory, hand and worn kit. With gear and optics installed,
 * also test the actual slots and mounts. Use field_fit for just the combinations.
 */
final class FieldKitScenes {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final List<ServerPlayer> CAST = new ArrayList<>();
    private static final List<Shot> SHOTS = new ArrayList<>();
    private static final List<String> HEAD = List.of("bump_helmet", "riot_helmet", "steel_helmet",
            "kevlar_helmet", "press_helmet", "6b47_helmet", "combat_helmet", "exfil_helmet", "mich_helmet",
            "zsh_helmet", "bastion_helmet", "altyn_helmet", "maska_helmet");
    private static final List<String> BODY = List.of("soft_vest", "module_3m", "6b2_vest", "police_vest",
            "press_vest", "6b23_armor", "jpc_carrier", "plate_carrier", "6b45_armor", "slick_carrier",
            "iotv_armor", "heavy_armor");
    private static final List<String> CAMO = List.of("ghillie_hood", "ghillie_jacket", "ghillie_pants",
            "ghillie_boots", "sniper_hood", "sniper_cloak", "sniper_pants");
    private static final List<String> BIOMES = List.of("", "desert", "snow");
    private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST,
            EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private static int ticks;
    private static int frame = -1;

    private record Shot(String key, int row, int yaw, boolean gear, String mount, ItemStack hand) {}

    private FieldKitScenes() {}

    static void start(boolean fitsOnly) {
        List<ItemStack> all = new ArrayList<>();
        for (String id : HEAD) all.add(piece(id, ""));
        for (String id : BODY) all.add(piece(id, ""));
        for (String id : CAMO) for (String pat : BIOMES) all.add(piece(id, pat));
        boolean combined = BuiltInRegistries.ITEM.containsKey(id("apoc_gear", "m50_gas_mask"));
        boolean optics = BuiltInRegistries.ITEM.containsKey(id("apoc_optics", "quad"));
        for (int row = 0; row < 7; row++) {
            for (int yaw : List.of(180, 105, 0)) {
                if (!fitsOnly) shot("worn", row, yaw, false, "");
                if (combined) shot("fit", row, yaw, true, "");
            }
            if (combined && optics) {
                for (String state : List.of("up", "down")) {
                    shot(state, row, 180, true, state);
                    shot(state, row, 113, true, state);
                }
            }
        }
        if (!fitsOnly) for (ItemStack stack : all) {
            String key = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            String pat = Pattern.of(stack);
            SHOTS.add(new Shot("hand_" + key + (pat == null ? "" : "_" + pat), -1, 0, false, "", stack));
        }
        onServer(viewer -> {
            var level = viewer.serverLevel();
            level.setDayTime(4800);
            var team = level.getScoreboard().addPlayerTeam("armour_kit");
            team.setNameTagVisibility(Team.Visibility.NEVER);
            for (int i = 0; i < 3; i++) {
                var actor = ArmourScenes.spawnMannequin(level, i, 1.14 - 1.14 * i, 4, 180);
                level.getScoreboard().addPlayerToTeam(actor.getScoreboardName(), team);
                CAST.add(actor);
            }
            standAt(viewer, 0, GROUND, -.35, 0, 6);
        });
        var box = new SimpleContainer(54);
        for (int i = 0; i < all.size(); i++) box.setItem(i, all.get(i));
        MC.options.fov().set(30);
        MC.options.hideGui = false;
        MC.setScreen(new ContainerScreen(new ChestMenu(MenuType.GENERIC_9x6, 1201, MC.player.getInventory(), box, 6),
                MC.player.getInventory(), Component.literal("头盔、防弹衣与伪装")));
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
    }

    private static void shot(String view, int row, int yaw, boolean gear, String mount) {
        SHOTS.add(new Shot(view + "_" + row + "_" + yaw, row, yaw, gear, mount, ItemStack.EMPTY));
    }

    static void tick() {
        if (frame >= 0 && frame < SHOTS.size() && MC.level != null) {
            int yaw = SHOTS.get(frame).yaw();
            for (var actor : MC.level.players()) {
                if (actor == MC.player) continue;
                actor.yBodyRot = actor.yBodyRotO = yaw;
                actor.setYHeadRot(yaw);
                actor.yHeadRotO = yaw;
            }
        }
        if (++ticks == 24 && frame < 0) MC.gui.getChat().clearMessages(true);
        if (ticks < (frame < 0 ? 45 : 14)) return;
        if (frame == SHOTS.size()) {
            MC.stop();
            return;
        }
        String key = frame < 0 ? "icons" : SHOTS.get(frame).key();
        Screenshot.grab(MC.gameDirectory, "field_" + key + ".png", MC.getMainRenderTarget(),
                text -> LogUtils.getLogger().info("Field kit {}", text.getString()));
        if (frame < 0) MC.setScreen(null);
        ticks = 0;
        if (++frame == SHOTS.size()) return;
        Shot s = SHOTS.get(frame);
        MC.options.hideGui = s.hand().isEmpty();
        if (!MC.options.hideGui) MC.options.fov().set(70);
        onServer(viewer -> dress(viewer, s));
    }

    private static ResourceLocation id(String mod, String name) {
        return ResourceLocation.fromNamespaceAndPath(mod, name);
    }

    private static ItemStack piece(String name, String pat) {
        var piece = new ItemStack(BuiltInRegistries.ITEM.get(ApocGuns.id(name)));
        return pat.isEmpty() ? piece : Pattern.in(piece, pat);
    }

    private static void dress(ServerPlayer viewer, Shot s) {
        if (!s.hand().isEmpty()) {
            standAt(viewer, 0, GROUND, -.35, -90, 12);
            viewer.setItemSlot(EquipmentSlot.MAINHAND, s.hand().copy());
            return;
        }
        int row = s.row();
        boolean full = row >= 5;
        standAt(viewer, 0, GROUND, full ? -.37 : -.03, 0, full ? 9 : 3);
        for (int i = 0; i < 3; i++) {
            var actor = CAST.get(i);
            int index = row * 3 + i;
            String head = full ? CAMO.get(row == 5 ? 0 : 4) : HEAD.get(index >= 13 ? index - 2 : index);
            String body = full ? CAMO.get(row == 5 ? 1 : 5) : BODY.get(index >= 12 ? 11 : index);
            String pat = full ? BIOMES.get(i) : "";
            ItemStack helmet = piece(head, pat);
            if (!s.mount().isEmpty()) {
                String device = List.of("quad", "thermal", "old_binocular").get(i);
                String opts = "apoc_optics:mounted={id:\"apoc_optics:" + device
                        + "\",components:{\"apoc_optics:on\":" + s.mount().equals("down") + "}}";
                String spec = "apoc_guns:" + head + "[" + opts + (pat.isEmpty() ? "" : ",apoc_guns:pattern=\"" + pat + "\"") + "]";
                try {
                    var parsed = new ItemParser(viewer.registryAccess()).parse(new StringReader(spec));
                    helmet = new ItemStack(parsed.item(), 1, parsed.components());
                } catch (CommandSyntaxException e) {
                    throw new IllegalArgumentException(spec, e);
                }
            }
            List<ItemStack> outfit = List.of(helmet, piece(body, pat),
                    full ? piece(row == 5 ? "ghillie_pants" : "sniper_pants", pat) : piece("combat_pants_tan", ""),
                    row == 5 ? piece("ghillie_boots", pat) : piece("jungle_boots", ""));
            var gear = GearQuery.get();
            gear.takeOff(actor);
            actor.teleportTo(viewer.serverLevel(), 1.15 - i * 1.15, GROUND, 4, s.yaw(), 0);
            actor.setYBodyRot(s.yaw());
            actor.setYHeadRot(s.yaw());
            List<Pair<EquipmentSlot, ItemStack>> eq = new ArrayList<>();
            for (int k = 0; k < SLOTS.size(); k++) {
                actor.setItemSlot(SLOTS.get(k), outfit.get(k));
                eq.add(Pair.of(SLOTS.get(k), outfit.get(k).copy()));
            }
            viewer.connection.send(new ClientboundSetEquipmentPacket(actor.getId(), eq));
            if (s.gear()) {
                boolean shield = head.equals("altyn_helmet") || head.equals("maska_helmet");
                if (shield) {
                    wear(actor, GearQuery.FACE, "shemagh");
                    wear(actor, GearQuery.EYES, "aviator_glasses");
                } else if (i == 1) {
                    wear(actor, GearQuery.FACE, "half_respirator");
                    wear(actor, GearQuery.EYES, "tactical_goggles");
                } else wear(actor, GearQuery.FACE, i == 0 ? "m50_gas_mask" : "gp5_gas_mask");
                wear(actor, GearQuery.RIG, List.of("6sh117_rig", "d3crm_rig", "smersh_rig").get(i));
                wear(actor, GearQuery.BACKPACK, List.of("trizip_pack", "mbss_pack", "raid_pack").get(i));
            }
            gear.changed(actor);
        }
    }

    private static void wear(ServerPlayer actor, int slot, String name) {
        ItemStack item = new ItemStack(BuiltInRegistries.ITEM.get(id("apoc_gear", name)));
        if (item.isEmpty() || !GearQuery.get().putOn(actor, slot, item).isEmpty()) {
            throw new IllegalStateException("Cannot equip " + name);
        }
    }
}
