package dev.apoc.raid.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.ContainerLook;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootContainerBlock;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.LootMarks;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Stray;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the hint under the crosshair of what may be searched. Runs with
 * {@code ./gradlew :apoc-raid:runClient -PraidScenes=hint}: in a superflat world, in Chinese, a weapon crate to search,
 * one searched, a world barrel (the GameTest data's, in a risk zone made to start at spawn), a pair the GameTest data
 * makes one container (outlined whole), in creative mode a marked crate and an unmarked one, and an elite's corpse (a
 * stray, by the GameTest data). Saves
 * {@code screenshots/apoc-raid-hint-<shot>.png} and quits.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class HintScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "hint".equals(System.getProperty("apoc.raid.scenes"));
    private static final int PATIENCE = 1200;

    /** Where the things stand from the player, who stands at the spawn facing south. */
    private static final BlockPos CRATE = new BlockPos(0, 0, 3), SEARCHED = new BlockPos(2, 0, 3), BARREL = new BlockPos(-2, 0, 3),
            MARKED = new BlockPos(4, 0, 3), PAIR = new BlockPos(-3, 0, 1);
    /** Within an entity's reach (3 blocks) of the player's eyes. */
    private static final Vec3 CORPSE = new Vec3(-1, 0, 2);

    /** What to do, what to wait for then, how many ticks more, and the picture to take then (null for none). */
    private record Step(Consumer<Minecraft> act, Predicate<Minecraft> ready, int ticks, @Nullable String shot) {}

    private static final List<Step> STEPS = List.of(
            new Step(mc -> {}, mc -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                }
                return mc.screen instanceof TitleScreen && mc.getOverlay() == null;
            }, 0, null),
            new Step(mc -> SummaryScenes.language(mc, "zh_cn"), mc -> mc.getOverlay() == null, 10, null),
            new Step(SummaryScenes::createWorld, mc -> mc.player != null && mc.level != null && mc.getSingleplayerServer() != null, 0, null),
            new Step(mc -> {
                mc.setScreen(null);
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                SummaryScenes.window(mc, SummaryScenes.BIG);
                onServer(mc, HintScenes::setUp);
            }, mc -> mc.screen == null, 80, null),
            new Step(mc -> look(mc, center(CRATE)), mc -> true, 30, "crate"),
            new Step(mc -> look(mc, center(SEARCHED)), mc -> true, 30, "searched"),
            new Step(mc -> look(mc, center(BARREL)), mc -> true, 30, "barrel"),
            new Step(mc -> look(mc, center(PAIR.above())), mc -> true, 30, "pair"),
            new Step(mc -> onServer(mc, p -> p.setGameMode(GameType.CREATIVE)), mc -> mc.gameMode != null && mc.gameMode.getPlayerMode() == GameType.CREATIVE, 5, null),
            new Step(mc -> look(mc, center(MARKED)), mc -> true, 30, "creative-marked"),
            new Step(mc -> look(mc, center(CRATE)), mc -> true, 30, "creative-unmarked"),
            new Step(mc -> {
                SummaryScenes.window(mc, SummaryScenes.SMALL);
                look(mc, center(MARKED));
            }, mc -> true, 30, "creative-small"),
            // The stray dies now: its corpse is there once it is done dying (20 ticks).
            new Step(mc -> {
                SummaryScenes.window(mc, SummaryScenes.BIG);
                onServer(mc, HintScenes::stray);
            }, mc -> true, 40, null),
            new Step(mc -> look(mc, CORPSE.add(0, 0.15, 0)), mc -> true, 30, "corpse"));

    private static int step = -1, ticks, ready;
    private static boolean shoot;

    private HintScenes() {}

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
            LOG.error("apoc-raid hint scenes gave up at step {}", step);
            step = STEPS.size();
            mc.stop();
        } else if ((ready > 0 || ticks > 2 && now.ready().test(mc)) && ++ready > now.ticks()) {
            if (now.shot() == null) next(mc);
            else shoot = true;
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        Minecraft mc = Minecraft.getInstance();
        String file = "apoc-raid-hint-" + STEPS.get(step).shot() + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), m -> LOG.info("apoc-raid hint scene {} at {}x{}: {}", file,
                mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), m.getString()));
        shoot = false;
        next(mc);
    }

    private static void next(Minecraft mc) {
        step++;
        ticks = 0;
        ready = 0;
        if (step < STEPS.size()) STEPS.get(step).act().accept(mc);
        else {
            LOG.info("apoc-raid hint scenes done");
            mc.stop();
        }
    }

    private static void onServer(Minecraft mc, Consumer<ServerPlayer> act) {
        mc.getSingleplayerServer().execute(() -> act.accept(SummaryScenes.player(mc.getSingleplayerServer())));
    }

    private static Vec3 center(BlockPos at) {
        return Vec3.atCenterOf(at);
    }

    /** Turns the player on the client to look at {@code at}, from the corner of the block they stand in. */
    private static void look(Minecraft mc, Vec3 at) {
        Vec3 target = Vec3.atLowerCornerOf(mc.player.blockPosition()).add(at);
        Vec3 eye = mc.player.getEyePosition();
        double dx = target.x - eye.x, dy = target.y - eye.y, dz = target.z - eye.z;
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    /**
     * On the server: the risk zone from the spawn on, so barrels are the world's (the GameTest data), the player in
     * survival facing south, and before them the crates, the barrel and a stray's corpse.
     */
    private static void setUp(ServerPlayer player) {
        RaidConfig.RISK_MIN_DISTANCE.set(0.0);
        player.setGameMode(GameType.SURVIVAL);
        ServerLevel level = player.serverLevel();
        BlockPos at = player.blockPosition();
        player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Direction.SOUTH.toYRot(), 0);
        crate(level, at.offset(CRATE), Optional.empty());
        LootContainerBlockEntity searched = crate(level, at.offset(SEARCHED), Optional.empty());
        searched.prepare(RegionQuery.get().at(level, searched.getBlockPos()), player);
        for (long now = 1; now < 10_000 && !searched.search().searchedFor(player); now++) searched.search().advance(now, List.of(player));
        crate(level, at.offset(MARKED), Optional.of(new LootMarks(Optional.of(35), Optional.of(LootMarks.Lock.of(ResourceLocation.parse("apoc_facility:bunker_core"))))));
        level.setBlockAndUpdate(at.offset(BARREL), Blocks.BARREL.defaultBlockState());
        // A smoker with a blast furnace on it: one container by the GameTest data (parts), outlined as one.
        level.setBlockAndUpdate(at.offset(PAIR), Blocks.SMOKER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        level.setBlockAndUpdate(at.offset(PAIR).above(), Blocks.BLAST_FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    /** A stray (an elite by the GameTest data) killed where the corpse is to be. */
    private static void stray(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Stray stray = EntityType.STRAY.create(level);
        if (stray == null) return;
        Vec3 corpse = Vec3.atLowerCornerOf(player.blockPosition()).add(CORPSE);
        stray.moveTo(corpse.x, corpse.y, corpse.z, 0, 0);
        level.addFreshEntity(stray);
        stray.kill();
    }

    private static LootContainerBlockEntity crate(ServerLevel level, BlockPos at, Optional<LootMarks> marks) {
        BlockState state = Loot.BLOCK.get().defaultBlockState().setValue(LootContainerBlock.LOOK, ContainerLook.WEAPON_CRATE)
                .setValue(LootContainerBlock.FACING, Direction.NORTH);
        level.setBlockAndUpdate(at, state);
        LootContainerBlockEntity crate = (LootContainerBlockEntity) level.getBlockEntity(at);
        crate.setType(ApocRaid.id("weapon_crate"));
        marks.ifPresent(m -> LootMarks.set(crate, m));
        return crate;
    }
}
