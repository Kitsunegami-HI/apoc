package dev.apoc.medical.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.service.Skills;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalClientConfig;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.client.BodyFigure;
import dev.apoc.medical.client.ClientTreatment;
import dev.apoc.medical.client.MedicalKeys;
import dev.apoc.medical.client.MedicalScreen;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Lying;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.SurgeryBedBlock;
import dev.apoc.medical.infection.Infection;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.miasma.PurifyingLampBlock;
import dev.apoc.medical.miasma.PurifyingLampBlockEntity;
import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiButton;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the medical screen (#135) with {@code ./gradlew :apoc-medical:runClient
 * -PmedicalScenes=screen}, in Chinese, in a superflat world: the inventory with its button; the screen opened by it, on
 * the picked chest and on a disabled leg, then in the colour-blind colours, with the server refusing something; a bandage
 * dragged over a part it does not go on and one it does; it being used; someone else's wounds, by the key with them in
 * the crosshairs; the smallest windows, in English too; a health scanner being used on them and what it found; lying
 * on a surgery bed, operating there, how it looks, and someone else lying there; and one's own while downed.
 * Driven as a player would (key, mouse), against the single player server. Pictures go to
 * {@code run/screenshots/apoc-medical-screen-<shot>.png}; then the client quits.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class ScreenScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String SCENES = System.getProperty("apoc.medical.scenes", "");
    private static final boolean ENABLED = SCENES.equals("screen") || SCENES.equals("lamp") || SCENES.equals("geiger") || SCENES.equals("desperate") || SCENES.equals("advice");
    /** Ticks to let things settle, and to wait for anything before giving up on the run. */
    private static final int SETTLE = 20, PATIENCE = 600;
    private static final int GROUND = -60;
    /** The bandages' place in the inventory, as a cell of the screen's grid (the hotbar's first). */
    private static final int BANDAGES = 27;
    /** Where the surgery bed goes, beside the player: its foot, its head to the south. */
    private static final BlockPos BED = new BlockPos(1, GROUND, 0);

    /** What to do, what to wait for then, and the picture to take once it has settled (null for none). */
    private record Step(Consumer<Minecraft> act, Predicate<Minecraft> ready, @Nullable String shot) {}

    private static final List<Step> SCREEN = List.of(
            new Step(mc -> {}, mc -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                }
                return mc.screen instanceof TitleScreen && mc.getOverlay() == null;
            }, null),
            new Step(mc -> language(mc, "zh_cn"), mc -> mc.getOverlay() == null, null),
            new Step(HudScenes::createWorld, mc -> mc.player != null && mc.level != null && mc.getSingleplayerServer() != null, null),
            new Step(mc -> {
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                window(mc, 1600, 900, 3);
                onServer(mc, ScreenScenes::kit);
            }, mc -> mc.screen == null, null),
            new Step(mc -> mc.setScreen(new InventoryScreen(mc.player)), mc -> mc.screen instanceof InventoryScreen, "inventory"),
            new Step(mc -> {
                AbstractWidget button = widget(mc, "InventoryButton");
                mc.screen.mouseClicked(button.getX() + 5, button.getY() + 5, 0);
            }, mc -> mc.screen instanceof MedicalScreen, "own"),
            new Step(mc -> click(mc, figure(mc).rectOf(Part.LEFT_LEG)), mc -> true, "leg"),
            new Step(mc -> MedicalClientConfig.BODY_HUD_COLOR_BLIND.set(true), mc -> true, "color-blind"),
            new Step(mc -> MedicalClientConfig.BODY_HUD_COLOR_BLIND.set(false), mc -> true, null),
            new Step(mc -> onServer(mc, p -> p.displayClientMessage(Component.translatable("apoc_medical.drug.already_on"), true)), mc -> true, "refused"),
            new Step(mc -> drag(mc, Part.HEAD), mc -> true, "drag-denied"),
            new Step(mc -> drag(mc, Part.ABDOMEN), mc -> true, "drag-ok"),
            new Step(mc -> release(mc, Part.ABDOMEN), mc -> ClientTreatment.use(mc.player.getId()) != null, "using"),
            new Step(mc -> {
                mc.screen.onClose();
                onServer(mc, ScreenScenes::medic);
            }, mc -> mc.screen == null && mc.crosshairPickEntity != null, null),
            new Step(mc -> KeyMapping.click(MedicalKeys.OPEN.getKey()), mc -> mc.screen instanceof MedicalScreen, "other"),
            new Step(mc -> {
                mc.screen.onClose();
                window(mc, 960, 540, 2);
            }, mc -> mc.screen == null, null),
            new Step(mc -> KeyMapping.click(MedicalKeys.OPEN.getKey()), mc -> mc.screen instanceof MedicalScreen, "other-small"),
            new Step(mc -> window(mc, 640, 480, 2), mc -> true, "other-smallest"),
            new Step(mc -> language(mc, "en_us"), mc -> mc.getOverlay() == null, null),
            new Step(mc -> {
                mc.resizeDisplay();
                click(mc, figure(mc).rectOf(Part.RIGHT_ARM));
            }, mc -> true, "other-smallest-en"),
            new Step(mc -> language(mc, "zh_cn"), mc -> mc.getOverlay() == null, null),
            new Step(mc -> {
                mc.screen.onClose();
                window(mc, 1600, 900, 3);
                mc.player.getInventory().selected = 4;
                onServer(mc, ScreenScenes::sicken);
            }, mc -> mc.screen == null && mc.crosshairPickEntity != null && mc.player.getMainHandItem().is(MedicalItems.HEALTH_SCANNER), null),
            new Step(mc -> mc.options.keyUse.setDown(true), mc -> mc.player.isUsingItem(), "scanning"),
            new Step(mc -> {}, mc -> mc.screen instanceof MedicalScreen, "scan"),
            new Step(mc -> window(mc, 640, 480, 2), mc -> true, "scan-smallest"),
            new Step(mc -> language(mc, "en_us"), mc -> mc.getOverlay() == null, null),
            new Step(Minecraft::resizeDisplay, mc -> true, "scan-smallest-en"),
            new Step(mc -> language(mc, "zh_cn"), mc -> mc.getOverlay() == null, null),
            new Step(mc -> {
                mc.screen.onClose();
                window(mc, 1600, 900, 3);
                onServer(mc, ScreenScenes::bed);
            }, mc -> mc.screen == null && mc.level.getBlockState(BED).is(MedicalItems.SURGERY_BED), null),
            new Step(mc -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(BED), Direction.WEST, BED, false)),
                    mc -> mc.screen instanceof MedicalScreen, "bed"),
            new Step(mc -> button(mc, "apoc_medical.screen.operate").onPress(), mc -> ClientTreatment.use(mc.player.getId()) != null, "operating"),
            new Step(mc -> window(mc, 640, 480, 2), mc -> true, "bed-smallest"),
            new Step(mc -> {
                mc.screen.onClose();
                window(mc, 1600, 900, 3);
            }, mc -> mc.screen == null && Lying.is(mc.player), "lying"),
            new Step(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK), mc -> true, "lying-third"),
            new Step(mc -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                onServer(mc, ScreenScenes::layMedic);
            }, mc -> mc.screen == null && mc.crosshairPickEntity instanceof Player other && Lying.is(other), "lying-other"),
            new Step(mc -> KeyMapping.click(MedicalKeys.OPEN.getKey()), mc -> mc.screen instanceof MedicalScreen, "bed-other"),
            new Step(mc -> {
                mc.screen.onClose();
                window(mc, 1600, 900, 3);
                onServer(mc, p -> {
                    Downed.enter(p, Bodies.of(p), p.damageSources().generic());
                    Bodies.apply(p, Bodies.of(p));
                });
            }, mc -> mc.screen == null && Downed.is(mc.player), null),
            new Step(mc -> KeyMapping.click(MedicalKeys.OPEN.getKey()), mc -> mc.screen instanceof MedicalScreen, "downed"));
    /** {@code -PmedicalScenes=lamp}: the purifying lamp instead, lit and out, by day and by night. */
    private static final List<Step> LAMP = Stream.concat(SCREEN.stream().limit(3), Stream.of(
            new Step(mc -> {
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                window(mc, 1600, 900, 3);
                onServer(mc, ScreenScenes::lamps);
            }, mc -> mc.screen == null && mc.player.getMainHandItem().is(MedicalItems.PURIFYING_LAMP_ITEM.get()), "lamps"),
            new Step(mc -> onServer(mc, p -> p.serverLevel().setDayTime(18000)), mc -> mc.level.getDayTime() % 24000 >= 18000, "lamps-night"),
            new Step(mc -> mc.setScreen(new InventoryScreen(mc.player)), mc -> mc.screen instanceof InventoryScreen, "lamps-inventory"))).toList();
    /**
     * {@code -PmedicalScenes=geiger}: the Geiger counter instead, off, on, and in more and more radiation; then only in the
     * inventory; in someone's hand. Each stands for some seconds, and the clicks played are counted ({@link GeigerScenes}).
     */
    private static final List<Step> GEIGER = Stream.concat(SCREEN.stream().limit(3), Stream.of(
            new Step(mc -> {
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                window(mc, 1600, 900, 3);
                onServer(mc, p -> GeigerScenes.set(p, false, true, 1));
            }, mc -> mc.screen == null && GeigerScenes.stood("off", 0), "geiger-off"),
            geiger("on", 0, true),
            geiger("low", 0.1, true),
            geiger("mid", 1, true),
            geiger("high", 8, true),
            geiger("pack", 1, false),
            new Step(mc -> mc.setScreen(new InventoryScreen(mc.player)), mc -> mc.screen instanceof InventoryScreen, "geiger-inventory"),
            new Step(mc -> {
                mc.screen.onClose();
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                onServer(mc, p -> GeigerScenes.set(p, true, true, 3));
            }, mc -> GeigerScenes.stood("third", 3), "geiger-third"))).toList();
    /**
     * {@code -PmedicalScenes=desperate}: desperate measures instead: powder with the mouse on it and what it costs, dragged
     * over a bleeding arm with no light on one and with a torch, in the smallest window too, set off, and what is left.
     */
    private static final List<Step> DESPERATE = Stream.concat(SCREEN.stream().limit(3), Stream.of(
            new Step(mc -> {
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                window(mc, 1600, 900, 3);
                onServer(mc, ScreenScenes::desperate);
            }, mc -> mc.screen == null && mc.player.getMainHandItem().is(Items.GUNPOWDER), null),
            new Step(mc -> KeyMapping.click(MedicalKeys.OPEN.getKey()), mc -> mc.screen instanceof MedicalScreen, null),
            new Step(mc -> hover(mc, BANDAGES), mc -> true, "desperate-powder"),
            new Step(mc -> hover(mc, 1), mc -> true, "desperate-snow"),
            new Step(mc -> drag(mc, Part.LEFT_ARM), mc -> true, "desperate-no-light"),
            new Step(mc -> onServer(mc, p -> p.getInventory().setItem(3, new ItemStack(Items.TORCH))), mc -> mc.player.getInventory().getItem(3).is(Items.TORCH), "desperate-drag"),
            new Step(mc -> window(mc, 640, 480, 2), mc -> true, null),
            new Step(mc -> drag(mc, Part.LEFT_ARM), mc -> true, "desperate-drag-smallest"),
            new Step(mc -> window(mc, 1600, 900, 3), mc -> true, null),
            new Step(mc -> drag(mc, Part.LEFT_ARM), mc -> true, null),
            new Step(mc -> release(mc, Part.LEFT_ARM), mc -> ClientTreatment.use(mc.player.getId()) != null, "desperate-using"),
            new Step(mc -> click(mc, figure(mc).rectOf(Part.LEFT_ARM)), mc -> ClientTreatment.use(mc.player.getId()) == null && ScreenScenes.ticks > 60, "desperate-after"))).toList();
    /**
     * {@code -PmedicalScenes=advice}: what the screen tells one who has dressed many wounds, instead: nothing yet, then what to
     * use on a bleeding, broken arm and a battered chest (of what he carries, or lacks), and that he is near an overdose.
     */
    private static final List<Step> ADVICE = Stream.concat(SCREEN.stream().limit(3), Stream.of(
            new Step(mc -> {
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                window(mc, 1600, 900, 3);
                onServer(mc, ScreenScenes::hurtForAdvice);
            }, mc -> mc.screen == null && mc.player.getMainHandItem().is(MedicalItems.HEMOSTATIC_DRESSING), null),
            new Step(mc -> KeyMapping.click(MedicalKeys.OPEN.getKey()), mc -> mc.screen instanceof MedicalScreen, null),
            new Step(mc -> click(mc, figure(mc).rectOf(Part.LEFT_ARM)), mc -> true, "advice-none"),
            new Step(mc -> TestSkills.level(mc.player, Skills.DRESSING, 5), mc -> true, "advice-drugs"),
            new Step(mc -> click(mc, figure(mc).rectOf(Part.CHEST)), mc -> true, "advice-health"),
            new Step(mc -> TestSkills.level(mc.player, Skills.DRESSING, 10), mc -> true, "advice-overdose"),
            new Step(mc -> window(mc, 640, 480, 2), mc -> true, null),
            new Step(mc -> click(mc, figure(mc).rectOf(Part.LEFT_ARM)), mc -> true, "advice-smallest"))).toList();

    private static void hurtForAdvice(ServerPlayer player) {
        player.getFoodData().setFoodLevel(17);
        player.getFoodData().setSaturation(0);
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        player.getInventory().setItem(0, new ItemStack(MedicalItems.HEMOSTATIC_DRESSING.get()));
        player.getInventory().setItem(1, new ItemStack(MedicalItems.FIELD_KIT.get()));
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_ARM, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.LEFT_ARM, Injuries.FRACTURE, 1);
        body.set(Part.CHEST, body.max(Part.CHEST) * 0.6f);
        body.setDrugLoad((float) (MedicalConfig.value(MedicalConfig.LOAD_MILD) * 0.8));
        Bodies.apply(player, body);
    }

    private static final List<Step> STEPS = switch (SCENES) {
        case "desperate" -> DESPERATE;
        case "advice" -> ADVICE;
        case "lamp" -> LAMP;
        case "geiger" -> GEIGER;
        default -> SCREEN;
    };

    private static Step geiger(String name, double dose, boolean held) {
        return new Step(mc -> onServer(mc, p -> GeigerScenes.set(p, true, held, dose)), mc -> GeigerScenes.stood(name, dose), "geiger-" + name);
    }

    private static int step = -1, ticks;
    private static boolean shoot;

    private ScreenScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || shoot || step >= STEPS.size()) return;
        Minecraft mc = Minecraft.getInstance();
        if (step < 0) {
            next(mc);
            return;
        }
        Step now = STEPS.get(step);
        if (++ticks > PATIENCE) {
            LOG.error("apoc-medical screen scenes gave up at step {}, on {}", step, mc.screen);
            step = STEPS.size();
            mc.stop();
        } else if (ticks >= SETTLE && now.ready().test(mc)) {
            mc.getToasts().clear();
            if (now.shot() == null) next(mc);
            else shoot = true;
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        Minecraft mc = Minecraft.getInstance();
        String file = "apoc-medical-screen-" + STEPS.get(step).shot() + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), m -> LOG.info("apoc-medical screen scene {}: {}", file, m.getString()));
        shoot = false;
        next(mc);
    }

    private static void next(Minecraft mc) {
        step++;
        ticks = 0;
        if (step >= STEPS.size()) {
            LOG.info("apoc-medical screen scenes done");
            mc.stop();
            return;
        }
        if (!(mc.screen instanceof MedicalScreen)) mouseTo(mc, 0, 0);
        STEPS.get(step).act().accept(mc);
    }

    // --- on the server

    private static void onServer(Minecraft mc, Consumer<ServerPlayer> what) {
        mc.getSingleplayerServer().execute(() -> what.accept(mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst()));
    }

    /** The HUD scenes' sample of wounds, and drugs and other things to carry. */
    private static void kit(ServerPlayer player) {
        HudScenes.wound(player);
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        inventory.setItem(0, new ItemStack(MedicalItems.BANDAGE.get(), 5));
        inventory.setItem(1, new ItemStack(MedicalItems.TOURNIQUET.get(), 2));
        inventory.setItem(2, new ItemStack(MedicalItems.PAINKILLER.get(), 3));
        inventory.setItem(3, new ItemStack(Items.IRON_SWORD));
        inventory.setItem(9, new ItemStack(MedicalItems.FIELD_KIT.get()));
        inventory.setItem(10, new ItemStack(MedicalItems.SPLINT.get()));
        inventory.setItem(11, new ItemStack(Items.COBBLESTONE, 64));
        inventory.setItem(20, new ItemStack(Items.BREAD, 12));
    }

    /** A bleeding arm, a burnt chest, and what lies about to treat them with; no light yet. */
    private static void desperate(ServerPlayer player) {
        // Too hungry to recover: well fed, the arm is whole again before its picture is taken.
        player.getFoodData().setFoodLevel(17);
        player.getFoodData().setSaturation(0);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_ARM, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        body.addWound(Part.CHEST, Injuries.BURN, 1);
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        inventory.selected = 0;
        inventory.setItem(0, new ItemStack(Items.GUNPOWDER, 6));
        inventory.setItem(1, new ItemStack(MedicalItems.BANDAGE.get(), 2));
        inventory.setItem(2, new ItemStack(Items.IRON_SWORD));
        inventory.setItem(9, new ItemStack(Items.LEAD, 2));
        inventory.setItem(10, new ItemStack(Items.SNOWBALL, 16));
        inventory.setItem(11, new ItemStack(Items.WHITE_WOOL, 8));
        inventory.setItem(12, new ItemStack(Items.GRAY_CARPET, 12));
        inventory.setItem(13, new ItemStack(Items.COBBLESTONE, 64));
    }

    /** Someone hurt, two blocks in front. */
    private static void medic(ServerPlayer player) {
        ServerPlayer other = HudScenes.mockPlayer(player.getServer(), "Medic");
        player.teleportTo(player.serverLevel(), 0.5, GROUND, 0.5, 0, 10);
        other.teleportTo(player.serverLevel(), 0.5, GROUND, 2.5, 180, 0);
        Body body = Bodies.of(other);
        body.set(Part.CHEST, body.max(Part.CHEST) * 0.4f);
        body.set(Part.RIGHT_ARM, 0);
        body.addWound(Part.CHEST, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.FRACTURE, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.BURN, 1);
        body.wound(Part.RIGHT_ARM, Injuries.BURN).setTreated(true);
        // Enough to be nauseous: the screen says so, and not why.
        body.setDrugLoad(50);
        Bodies.apply(other, body);
    }

    /** A scanner to hold, and the one in front infected, a carrier and further overdosed, so a scan finds all there is. */
    private static void sicken(ServerPlayer player) {
        player.getInventory().setItem(4, new ItemStack(MedicalItems.HEALTH_SCANNER.get()));
        player.getInventory().selected = 4;
        for (ServerPlayer other : player.getServer().getPlayerList().getPlayers()) {
            if (other == player) continue;
            Body body = Bodies.of(other);
            body.setDrugLoad(75);
            body.setInfection(Infection.onset() + Infection.stage() + 400);
            body.setCarrier(true);
        }
    }

    /** A bed beside the player, and a surgery kit for the button to use. */
    private static void bed(ServerPlayer player) {
        player.getInventory().add(new ItemStack(MedicalItems.SURGERY_KIT.get()));
        BlockState bed = MedicalItems.SURGERY_BED.get().defaultBlockState().setValue(SurgeryBedBlock.FACING, Direction.SOUTH);
        player.serverLevel().setBlockAndUpdate(BED, bed.setValue(SurgeryBedBlock.PART, BedPart.FOOT));
        player.serverLevel().setBlockAndUpdate(BED.south(), bed.setValue(SurgeryBedBlock.PART, BedPart.HEAD));
    }

    /** The player up and beside the bed, looking at the other one, who lies on it instead. */
    private static void layMedic(ServerPlayer player) {
        player.stopRiding();
        player.teleportTo(player.serverLevel(), -0.8, GROUND, 1.5, -90, 18);
        for (ServerPlayer other : player.getServer().getPlayerList().getPlayers()) {
            if (other != player) player.serverLevel().getBlockState(BED).useWithoutItem(player.serverLevel(), other, new BlockHitResult(Vec3.atCenterOf(BED), Direction.WEST, BED, false));
        }
    }

    /** A purifying lamp lit, another out, and one in the hand with half of it burnt. */
    private static void lamps(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos at = new BlockPos(20, GROUND, 3);
        BlockState lamp = MedicalItems.PURIFYING_LAMP.get().defaultBlockState();
        level.setBlockAndUpdate(at, lamp.setValue(PurifyingLampBlock.LIT, true));
        ((PurifyingLampBlockEntity) level.getBlockEntity(at)).fill(PurifyingLampBlock.FULL);
        level.setBlockAndUpdate(at.east(2), lamp);
        ItemStack held = new ItemStack(MedicalItems.PURIFYING_LAMP_ITEM.get());
        held.setDamageValue(PurifyingLampBlock.FULL / 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.teleportTo(level, 21.2, GROUND, 1.2, 0, 32);
    }

    // --- at the client

    private static void language(Minecraft mc, String language) {
        mc.getLanguageManager().setSelected(language);
        mc.reloadResourcePacks();
    }

    private static void window(Minecraft mc, int width, int height, int gui) {
        mc.getWindow().setWindowed(width, height);
        mc.options.guiScale().set(gui);
        mc.resizeDisplay();
    }

    private static AbstractWidget widget(Minecraft mc, String type) {
        for (GuiEventListener child : mc.screen.children()) {
            if (child instanceof AbstractWidget w && w.getClass().getSimpleName().equals(type)) return w;
        }
        throw new IllegalStateException("no " + type + " on " + mc.screen);
    }

    private static UiButton button(Minecraft mc, String key) {
        for (GuiEventListener child : mc.screen.children()) {
            if (child instanceof UiButton b && b.getMessage().equals(Component.translatable(key))) return b;
        }
        throw new IllegalStateException("no button " + key + " on " + mc.screen);
    }

    private static BodyFigure figure(Minecraft mc) {
        return (BodyFigure) widget(mc, "BodyFigure");
    }

    /** Puts the mouse where the screen draws its drags and tooltips. */
    private static void mouseTo(Minecraft mc, double x, double y) {
        double scale = mc.getWindow().getGuiScale();
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mc.mouseHandler, x * scale, "xpos");
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mc.mouseHandler, y * scale, "ypos");
    }

    /** Puts the mouse on a cell of the screen's inventory. */
    private static void hover(Minecraft mc, int cell) {
        Rect at = ((ItemGrid) widget(mc, "ItemGrid")).cellRect(cell);
        mouseTo(mc, at.centreX(), at.centreY());
    }

    private static void click(Minecraft mc, Rect r) {
        mc.screen.mouseClicked(r.centreX(), r.centreY(), 0);
        mc.screen.mouseReleased(r.centreX(), r.centreY(), 0);
    }

    /** Drags the bandages (picking them up first, if they are not being dragged yet) over a part. */
    private static void drag(Minecraft mc, Part part) {
        Rect to = figure(mc).rectOf(part);
        MedicalScreen screen = (MedicalScreen) mc.screen;
        if (!screen.ui().isDragging()) {
            Rect from = ((ItemGrid) widget(mc, "ItemGrid")).cellRect(BANDAGES);
            screen.mouseClicked(from.centreX(), from.centreY(), 0);
        }
        screen.mouseDragged(to.centreX(), to.centreY(), 0, 0, 0);
        mouseTo(mc, to.centreX(), to.centreY());
    }

    private static void release(Minecraft mc, Part part) {
        Rect at = figure(mc).rectOf(part);
        mc.screen.mouseReleased(at.centreX(), at.centreY(), 0);
        mouseTo(mc, 0, 0);
    }
}
