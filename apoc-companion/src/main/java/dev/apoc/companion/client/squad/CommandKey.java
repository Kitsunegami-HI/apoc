package dev.apoc.companion.client.squad;

import com.mojang.blaze3d.platform.InputConstants;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.squad.SquadConfig;
import dev.apoc.companion.squad.SquadPayloads;
import dev.apoc.companion.squad.Wheel;
import dev.apoc.companion.squad.WheelEntry;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * The squad command key (design doc: companions, squad AI, the command key), left Alt by default: nothing in vanilla, our
 * mods or TaCZ takes Alt alone. A tap pings what the crosshair is on; held, it opens the order wheel on it, the mouse
 * picks a sector and letting go gives it (letting go in the middle gives nothing). How a press reads, {@link KeyGesture}
 * says. While the wheel is open the view holds still and the mouse moves the wheel's pointer instead.
 *
 * <p>Another key pressed while it is held spoils the press, as TaCZ's Alt+R and Alt+T must: but not the keys one moves
 * with (walking, jumping, sneaking, sprinting) nor the screenshot key, which no one presses to mean Alt+something.
 *
 * <p>The mouse wheel turned while it is held (the lead, 2026-12-19) steps whom the orders are for through the whole squad
 * and each of his own companions, round and round (the server's {@code Squads#step}), and not the hotbar: shown in the
 * wheel's middle, and in a line under the crosshair while the key is held.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class CommandKey {
    public static final KeyMapping KEY = new KeyMapping("key.apoc_companion.command", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_ALT, "key.categories.apoc_companion");
    /** The mouse sensitivity at which vanilla turns the view by nothing ({@code MouseHandler#turnPlayer}: s × 0.6 + 0.2 = 0). */
    private static final double STILL = -(double) 0.2F / (double) 0.6F;
    /** GUI pixels the pointer moves per GUI pixel of mouse travel. */
    private static final float POINTER_SPEED = 0.8f;

    private static final KeyGesture GESTURE = new KeyGesture();
    /** What the wheel opened on; null while it is shut. */
    private static @Nullable Aiming.Aimed wheelOn;
    private static boolean companyPage;
    /** Where the mouse was taken from (screen pixels), and the pointer, in GUI pixels from the wheel's middle. */
    private static double originX, originY;
    private static float pointerX, pointerY;
    /** A scene holds the wheel open with the pointer where it put it, the key up. Development only. */
    private static boolean staged;

    private CommandKey() {}

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        event.register(KEY);
    }

    // --- reading the key

    @SubscribeEvent
    static void key(InputEvent.Key event) {
        InputConstants.Key key = InputConstants.getKey(event.getKey(), event.getScanCode());
        if (KEY.getKey().equals(key)) ours(event.getAction());
        else if (event.getAction() == GLFW.GLFW_PRESS && GESTURE.down() && !movement(Minecraft.getInstance().options, key)) handle(GESTURE.other());
    }

    /** The mouse wheel while the key is held: whom the orders are for, a notch at a time (down the list: rolled down). */
    @SubscribeEvent
    static void scroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!GESTURE.down() || !usable(mc)) return;
        event.setCanceled(true);
        double dy = event.getScrollDeltaY();
        if (dy == 0) return;
        if (wheelOn != null && mc.options.keySprint.isDown() && !mc.options.keyShift.isDown()
                && SquadClient.downtime() && !(wheelOn.entity() instanceof dev.apoc.companion.CompanionEntity c && c.reserve())
                && wheelOn.kind() == dev.apoc.companion.squad.PingKind.MINE) {
            companyPage = dy < 0;
            return;
        }
        GESTURE.scrolled();
        if (connected(mc)) PacketDistributor.sendToServer(new SquadPayloads.RecipientPayload(dy < 0 ? 1 : -1));
    }

    /** For one who binds it to a mouse button. */
    @SubscribeEvent
    static void mouse(InputEvent.MouseButton.Post event) {
        if (KEY.getKey().equals(InputConstants.Type.MOUSE.getOrCreate(event.getButton()))) ours(event.getAction());
    }

    private static void ours(int action) {
        Minecraft mc = Minecraft.getInstance();
        if (action == GLFW.GLFW_PRESS) {
            // isDown honours the key's context (no screen open), and apoc-medical's word for a player who is down.
            if (KEY.isDown() && usable(mc)) handle(GESTURE.press(Util.getMillis()));
        } else if (action == GLFW.GLFW_RELEASE) {
            if (mc.isWindowActive() && usable(mc)) handle(GESTURE.release(Util.getMillis()));
            else {
                handle(GESTURE.abort());
                GESTURE.reset();
            }
        }
    }

    /** Each frame: the wheel opens once the key is held long enough, and its pointer follows the mouse. */
    @SubscribeEvent
    static void frame(RenderFrameEvent.Pre event) {
        if (staged || !GESTURE.down()) return;
        Minecraft mc = Minecraft.getInstance();
        boolean held = held(mc);
        if (!held || !usable(mc) || !mc.isWindowActive()) {
            handle(GESTURE.abort());
            if (!held) GESTURE.reset();
            return;
        }
        handle(GESTURE.tick(Util.getMillis()));
        if (GESTURE.wheelOpen()) point(mc);
    }

    /** While the wheel is open the view does not turn: the mouse is the pointer's. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void turn(CalculatePlayerTurnEvent event) {
        if (wheelOn != null) {
            event.setMouseSensitivity(STILL);
            event.setCinematicCameraEnabled(false);
        }
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        GESTURE.reset();
        wheelOn = null;
        staged = false;
        SquadClient.clear();
    }

    private static boolean usable(Minecraft mc) {
        return mc.screen == null && mc.getOverlay() == null && mc.player != null && mc.level != null && !mc.player.isSpectator();
    }

    /** Whether the key is down on the keyboard (or mouse) right now. */
    private static boolean held(Minecraft mc) {
        InputConstants.Key key = KEY.getKey();
        long window = mc.getWindow().getWindow();
        if (key.getType() == InputConstants.Type.MOUSE) return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        return key.getValue() != InputConstants.UNKNOWN.getValue() && InputConstants.isKeyDown(window, key.getValue());
    }

    /** The keys one moves with, and the screenshot key: pressing them while the key is held spoils nothing. */
    private static boolean movement(Options o, InputConstants.Key key) {
        for (KeyMapping m : new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint, o.keyScreenshot}) {
            if (m.getKey().equals(key)) return true;
        }
        return false;
    }

    // --- what a press comes to

    private static void handle(KeyGesture.Result result) {
        Minecraft mc = Minecraft.getInstance();
        switch (result) {
            case TAP -> tap(mc);
            case OPEN -> open(mc);
            case ISSUE -> issue(mc);
            case CANCEL -> wheelOn = null;
            case NONE -> {}
        }
    }

    private static void tap(Minecraft mc) {
        Aiming.Aimed aimed = Aiming.aim(mc, SquadConfig.range(), mc.getTimer().getGameTimeDeltaPartialTick(true));
        if (aimed != null && connected(mc)) PacketDistributor.sendToServer(new SquadPayloads.PingPayload(aimed.aim()));
    }

    private static void open(Minecraft mc) {
        companyPage = false;
        wheelOn = Aiming.aim(mc, SquadConfig.range(), mc.getTimer().getGameTimeDeltaPartialTick(true));
        if (wheelOn == null) {
            GESTURE.abort();
            return;
        }
        originX = mc.mouseHandler.xpos();
        originY = mc.mouseHandler.ypos();
        pointerX = pointerY = 0;
    }

    private static void issue(Minecraft mc) {
        Aiming.Aimed on = wheelOn;
        WheelEntry entry = hovered();
        wheelOn = null;
        if (on != null && entry != null && entry.enabled() && connected(mc)) PacketDistributor.sendToServer(new SquadPayloads.WheelPayload(on.aim(), entry));
    }

    private static boolean connected(Minecraft mc) {
        return mc.getConnection() != null && mc.getConnection().hasChannel(SquadPayloads.PingPayload.TYPE);
    }

    /** The pointer follows the mouse, kept within the wheel's rim: past it, the mouse drags its origin along. */
    private static void point(Minecraft mc) {
        double scale = mc.getWindow().getGuiScale();
        double sx = mc.mouseHandler.xpos(), sy = mc.mouseHandler.ypos();
        float px = (float) ((sx - originX) / scale * POINTER_SPEED), py = (float) ((sy - originY) / scale * POINTER_SPEED);
        float rim = WheelLayer.outer(mc.getWindow().getGuiScaledHeight());
        float length = (float) Math.sqrt(px * px + py * py);
        if (length > rim) {
            px *= rim / length;
            py *= rim / length;
            originX = sx - px * scale / POINTER_SPEED;
            originY = sy - py * scale / POINTER_SPEED;
        }
        pointerX = px;
        pointerY = py;
    }

    // --- for the wheel's drawing

    static @Nullable Aiming.Aimed wheelOn() {
        return wheelOn;
    }

    /** Whether the key is held now (a scene's wheel too): whom the orders are for shows. */
    static boolean held() {
        return GESTURE.down() || staged;
    }

    static float pointerX() {
        return pointerX;
    }

    static float pointerY() {
        return pointerY;
    }

    /** The sector the pointer is over; -1 in the middle. */
    static int hoveredSlot() {
        Minecraft mc = Minecraft.getInstance();
        return Wheel.slotAt(pointerX, pointerY, WheelLayer.inner(mc.getWindow().getGuiScaledHeight()));
    }

    /** What letting go now would give; null for nothing. */
    static @Nullable WheelEntry hovered() {
        Aiming.Aimed on = wheelOn;
        int slot = hoveredSlot();
        return on == null || slot < 0 ? null : slots(on)[slot];
    }

    /**
     * What the wheel offers on {@code on}: a block's side may be blown through (a wall); on a door or wall he has ordered his
     * companions to, the word to go in.
     */
    static WheelEntry[] slots(Aiming.Aimed on) {
        Minecraft mc = Minecraft.getInstance();
        boolean wall = false;
        if (on.kind() == dev.apoc.companion.squad.PingKind.GROUND && on.aim().what() == dev.apoc.companion.squad.Seen.What.BLOCK
                && on.aim().face().getAxis().isHorizontal() && mc.level != null) {
            wall = !mc.level.getBlockState(on.aim().block()).getCollisionShape(mc.level, on.aim().block()).isEmpty();
        }
        if (!staged && mc.options.keyShift.isDown()) return Wheel.field(on.kind());
        if (on.entity() instanceof dev.apoc.companion.CompanionEntity reserve && reserve.reserve()) {
            var choices = Wheel.slots(on.kind(), wall, SquadClient.ordered(on));
            for (int i = 0; i < choices.length; i++) if (choices[i] == WheelEntry.OFFER_FOOD) choices[i] = null;
            return choices;
        }
        if (!staged && mc.options.keySprint.isDown() && SquadClient.downtime()
                && on.kind() == dev.apoc.companion.squad.PingKind.MINE) {
            var choices = companyPage ? Wheel.company() : Wheel.social();
            if (!(on.entity() instanceof dev.apoc.companion.CompanionEntity c)
                    || c.togetherPose() != dev.apoc.companion.bond.Together.Pose.OFFER) choices[7] = companyPage ? WheelEntry.MARK : WheelEntry.SNUG;
            return choices;
        }
        return Wheel.slots(on.kind(), wall, SquadClient.ordered(on));
    }

    // --- for the development scenes (not in the jar)

    /** A tap, as if the key were tapped now. */
    public static void stageTap() {
        tap(Minecraft.getInstance());
    }

    /** The wheel open on what the crosshair is on, the pointer over {@code slot} (-1: the middle), until {@link #stageClose}. */
    public static void stageWheel(int slot) {
        Minecraft mc = Minecraft.getInstance();
        staged = true;
        open(mc);
        float r = (WheelLayer.inner(mc.getWindow().getGuiScaledHeight()) + WheelLayer.outer(mc.getWindow().getGuiScaledHeight())) / 2;
        pointerX = slot < 0 ? 0 : (float) Math.sin(Wheel.angleOf(slot)) * r;
        pointerY = slot < 0 ? 0 : (float) -Math.cos(Wheel.angleOf(slot)) * r;
    }

    public static boolean stagedWheel() {
        return staged;
    }

    /** Lets go of a staged wheel, giving what the pointer is on if {@code give}. */
    public static void stageClose(boolean give) {
        Minecraft mc = Minecraft.getInstance();
        if (give) issue(mc);
        wheelOn = null;
        staged = false;
    }
}
