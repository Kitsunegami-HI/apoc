package dev.apoc.guns.client;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.animation.AnimationController;
import com.tacz.guns.api.client.animation.ObjectAnimationRunner;
import com.tacz.guns.api.event.common.GunDrawEvent;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.event.common.GunFireSelectEvent;
import com.tacz.guns.api.event.common.GunShootEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.client.gameplay.ClientAmmoCount;
import com.tacz.guns.client.input.InspectKey;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.sound.SoundPlayManager;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.GunsConfig;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Magazines;
import dev.apoc.guns.tacz.Tacz;
import dev.apoc.guns.wear.Jams;
import dev.apoc.guns.wear.Wears;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * What the screen shows of the gun in hand, in place of what TaCZ does: which gun it is, and no more. How it fires, for a
 * moment after that is changed. And what is in it, when it is looked over: half way through TaCZ's animation for that, and
 * for a few seconds, unless it is fired or put away.
 */
final class GunHud {
    private static final Set<ResourceLocation> TACZS = Set.of(tacz("tac_gun_hud_overlay"), tacz("tac_heat_bar"), tacz("tac_kill_amount_overlay"));
    private static final long LOOKED = 4000, MODE = 2000;
    private static final float HALF_WAY = 0.5F;
    /** More than TaCZ has tracks. */
    private static final int TRACKS = 64;
    private static final int WHITE = 0xFFFFFFFF, MUTED = 0xFFB0B0B0, RIGHT = 6, LINE = 11;

    private static long lookedUntil, modeUntil;
    private static boolean held, clearing;
    private static float was;

    private GunHud() {}

    static void register(IEventBus modBus) {
        modBus.addListener((RegisterGuiLayersEvent event) -> event.registerAboveAll(ApocGuns.id("gun"), GunHud::render));
        NeoForge.EVENT_BUS.addListener((RenderGuiLayerEvent.Pre event) -> {
            if (Tacz.known() && TACZS.contains(event.getName())) event.setCanceled(true);
        });
        Tacz.listen(EventPriority.NORMAL, ClientTickEvent.Post.class, event -> tick());
        Tacz.listen(EventPriority.NORMAL, GunFireEvent.class, event -> {
            if (event.getLogicalSide().isClient() && event.getShooter() == Minecraft.getInstance().player) lookedUntil = 0;
        });
        Tacz.listen(EventPriority.LOWEST, true, GunShootEvent.class, GunHud::stuck);
        Tacz.listen(EventPriority.NORMAL, GunDrawEvent.class, event -> {
            if (event.getLogicalSide().isClient() && event.getEntity() == Minecraft.getInstance().player) lookedUntil = modeUntil = 0;
        });
        Tacz.listen(EventPriority.NORMAL, GunFireSelectEvent.class, event -> {
            if (event.getLogicalSide().isClient() && event.getShooter() == Minecraft.getInstance().player) modeUntil = Util.getMillis() + MODE;
        });
    }

    private static ResourceLocation tacz(String path) {
        return ResourceLocation.fromNamespaceAndPath("tacz", path);
    }

    /** The player pulls the trigger of one that does not fire. */
    private static void stuck(GunShootEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        ItemStack gun = event.getGunItemStack();
        if (!event.getLogicalSide().isClient() || event.getShooter() != player || !Jams.stuck(gun, player)) return;
        TimelessAPI.getGunDisplay(gun).ifPresent(display -> SoundPlayManager.playDryFireSound(player, display));
        player.displayClientMessage(Jams.jammed(gun) ? Component.translatable("gui.apoc_guns.jammed", Component.keybind(InspectKey.INSPECT_KEY.getName()))
                : Component.translatable("gui.apoc_guns.worn_out"), true);
    }

    // --- looking it over

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        boolean down = mc.player != null && mc.screen == null && InspectKey.INSPECT_KEY.isDown(), pressed = down && !held;
        held = down;
        ItemStack gun = mc.player == null ? ItemStack.EMPTY : mc.player.getMainHandItem();
        if (IGun.getIGunOrNull(gun) == null) {
            lookedUntil = 0;
            was = 0;
            return;
        }
        AnimationController animations = TimelessAPI.getGunDisplay(gun).map(GunDisplayInstance::getAnimationStateMachine).map(states -> states.getAnimationController()).orElse(null);
        float now = animations == null ? 0 : looked(animations);
        if (pressed) {
            clearing = Jams.jammed(gun); // for that the key is to clear it, and it is not looked over
            if (clearing) PacketDistributor.sendToServer(new Jams.Payload());
        }
        // One whose pack has no animation for it is looked over at once.
        boolean none = animations == null || !animations.containPrototype("inspect") && !animations.containPrototype("inspect_empty");
        if (!clearing && (now >= HALF_WAY && was < HALF_WAY || pressed && none)) lookedUntil = Util.getMillis() + LOOKED;
        was = now;
    }

    /** How far through its animation the gun being looked over is, from 0 to 1; 0 if it is not. */
    private static float looked(AnimationController animations) {
        for (int track = 0; track < TRACKS; track++) {
            ObjectAnimationRunner runner = animations.getAnimation(track);
            if (runner != null && runner.getTransitionTo() != null) runner = runner.getTransitionTo();
            if (runner == null || !runner.isRunning() || !runner.getAnimation().name.startsWith("inspect")) continue;
            return runner.getProgressNs() / 1e9F / Math.max(0.05F, runner.getAnimation().getMaxEndTimeS());
        }
        return 0;
    }

    // --- drawing

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator() || !Tacz.known()) return;
        ItemStack gun = player.getMainHandItem();
        IGun item = IGun.getIGunOrNull(gun);
        GunDisplayInstance display = item == null ? null : TimelessAPI.getGunDisplay(gun).orElse(null);
        if (display == null) return;
        int right = graphics.guiWidth() - RIGHT, y = graphics.guiHeight() - 18;
        graphics.drawString(mc.font, gun.getHoverName(), right - mc.font.width(gun.getHoverName()), y, WHITE);
        y -= 17;
        if (display.getHUDTexture() != null) graphics.blit(display.getHUDTexture(), right - 39, y, 0, 0, 39, 13, 39, 13);
        long now = Util.getMillis();
        if (now < modeUntil) {
            FireMode mode = item.getFireMode(gun);
            String name = mode == FireMode.AUTO ? "auto" : mode == FireMode.BURST ? "burst" : "semi";
            Component text = Component.translatable("gui.apoc_guns.mode." + name);
            int x = right - 39 - 6 - mc.font.width(text);
            graphics.drawString(mc.font, text, x, y + 3, MUTED);
            graphics.blit(tacz("textures/hud/fire_mode_" + name + ".png"), x - 13, y + 2, 0, 0, 10, 10, 10, 10);
        }
        if (now >= lookedUntil) return;
        List<Component> lines = lines(player, gun, item);
        y -= 4 + LINE * lines.size();
        for (Component line : lines) {
            graphics.drawString(mc.font, line, right - mc.font.width(line), y, WHITE);
            y += LINE;
        }
    }

    /** How a gun with {@code left} of itself left does. */
    private static String condition(double left) {
        return left <= 0 ? "out" : left < GunsConfig.jamsBelow() ? "bad" : left < GunsConfig.spreadsBelow() ? "worn" : "good";
    }

    /** What there is to see of a gun looked over, and what there is for it. */
    private static List<Component> lines(LocalPlayer player, ItemStack gun, IGun item) {
        List<Component> lines = new ArrayList<>();
        if (!item.useInventoryAmmo(gun)) {
            int rounds = Loads.inMagazine(gun), chambered = Loads.inChamber(gun);
            Component there = chambered > 0 ? Component.translatable("gui.apoc_guns.looked.chambered", rounds, chambered) : Component.literal(String.valueOf(rounds));
            lines.add(Magazines.without(gun) ? Component.translatable("gui.apoc_guns.looked.without", there) : Component.translatable("gui.apoc_guns.looked.rounds", there, Loads.holds(gun)));
            if (rounds + chambered > 0) lines.add(Component.translatable("gui.apoc_guns.looked.next", RoundTypes.name(Loads.nextIn(gun))));
        }
        int spare = Magazines.spare(player.getInventory(), gun);
        lines.addFirst(Component.translatable("gui.apoc_guns.looked.wear." + condition(Wears.of(gun).left())));
        if (spare >= 0) {
            lines.add(Component.translatable("gui.apoc_guns.looked.magazines", spare));
        } else {
            int ammunition = ClientAmmoCount.get(player, gun, item);
            lines.add(Component.translatable("gui.apoc_guns.looked.ammunition", ammunition >= ClientAmmoCount.MAX_DISPLAY_COUNT ? "\u221e" : ammunition));
        }
        return lines;
    }
}
