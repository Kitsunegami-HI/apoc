package dev.apoc.meme.client.gametest;

import dev.apoc.meme.ApocMeme;
import dev.apoc.meme.Gunner;
import dev.apoc.meme.SkinSample;
import dev.apoc.meme.Tub;
import dev.apoc.meme.TubBlock;
import java.io.IOException;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/** Developer-only visual check for a local skin, a fixed pink sample and a cat. */
@EventBusSubscriber(modid = ApocMeme.MODID, value = Dist.CLIENT)
public final class BathScene {
    private static final boolean GUNNER = Boolean.getBoolean("apoc.meme.gunnerScene");
    private static final boolean COMPANION = "1".equals(System.getenv("APOC_COMPANION_BATH_SCENE"));
    private static final boolean ACTIVE = COMPANION || GUNNER || Boolean.getBoolean("apoc.meme.scenes");
    private static final BlockPos FOOT = new BlockPos(1, -60, 0);
    private static final BlockPos HEAD = FOOT.west();
    private static int t = -1;
    private static ArmorStand camera;

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) throws IOException {
        if (!ACTIVE) return;
        Minecraft mc = Minecraft.getInstance();
        if (t < 0) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) {
                mc.options.onboardAccessibility = false;
                mc.setScreen(new TitleScreen());
            }
            if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null) return;
            if (!mc.getLanguageManager().getSelected().equals("zh_cn")) {
                mc.getLanguageManager().setSelected("zh_cn");
                mc.reloadResourcePacks();
                return;
            }
            mc.options.pauseOnLostFocus = false;
            mc.getWindow().setWindowed(1152, 720);
            String name = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "bath-check", "");
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            var settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(42, false, false),
                    a -> a.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                    new TitleScreen());
            t = 0;
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
        t++;
        if (t == 1) {
            mc.getTutorial().setStep(TutorialSteps.NONE);
            mc.options.hideGui = true;
            server(p -> {
                var level = p.serverLevel();
                level.setDayTime(6000);
                for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++)
                    level.setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.SMOOTH_QUARTZ.defaultBlockState());
                p.teleportTo(1, -60, 3.5);
                if (GUNNER) {
                    p.setGameMode(GameType.SPECTATOR);
                    return;
                }
                var state = ApocMeme.TUB.get().defaultBlockState().setValue(TubBlock.FACING, Direction.WEST);
                level.setBlockAndUpdate(FOOT, state);
                state.getBlock().setPlacedBy(level, FOOT, state, p, ApocMeme.TUB_ITEM.toStack());
                use(p, Items.WATER_BUCKET.getDefaultInstance());
            });
        }
        if (t < 30) return;
        if (t == 30) {
            mc.setScreen(null);
            camera = new ArmorStand(EntityType.ARMOR_STAND, mc.level);
            camera.setInvisible(true);
        }
        boolean wide = t >= 356 && t < 386;
        var eye = wide ? new Vec3(3.25, -57.85, 3.85) : new Vec3(1.86, -58.25, 1.89);
        var at = new Vec3(1, wide ? -58.42 : -59.56, .5);
        if (COMPANION) {
            eye = new Vec3(2.6, -58.28, -1.15);
            at = new Vec3(.9, -59.4, .5);
        }
        if (GUNNER) {
            double dolly = Math.clamp((t - 78) / 22.0, 0, 1);
            eye = new Vec3(1.45 + dolly * 3, -58.4 + dolly * 2, 2.45 + dolly * 3);
            at = new Vec3(0, -59 + dolly * .4, 0);
        }
        Vec3 v = at.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-v.x, v.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-v.y, v.horizontalDistance()));
        double y = eye.y - camera.getEyeHeight();
        camera.moveTo(eye.x, y, eye.z, yaw, pitch);
        camera.xo = camera.xOld = eye.x;
        camera.yo = camera.yOld = y;
        camera.zo = camera.zOld = eye.z;
        camera.yRotO = yaw;
        camera.xRotO = pitch;
        camera.setYHeadRot(yaw);
        if (GUNNER) {
            gunnerScene(mc);
            return;
        }
        if (COMPANION) {
            companionScene(mc);
            return;
        }
        boolean close = (t >= 326 && t < 356) || t >= 421;
        mc.options.hideGui = !close;
        mc.setCameraEntity(close ? mc.player : camera);
        if (close) {
            mc.player.setYRot(180);
            mc.player.setXRot(36);
        } else if (t >= 356) {
            mc.player.setYRot(-32);
            mc.player.setXRot(6);
        }
        switch (t) {
            case 80, 182, 217, 289, 322, 347, 353, 374, 417, 457, 492 -> {
                Screenshot.grab(mc.gameDirectory, "bath-" + t + ".png", mc.getMainRenderTarget(), c -> {});
                if (mc.level.getBlockEntity(HEAD) instanceof Tub tub)
                    com.mojang.logging.LogUtils.getLogger().info("Bath frame {} doses {} rgb {} ready {}", t, tub.amount(), Integer.toHexString(tub.color()), tub.ready());
            }
            case 85 -> server(p -> use(p, ItemStack.EMPTY));
            case 185 -> server(p -> {
                p.stopRiding();
                for (int i = 0; i < 3; i++) use(p, new ItemStack(Items.GLASS_BOTTLE));
                p.teleportTo(1, -60, 4);
            });
            case 220 -> server(p -> {
                for (int i = 0; i < 2; i++) use(p, new ItemStack(Items.GLASS_BOTTLE));
                use(p, new ItemStack(Items.WATER_BUCKET));
                use(p, ItemStack.EMPTY);
                if (p.getVehicle() != null) new SkinSample(p.getVehicle().getId(), 0xff91be).receive(p);
            });
            case 300 -> server(p -> {
                p.stopRiding();
                p.teleportTo(1, -60, 4);
            });
            case 328 -> server(p -> {
                p.setGameMode(GameType.SURVIVAL);
                p.teleportTo(1, -60, 2.12);
                use(p, new ItemStack(Items.GLASS_BOTTLE));
            });
            case 356 -> server(p -> {
                p.teleportTo(1, -59.25, .5);
                p.setYRot(-30);
                p.setXRot(0);
                p.setItemInHand(InteractionHand.MAIN_HAND, p.getMainHandItem().finishUsingItem(p.level(), p));
            });
            case 386 -> server(p -> {
                p.removeEffect(MobEffects.LEVITATION);
                p.teleportTo(1, -60, 4);
                for (int i = 0; i < 4; i++) use(p, new ItemStack(Items.GLASS_BOTTLE));
                use(p, new ItemStack(Items.WATER_BUCKET));
            });
            case 398 -> server(p -> {
                var cat = EntityType.CAT.create(p.serverLevel());
                cat.removeFreeWill();
                cat.moveTo(.92, -59, .5, -82, 0);
                cat.setYBodyRot(-82);
                cat.setYHeadRot(-82);
                p.serverLevel().addFreshEntity(cat);
            });
            case 421 -> server(p -> p.teleportTo(1, -60, 2.12));
            case 425 -> server(p -> use(p, new ItemStack(Items.GLASS_BOTTLE)));
            case 496 -> server(p -> {
                p.setItemInHand(InteractionHand.MAIN_HAND, p.getMainHandItem().finishUsingItem(p.level(), p));
                p.getFoodData().setFoodLevel(4);
            });
            case 510 -> server(p -> com.mojang.logging.LogUtils.getLogger().info(
                    "Cat drink: food {}, saturation {}, regeneration {}", p.getFoodData().getFoodLevel(),
                    p.getEffect(MobEffects.SATURATION), p.getEffect(MobEffects.REGENERATION)));
            case 518 -> mc.stop();
        }
    }

    private static void companionScene(Minecraft mc) {
        mc.options.hideGui = t < 165;
        mc.setCameraEntity(t < 165 ? camera : mc.player);
        if (t == 40) server(p -> {
            var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(
                    net.minecraft.resources.ResourceLocation.parse("apoc_companion:companion")).orElseThrow();
            var guest = type.create(p.level());
            guest.setCustomName(net.minecraft.network.chat.Component.translatable("apoc_companion.senryou"));
            guest.moveTo(1.6, -60, 2.1, 0, 0);
            p.level().addFreshEntity(guest);
            p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4),
                    "apoc_companion recruit " + guest.getStringUUID() + " @s");
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            p.setShiftKeyDown(true);
            p.interactOn(guest, InteractionHand.MAIN_HAND);
            p.setShiftKeyDown(false);
            com.mojang.logging.LogUtils.getLogger().info("Bath shoulder {}", p.getFirstPassenger());
        });
        if (t == 62) server(p -> use(p, ItemStack.EMPTY));
        if (t == 162) server(p -> {
            p.setGameMode(GameType.SURVIVAL);
            use(p, new ItemStack(Items.GLASS_BOTTLE));
        });
        if (t == 85 || t == 148 || t == 185) {
            Screenshot.grab(mc.gameDirectory, "companion-bath-" + t + ".png", mc.getMainRenderTarget(), c -> {});
            if (mc.level.getBlockEntity(HEAD) instanceof Tub tub)
                com.mojang.logging.LogUtils.getLogger().info("Companion bath {} ready {} doses {} bottle {}", t,
                        tub.ready(), tub.amount(), mc.player.getMainHandItem().getHoverName().getString());
        }
        if (t == 200) mc.stop();
    }

    private static void gunnerScene(Minecraft mc) {
        mc.options.hideGui = t < 1230;
        mc.setCameraEntity(t < 1230 ? camera : mc.player);
        if (t == 45) server(p -> {
            Gunner g = new Gunner(ApocMeme.GUNNER.get(), p.level());
            g.moveTo(0, -60, 0, 0, 0);
            p.level().addFreshEntity(g);
            for (int i = 0; i < 6; i++) {
                var mob = EntityType.VILLAGER.create(p.level());
                mob.setNoAi(true);
                mob.moveTo(-3 + i * 1.3, -60, -3);
                p.level().addFreshEntity(mob);
            }
        });
        if ((t >= 49 && t <= 190) || t == 1260)
            Screenshot.grab(mc.gameDirectory, "dage-" + t + ".png", mc.getMainRenderTarget(), c -> {});
        if (t == 1265) mc.stop();
    }

    @SubscribeEvent
    static void previewTooltip(RenderGuiEvent.Post event) {
        if (!ACTIVE || !(COMPANION && t >= 165 || t >= 349 && t < 356 || t >= 445 && t < 496)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) event.getGuiGraphics().renderTooltip(mc.font, mc.player.getMainHandItem(), COMPANION ? 90 : 8, 23);
    }

    private static void use(ServerPlayer p, ItemStack stack) {
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(FOOT), Direction.UP, FOOT, false);
        p.level().getBlockState(FOOT).useItemOn(stack, p.level(), p, InteractionHand.MAIN_HAND, hit);
    }

    private static void server(Consumer<ServerPlayer> action) {
        var mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.execute(() -> action.accept(server.getPlayerList().getPlayer(id)));
    }
}
