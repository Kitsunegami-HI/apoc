package dev.apoc.medical.gametest;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.client.MedicalKeys;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Severed;
import dev.apoc.medical.scan.Scan;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Screenshots of players short of an arm or a leg ({@link Severed}), dev only:
 * {@code ./gradlew :apoc-medical:runClient -PmedicalScenes=limbs} saves {@code run/screenshots/apoc-medical-limbs-<shot>.png}
 * and quits: others short of an arm, both, or a leg, bare and in armour, bleeding and seared; oneself in first person with
 * one hand and none, in armour, with mechanical limbs; the HUD and the medical screen, a health scanner's too. With
 * {@code -PmedicalSeed} and TaCZ and apoc-guns in it, their guns and armour.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class LimbScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "limbs".equals(System.getProperty("apoc.medical.scenes"));
    private static final int GROUND = -60;

    private record Shot(String name, Consumer<ServerPlayer> setup, CameraType camera, Consumer<Minecraft> open) {
        Shot(String name, Consumer<ServerPlayer> setup, CameraType camera) {
            this(name, setup, camera, mc -> {});
        }
    }

    private static final List<ServerPlayer> OTHERS = new ArrayList<>();
    private static final List<Shot> SHOTS = List.of(
            new Shot("others-arms-front", p -> {
                row(p);
                stand(p, 0.5, 5, 180, 12);
            }, CameraType.FIRST_PERSON),
            new Shot("others-arms-back", p -> stand(p, 0.5, -4, 0, 12), CameraType.FIRST_PERSON),
            new Shot("others-arms-near", p -> stand(p, -0.4, 3, 180, 14), CameraType.FIRST_PERSON),
            new Shot("others-legs-front", p -> stand(p, 0.5, 8.6, 180, 35), CameraType.FIRST_PERSON),
            new Shot("others-legs-side", p -> stand(p, 4.4, 6.2, 90, 28), CameraType.FIRST_PERSON),
            new Shot("others-legs-bleeding", p -> stand(p, -3.2, 5.4, 270, 32), CameraType.FIRST_PERSON),
            new Shot("own-right-arm", p -> {
                gone(p);
                lose(p, false, Part.RIGHT_ARM);
                p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
                p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
                p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
                stand(p, 0.5, 0.5, 200, 10);
            }, CameraType.FIRST_PERSON),
            new Shot("own-right-arm-front", p -> {}, CameraType.THIRD_PERSON_FRONT),
            new Shot("own-empty-hand", p -> p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY), CameraType.FIRST_PERSON),
            new Shot("own-seared", p -> {
                for (Part part : Part.ALL) Bodies.of(p).removeWound(part, Injuries.HEMORRHAGE);
                Bodies.of(p).addWound(Part.RIGHT_ARM, Injuries.BURN, 1);
                Bodies.of(p).addWound(Part.RIGHT_ARM, Injuries.STUMP_PAIN, 0.6f);
            }, CameraType.THIRD_PERSON_BACK),
            new Shot("own-pistol", p -> {
                lose(p, true, Part.LEFT_ARM);
                vest(p);
                p.setItemInHand(InteractionHand.MAIN_HAND, gun("tacz:glock_17"));
            }, CameraType.FIRST_PERSON),
            new Shot("own-pistol-front", p -> {}, CameraType.THIRD_PERSON_FRONT),
            new Shot("own-rifle-front", p -> p.setItemInHand(InteractionHand.MAIN_HAND, gun("tacz:ak47")), CameraType.THIRD_PERSON_FRONT),
            new Shot("own-left-handed-pistol", p -> {
                lose(p, true, Part.RIGHT_ARM);
                p.setItemInHand(InteractionHand.MAIN_HAND, gun("tacz:glock_17"));
            }, CameraType.FIRST_PERSON),
            new Shot("own-left-handed-pistol-front", p -> {}, CameraType.THIRD_PERSON_FRONT),
            new Shot("own-left-handed-pistol-back", p -> {}, CameraType.THIRD_PERSON_BACK),
            new Shot("own-left-handed-smg", p -> p.setItemInHand(InteractionHand.MAIN_HAND, gun("tacz:hk_mp5a5")), CameraType.FIRST_PERSON),
            new Shot("own-left-handed-smg-front", p -> {}, CameraType.THIRD_PERSON_FRONT),
            new Shot("own-leg-crawl", p -> lose(p, true, Part.LEFT_LEG), CameraType.THIRD_PERSON_BACK),
            new Shot("own-leg-crawl-front", p -> {}, CameraType.THIRD_PERSON_FRONT),
            new Shot("own-no-arms", p -> {
                lose(p, true, Part.LEFT_ARM, Part.RIGHT_ARM);
                p.setItemInHand(InteractionHand.MAIN_HAND, gun("tacz:glock_17"));
            }, CameraType.FIRST_PERSON),
            new Shot("own-no-arms-front", p -> {}, CameraType.THIRD_PERSON_FRONT),
            new Shot("mechanical-front", p -> {
                fit(p, Part.RIGHT_ARM, Part.LEFT_LEG);
                for (EquipmentSlot slot : EquipmentSlot.values()) if (slot.isArmor()) p.setItemSlot(slot, ItemStack.EMPTY);
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
            }, CameraType.THIRD_PERSON_FRONT),
            new Shot("mechanical-back", p -> {}, CameraType.THIRD_PERSON_BACK),
            new Shot("mechanical-hand", p -> p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY), CameraType.FIRST_PERSON),
            new Shot("mechanical-armour-front", p -> {
                fit(p, Part.LEFT_ARM, Part.RIGHT_ARM, Part.RIGHT_LEG);
                vest(p);
                p.setItemInHand(InteractionHand.MAIN_HAND, gun("tacz:ak47"));
            }, CameraType.THIRD_PERSON_FRONT),
            new Shot("mechanical-gun", p -> {}, CameraType.FIRST_PERSON),
            new Shot("mechanical-screen", p -> {}, CameraType.FIRST_PERSON, mc -> {
                MedicalKeys.scanned(Scan.of(mc.player.getId(), new Body()));
                mc.screen.mouseClicked(358, 111, 0);
            }),
            new Shot("screen", p -> {
                lose(p, false, Part.LEFT_ARM);
                p.getInventory().add(new ItemStack(MedicalItems.CAUTERY_IRON.get()));
                p.getInventory().add(new ItemStack(Items.TORCH, 5));
                p.getInventory().add(new ItemStack(MedicalItems.BANDAGE.get(), 3));
            }, CameraType.FIRST_PERSON, mc -> {
                MedicalKeys.scanned(Scan.of(mc.player.getId(), new Body()));
                // The left arm's row, in a window of 1600x900 at GUI scale 3.
                mc.screen.mouseClicked(358, 111, 0);
            }));

    private enum Stage { TITLE, LOADING, WARMING, WAITING, SHOOT, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index = -1;

    private LimbScenes() {}

    /**
     * Others to look at, by what they have lost: four on their feet, the right arm off and bleeding, seared, seared and in
     * armour, and both; and before them two crawling, a leg off and bleeding, and seared, in armour. Not with TaCZ there,
     * which does not let them in.
     */
    private static void row(ServerPlayer player) {
        other(player, "ArmBleeds", 0, 0.5, false, false, Part.RIGHT_ARM);
        other(player, "ArmSeared", 1, 0.5, true, false, Part.RIGHT_ARM);
        other(player, "ArmArmoured", 2, 0.5, true, true, Part.RIGHT_ARM);
        other(player, "NoArms", 3, 0.5, true, false, Part.LEFT_ARM, Part.RIGHT_ARM);
        other(player, "LegBleeds", 0.6, 6.2, false, false, Part.RIGHT_LEG);
        other(player, "LegSeared", 2.4, 6.2, true, true, Part.LEFT_LEG);
    }

    private static void other(ServerPlayer player, String name, double place, double z, boolean seared, boolean armoured, Part... limbs) {
        ServerPlayer other = HudScenes.mockPlayer(player.server, name);
        OTHERS.add(other);
        lose(other, seared, limbs);
        if (armoured) {
            other.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            other.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            other.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        }
        if (Severed.lostArms(other) < 2) other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
        other.teleportTo(player.serverLevel(), -2 + place * 1.6, GROUND, z, 0, 0);
        other.yBodyRot = other.yHeadRot = 0;
    }

    /** Nobody ticks the others, so nobody tells the client what they wear and hold. */
    private static void dress(ServerPlayer player) {
        for (ServerPlayer other : OTHERS) {
            List<Pair<EquipmentSlot, ItemStack>> worn = new ArrayList<>();
            for (EquipmentSlot slot : EquipmentSlot.values()) if (slot != EquipmentSlot.BODY) worn.add(Pair.of(slot, other.getItemBySlot(slot).copy()));
            player.connection.send(new ClientboundSetEquipmentPacket(other.getId(), worn));
        }
    }

    /** One of TaCZ's guns, loaded, if it is there ({@code -PmedicalSeed}); else a sword. */
    private static ItemStack gun(String id) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("tacz:modern_kinetic_gun"));
        if (item == Items.AIR) return new ItemStack(Items.IRON_SWORD);
        ItemStack gun = new ItemStack(item);
        CompoundTag tag = new CompoundTag();
        tag.putString("GunId", id);
        tag.putString("GunFireMode", "SEMI");
        tag.putInt("GunCurrentAmmoCount", 10);
        gun.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return gun;
    }

    /** apoc-guns' armour, if it is there. */
    private static void vest(ServerPlayer player) {
        String[] pieces = {"combat_helmet", "plate_carrier", "combat_pants_black", "combat_boots_black"};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < pieces.length; i++) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("apoc_guns", pieces[i]));
            if (item != Items.AIR) player.setItemSlot(slots[i], new ItemStack(item));
        }
    }

    private static void gone(ServerPlayer player) {
        for (ServerPlayer other : OTHERS) player.server.getPlayerList().remove(other);
        OTHERS.clear();
    }

    /** A whole body but for {@code limbs}, {@code seared} or bleeding. */
    private static void lose(ServerPlayer player, boolean seared, Part... limbs) {
        player.getFoodData().setFoodLevel(17);
        player.getFoodData().setSaturation(0);
        Body body = Bodies.of(player);
        body.removeWoundsIf((id, w) -> true);
        for (Part p : Part.ALL) {
            body.regrow(p);
            body.set(p, body.max(p));
        }
        for (Part p : limbs) Severed.sever(player, body, p);
        if (seared) for (Part p : limbs) body.removeWound(p, Injuries.HEMORRHAGE);
        Conditions.applyDebuffs(player);
        Bodies.apply(player, body);
    }

    /** A whole body with prosthetics for {@code limbs}. */
    private static void fit(ServerPlayer player, Part... limbs) {
        lose(player, true, limbs);
        for (Part p : limbs) Bodies.of(player).fit(p);
        Conditions.applyDebuffs(player);
        Bodies.apply(player, Bodies.of(player));
        Bodies.sync(player);
    }

    private static void stand(ServerPlayer player, double x, double z, float yaw, float pitch) {
        player.teleportTo(player.serverLevel(), x, GROUND, z, yaw, pitch);
    }

    @SubscribeEvent
    static void clientTick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    HudScenes.createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.guiScale().set(3);
                    mc.resizeDisplay();
                    stage = Stage.WARMING;
                    ticks = 0;
                }
            }
            case WARMING -> {
                if (++ticks >= 60) next(mc);
            }
            case WAITING -> {
                if (++ticks == 30) SHOTS.get(index).open().accept(mc);
                if (ticks == 20 && !OTHERS.isEmpty()) {
                    // Once more, for those the client had not met yet.
                    MinecraftServer server = mc.getSingleplayerServer();
                    java.util.UUID self = mc.player.getUUID();
                    server.execute(() -> dress(server.getPlayerList().getPlayer(self)));
                }
                if (ticks >= 45) {
                    mc.getToasts().clear();
                    mc.gui.getChat().clearMessages(false);
                    stage = Stage.SHOOT;
                }
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SHOOT) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-medical-limbs-" + SHOTS.get(index).name() + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-medical limb shot {}: {}", name, m.getString()));
        next(mc);
    }

    private static void next(Minecraft mc) {
        index++;
        ticks = 0;
        if (index >= SHOTS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-medical limb shots done");
            mc.stop();
            return;
        }
        Shot shot = SHOTS.get(index);
        if (mc.screen != null) mc.setScreen(null);
        mc.options.setCameraType(shot.camera());
        MinecraftServer server = mc.getSingleplayerServer();
        java.util.UUID self = mc.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(self);
            shot.setup().accept(player);
            dress(player);
        });
        stage = Stage.WAITING;
    }
}
