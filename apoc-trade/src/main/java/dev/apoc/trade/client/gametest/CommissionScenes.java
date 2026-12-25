package dev.apoc.trade.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.client.StatusPanel;
import dev.apoc.lib.event.StatusPanelsEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.commission.Commission;
import dev.apoc.trade.commission.CommissionPoint;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.commission.FieldWork;
import dev.apoc.trade.gametest.SpotGameTests;
import dev.apoc.trade.gametest.TestArk;
import dev.apoc.trade.merchant.Merchant;
import dev.apoc.trade.place.Place;
import dev.apoc.trade.place.Places;
import dev.apoc.trade.place.Site;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.trust.Trust;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.TabBar;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the commissions photographed with the buildings they are bound to
 * ({@code ./gradlew :apoc-trade:runClient -PtradeScenes=commissions -PtradeWith=apoc-facility,apoc-gear,apoc-guns,apoc-mobs}):
 * at the quartermaster's one not taken on, one under way and the gunsmith's, large and at the smallest size; what floats in
 * the bunker's guard booth and in the director's office of the bio-lab, and work under way; the status panel. In Chinese.
 * Pictures go to {@code screenshots/apoc-trade-commissions_<shot>.png}; then the client quits. No sound.
 */
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT)
public final class CommissionScenes {
    static final String MODE = "commissions";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.trade.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final ResourceLocation WATCH = ApocTrade.id("military_last_watch"), RECORDS = ApocTrade.id("clinic_culture_records"),
            GUNSMITH = ApocTrade.id("military_gunsmith_m4"), PATROL = ApocTrade.id("military_patrol");

    /** @param look what to do on the client once it is set up, or null; the picture is taken {@code after} ticks */
    private record Shot(String name, boolean small, int after, Consumer<ServerPlayer> server, Runnable look) {}

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int stage = -3, ticks;

    private CommissionScenes() {}

    static {
        Runnable none = () -> {};
        SHOTS.add(new Shot("desk_new", false, 60, p -> desk(p, "military"), () -> pickNamed(WATCH)));
        SHOTS.add(new Shot("desk_gunsmith", false, 60, p -> desk(p, "military"), () -> pickNamed(GUNSMITH)));
        SHOTS.add(new Shot("desk_under_way", false, 60, p -> {
            take(p, WATCH);
            Commissions.take(p, RECORDS, commission(RECORDS));
            desk(p, "military");
        }, () -> pickNamed(WATCH)));
        SHOTS.add(new Shot("desk_small", true, 60, p -> desk(p, "military"), () -> pickNamed(WATCH)));
        SHOTS.add(new Shot("booth", false, 60, p -> stand(p, WATCH, "guard_booth"), none));
        SHOTS.add(new Shot("booth_working", false, 60, p -> stand(p, WATCH, "guard_booth"), none));
        SHOTS.add(new Shot("office", false, 60, p -> stand(p, RECORDS, "office"), none));
        SHOTS.add(new Shot("office_taken", false, 60, p -> FieldWork.points(p).stream().findFirst().ifPresent(point -> point.interact(p, InteractionHand.MAIN_HAND)), none));
        SHOTS.add(new Shot("panel", false, 60, p -> {}, () -> MC.setScreen(new Panels())));
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        switch (stage) {
            case -3 -> {
                for (SoundSource source : SoundSource.values()) MC.options.getSoundSourceOptionInstance(source).set(0D);
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    MC.options.languageCode = "zh_cn";
                    MC.getLanguageManager().setSelected("zh_cn");
                    MC.reloadResourcePacks();
                    next(-2);
                }
            }
            case -2 -> {
                if (ticks < 5 || MC.getOverlay() != null || !(MC.screen instanceof TitleScreen)) return;
                createWorld();
                next(-1);
            }
            case -1 -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                onServer(CommissionScenes::build);
                next(0);
            }
            default -> {
                if (stage >= SHOTS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Shot shot = SHOTS.get(stage);
                // The first waits for the buildings.
                int begin = stage == 0 ? 100 : 5;
                if (ticks == begin) {
                    MC.getWindow().setWindowed(1280, shot.small() ? 960 : 800);
                    MC.options.guiScale().set(shot.small() ? 4 : 3);
                    MC.resizeDisplay();
                    if (MC.screen != null) {
                        if (MC.player != null) MC.player.closeContainer();
                        MC.setScreen(null);
                    }
                    onServer(shot.server());
                }
                if (ticks == begin + 30) shot.look().run();
                // Under way for a second as the picture is taken.
                if (shot.name().endsWith("_working") && ticks == begin + shot.after() - 25) {
                    onServer(p -> FieldWork.points(p).stream().findFirst().ifPresent(point -> point.interact(p, InteractionHand.MAIN_HAND)));
                }
                if (ticks < begin + shot.after()) return;
                Screenshot.grab(MC.gameDirectory, "apoc-trade-commissions_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> LOG.info("apoc-trade commission scene: {}", m.getString()));
                next(stage + 1);
            }
        }
    }

    private static void next(int to) {
        stage = to;
        ticks = 0;
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    // --- on the server

    private static Commission commission(ResourceLocation id) {
        return Commission.LOADER.get(id).orElseThrow(() -> new IllegalStateException("no " + id + ": the scenes need -PtradeWith=apoc-facility"));
    }

    private static void take(ServerPlayer p, ResourceLocation id) {
        Commissions.act(p, commission(id).faction(), id);
    }

    /** The bunker and the bio-lab side by side up in the air, noted under a stand-in ark, and a player the army trusts. */
    private static void build(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        BlockPos o = p.blockPosition();
        SpotGameTests.Land land = SpotGameTests.Land.of(level);
        int i = 0;
        // In this order: how a ruin fares goes by where it is, and here rubble comes to lie on the guard booth's very spot.
        for (Map.Entry<String, String> e : List.of(Map.entry("apoc_facility:bio_lab", "bio_lab"), Map.entry("apoc_facility:bunker", "bunker"))) {
            BlockPos corner = new BlockPos((o.getX() >> 4) * 16 + 160 + 128 * i++, 40, (o.getZ() >> 4) * 16 - 96);
            StructureStart start = land.one(ResourceLocation.parse(e.getKey()), corner);
            LevelChunk chunk = level.getChunkAt(corner);
            chunk.setAllStarts(Map.of(start.getStructure(), start));
            Places.loaded(level, chunk);
            Place place = Place.LOADER.get(ApocTrade.id(e.getValue())).orElseThrow();
            Site site = Places.site(level, ResourceLocation.parse(e.getKey()), start);
            place.spots().values().forEach(spot -> SpotGameTests.build(level, start, new BoundingBox(site.at(place, spot.middle()))));
        }
        TestArk.moor(GlobalPos.of(level.dimension(), o), 512);
        Trust.get(p.server).add(p.getUUID(), ApocTrade.id("military"), 1000);
        take(p, PATROL);
        Commissions.complete(p, PATROL, commission(PATROL));
        take(p, PATROL);
        p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, -1, 0, false, false));
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
    }

    /** At the desk of the merchant {@code id}. */
    private static void desk(ServerPlayer p, String id) {
        ServerLevel level = p.serverLevel();
        level.getEntities(Merchant.TYPE.get(), m -> true).forEach(Merchant::discard);
        Merchant merchant = new Merchant(Merchant.TYPE.get(), level);
        merchant.setMerchant(ApocTrade.id(id));
        merchant.moveTo(p.getX(), p.getY(), p.getZ() + 2, 180, 0);
        merchant.setYHeadRot(180);
        level.addFreshEntity(merchant);
        p.teleportTo(level, p.getX(), p.getY(), p.getZ(), 0, 10);
        p.interactOn(merchant, InteractionHand.MAIN_HAND);
    }

    /** A step from {@code spot} of the building {@code id} is for, looking at it. */
    private static void stand(ServerPlayer p, ResourceLocation id, String spot) {
        Site site = Commissions.site(p, id).orElseThrow();
        Place place = commission(id).where().orElseThrow();
        BlockPos at = site.at(place, place.spots().get(spot).middle());
        ServerLevel level = p.serverLevel();
        // From whichever side there is room two blocks off.
        for (int[] d : new int[][] {{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            BlockPos from = at.offset(d[0], 0, d[1]), between = at.offset(d[0] / 2, 0, d[1] / 2);
            if (!level.getBlockState(from).getCollisionShape(level, from).isEmpty() || !level.getBlockState(from.above()).getCollisionShape(level, from.above()).isEmpty()
                    || !level.getBlockState(between).getCollisionShape(level, between).isEmpty()) continue;
            float yaw = (float) Math.toDegrees(Math.atan2(d[0], -d[1]));
            p.teleportTo(level, from.getX() + 0.5, from.getY(), from.getZ() + 0.5, yaw, 28);
            break;
        }
        p.getInventory().add(new ItemStack(Items.REDSTONE_TORCH));
        LOG.info("apoc-trade commission scene: {} of {} is at {}", spot, id, at);
    }

    // --- on the client

    private static <T> T widget(Class<T> type) {
        for (GuiEventListener w : MC.screen == null ? List.<GuiEventListener>of() : MC.screen.children()) if (type.isInstance(w)) return type.cast(w);
        throw new IllegalStateException("no " + type.getSimpleName() + " on " + MC.screen);
    }

    /** Turns to the commissions' tab, and picks row {@code row}. */
    private static void pick(int row) {
        TabBar bar = widget(TabBar.class);
        // All, one for each category, then the commissions'.
        long tab = 1 + ((ShelfMenu) MC.player.containerMenu).view().offers().stream().flatMap(o -> o.category().stream()).distinct().count();
        bar.setFocused(true);
        for (int i = 0; i < 40 && bar.selected() != tab; i++) bar.keyPressed(GLFW.GLFW_KEY_RIGHT, 0, 0);
        MC.tell(() -> {
            ScrollList<?> list = widget(ScrollList.class);
            UiSkin skin = UiSkin.get();
            list.mouseClicked(list.getX() + 20, list.getY() + skin.metric(UiSkin.HEADER_HEIGHT) + skin.rowHeight() * (row + 0.5), 0);
        });
    }

    private static void pickNamed(ResourceLocation id) {
        MinecraftServer server = MC.getSingleplayerServer();
        List<ResourceLocation> offered = Commissions.offered(server.getPlayerList().getPlayers().getFirst(), commission(id).faction());
        pick(Math.max(0, offered.indexOf(id)));
    }

    /** The status panels as a screen that gathers them draws them, for a look at trade's own without apoc-companion. */
    private static final class Panels extends Screen {
        private final List<StatusPanel> panels = NeoForge.EVENT_BUS.post(new StatusPanelsEvent()).panels();

        Panels() {
            super(Component.empty());
        }

        @Override
        public void tick() {
            panels.forEach(StatusPanel::tick);
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            renderTransparentBackground(g);
            int y = 10;
            for (StatusPanel panel : panels) {
                int inside = panel.height(170);
                if (inside <= 0) continue;
                UiDraw.inset(g, new Rect(20, y, 180, inside + 22));
                g.drawString(font, panel.title(), 25, y + 5, 0xFFE8D8B0, false);
                panel.render(g, 25, y + 17, 170, inside, mouseX, mouseY, partialTick);
                y += inside + 28;
            }
        }
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-trade-commissions", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
    }
}
