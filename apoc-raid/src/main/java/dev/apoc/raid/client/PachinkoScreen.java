package dev.apoc.raid.client;

import dev.apoc.raid.arcade.ArcadePayloads;
import dev.apoc.raid.arcade.PachinkoRound;
import dev.apoc.raid.arcade.PachinkoSim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Interactive 2D-physics Japanese Pachinko parlor UI: hold Space or drag/hold the launch knob to fire steel balls
 * through staggered brass pins into the central Tulip pocket, triggering 3-reel spins, REACH suspense, and 777 FEVER
 * cascades while syncing high scores and world-visible jackpot fireworks to the placed cabinet.
 */
public final class PachinkoScreen extends Screen {
    private static final int BOARD_PX_W = 180;
    private static final int BOARD_PX_H = 220;
    private static final int SIDE_W = 126;

    private final long session;
    private int frame;
    private final String ownerName;
    private final boolean isOwner;
    private final long cost;
    private final int ballsPerBuy;
    private final boolean walletPresent;

    private int highScore;
    private String highScorer;
    private long balance;
    private Component statusMsg = Component.empty();
    private int statusTimer;

    private final PachinkoSim sim;
    private float launchPower = 0.65f;
    private boolean holdingFire;
    private boolean draggingKnob;
    private int boardX, boardY, panelX;
    private int animTick;

    public PachinkoScreen(ArcadePayloads.OpenPachinko data) {
        super(Component.translatable("item.apoc_raid.pachinko_machine"));
        this.session = data.session();
        this.ownerName = data.ownerName();
        this.isOwner = data.isOwner();
        this.cost = data.cost();
        this.ballsPerBuy = data.ballsPerBuy();
        this.highScore = data.highScore();
        this.highScorer = data.highScorer();
        this.balance = data.balance();
        this.walletPresent = data.walletPresent();
        this.sim = new PachinkoSim(session == 0 ? System.nanoTime() : session);
        if (isOwner) {
            sim.trayBalls = ballsPerBuy;
        }
    }

    public void onBallsResult(ArcadePayloads.PachinkoBallsResult res) {
        if (res.session() != session) return;
        if (res.ballsGranted() > 0) {
            sim.trayBalls += res.ballsGranted();
            playUi(SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 0.5f);
        } else {
            playUi(SoundEvents.VILLAGER_NO, 1.0f, 0.5f);
        }
        this.balance = res.newBalance();
        this.statusMsg = Component.translatable(res.messageKey(), cost, ballsPerBuy);
        this.statusTimer = 80;
    }

    @Override
    protected void init() {
        int totalW = BOARD_PX_W + SIDE_W + 16;
        boardX = (width - totalW) / 2;
        boardY = (height - BOARD_PX_H) / 2;
        panelX = boardX + BOARD_PX_W + 10;

        Component buyLabel = (isOwner || !walletPresent || cost <= 0)
                ? Component.translatable("apoc_raid.arcade.pachinko.free_refill", ballsPerBuy)
                : Component.translatable("apoc_raid.arcade.pachinko.buy_balls", cost, ballsPerBuy);

        addRenderableWidget(Button.builder(buyLabel, btn -> {
            if (session == 0) {
                onBallsResult(new ArcadePayloads.PachinkoBallsResult(0, ballsPerBuy, balance, "apoc_raid.arcade.pachinko.owner_free"));
            } else {
                PacketDistributor.sendToServer(new ArcadePayloads.PachinkoBuyBalls(session));
            }
        }).bounds(panelX + 4, boardY + 114, SIDE_W - 8, 22).build());
    }

    @Override
    public void tick() {
        animTick++;
        if (statusTimer > 0) statusTimer--;
        // Run 2 physics sub-steps per MC tick (~40Hz smooth motion)
        for (int step = 0; step < 2; step++) {
            if (holdingFire && sim.launch(launchPower)) {
                sendInput(launchPower, false);
                playUi(SoundEvents.DISPENSER_DISPENSE, 1.8f, 0.12f);
            }
            PachinkoSim.Event ev = sim.tick();
            frame++;
            if (ev == PachinkoSim.Event.JACKPOT || frame % PachinkoRound.SYNC_FRAMES == 0) sendInput(0, false);
            handleSimEvent(ev);
        }
    }

    private void handleSimEvent(PachinkoSim.Event ev) {
        switch (ev) {
            case PIN_HIT -> {
                if (animTick % 2 == 0) playUi(SoundEvents.CHAIN_HIT, 1.9f, 0.08f);
            }
            case START_POCKET -> playUi(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.3f, 0.45f);
            case SIDE_POCKET -> playUi(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.6f, 0.3f);
            case REACH -> playUi(SoundEvents.NOTE_BLOCK_PLING.value(), 1.5f, 0.65f);
            case FEVER_CATCH -> playUi(SoundEvents.AMETHYST_BLOCK_CHIME, 1.8f, 0.35f);
            case JACKPOT -> {
                playUi(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.25f, 0.8f);
                if (sim.bestScore > highScore) {
                    highScore = sim.bestScore;
                    highScorer = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getScoreboardName() : "";
                }
            }
            default -> {}
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);

        boolean fever = sim.feverTicks > 0;
        int frameColor = fever ? ((animTick % 6 < 3) ? 0xFFFF3388 : 0xFFFFD844) : 0xFF7B3B24;
        // Outer cabinet frame
        g.fill(boardX - 6, boardY - 6, panelX + SIDE_W + 6, boardY + BOARD_PX_H + 6, 0xFF1A1219);
        g.renderOutline(boardX - 5, boardY - 5, (panelX + SIDE_W + 5) - (boardX - 5), BOARD_PX_H + 10, frameColor);

        // Playfield background
        int bg = fever ? 0xFF281236 : 0xFF101930;
        g.fill(boardX, boardY, boardX + BOARD_PX_W, boardY + BOARD_PX_H, bg);
        g.renderOutline(boardX + 10, boardY + 10, BOARD_PX_W - 20, BOARD_PX_H - 18, 0xFFAA8844);

        // Central 3-Reel Digital LCD (62..118, 76..118)
        int lcdL = boardX + 62, lcdT = boardY + 76, lcdR = boardX + 118, lcdB = boardY + 118;
        int lcdBorder = fever ? 0xFFFFD844 : (sim.reachActive ? ((animTick % 8 < 4) ? 0xFFFF3344 : 0xFFFFFFFF) : 0xFF44AAFF);
        g.fill(lcdL, lcdT, lcdR, lcdB, 0xFF080A12);
        g.renderOutline(lcdL, lcdT, lcdR - lcdL, lcdB - lcdT, lcdBorder);
        String digits = sim.reels[0] + " " + sim.reels[1] + " " + sim.reels[2];
        int digitColor = fever ? 0xFFFFEA44 : (sim.reachActive ? 0xFFFF4466 : 0xFF66EEFF);
        g.drawCenteredString(font, digits, boardX + 90, lcdT + 14, digitColor);
        if (fever) {
            g.drawCenteredString(font, "FEVER!", boardX + 90, lcdT + 27, 0xFFFF55AA);
        } else if (sim.reachActive) {
            g.drawCenteredString(font, "REACH!", boardX + 90, lcdT + 27, 0xFFFF4444);
        } else {
            g.drawCenteredString(font, "777", boardX + 90, lcdT + 27, 0xFF556688);
        }

        // Start Tulip Pocket & Side Bonus Pockets
        g.fill(boardX + 79, boardY + 151, boardX + 101, boardY + 161, 0xFFCC2244);
        g.drawCenteredString(font, "IN", boardX + 90, boardY + 152, 0xFFFFEE88);
        g.fill(boardX + 26, boardY + 146, boardX + 42, boardY + 156, 0xFF2288AA);
        g.fill(boardX + 138, boardY + 146, boardX + 154, boardY + 156, 0xFF2288AA);

        // Bottom FEVER Attacker Gate
        if (fever) {
            g.fill(boardX + 62, boardY + 190, boardX + 118, boardY + 202, 0xFFFFAA00);
            g.drawCenteredString(font, "+15", boardX + 90, boardY + 192, 0xFF220011);
        } else {
            g.fill(boardX + 72, boardY + 194, boardX + 108, boardY + 199, 0xFF333846);
        }

        // Brass pins
        for (PachinkoSim.Pin pin : sim.pins) {
            int px = boardX + Math.round(pin.x());
            int py = boardY + Math.round(pin.y());
            g.fill(px - 2, py - 2, px + 2, py + 2, 0xFFE2B94A);
            g.fill(px - 1, py - 1, px + 1, py + 1, 0xFFFFF2A8);
        }

        // Gleaming steel balls
        for (PachinkoSim.Ball ball : sim.balls) {
            int bx = boardX + Math.round(ball.x);
            int by = boardY + Math.round(ball.y);
            g.fill(bx - 3, by - 3, bx + 3, by + 3, 0xFFAAB8CC);
            g.fill(bx - 2, by - 2, bx + 2, by + 2, 0xFFE8F0FF);
            g.fill(bx - 2, by - 2, bx, by, 0xFFFFFFFF);
        }

        // Right Side Parlor Panel
        g.fill(panelX, boardY, panelX + SIDE_W, boardY + BOARD_PX_H, 0xFF1E1A26);
        g.drawCenteredString(font, Component.translatable("apoc_raid.arcade.pachinko.title"), panelX + SIDE_W / 2, boardY + 6, 0xFFFFC855);
        Component ownerLine = isOwner
                ? Component.translatable("apoc_raid.arcade.pachinko.owner_you")
                : Component.translatable("apoc_raid.arcade.pachinko.owner_other", ownerName.isEmpty() ? "?" : ownerName);
        g.drawString(font, ownerLine, panelX + 6, boardY + 22, isOwner ? 0xFF66FF88 : 0xFFFFAA55, false);

        g.drawString(font, Component.translatable("apoc_raid.arcade.pachinko.balls", sim.trayBalls), panelX + 6, boardY + 40, 0xFFFFFFFF, false);
        g.drawString(font, Component.translatable("apoc_raid.arcade.pachinko.score", sim.score), panelX + 6, boardY + 54, 0xFF66EEFF, false);
        g.drawString(font, Component.translatable("apoc_raid.arcade.pachinko.best", Math.max(highScore, sim.bestScore)), panelX + 6, boardY + 68, 0xFFFFD844, false);
        if (walletPresent && !isOwner) {
            g.drawString(font, Component.translatable("apoc_raid.arcade.pachinko.wallet", balance), panelX + 6, boardY + 84, 0xFFCCCCCC, false);
        }
        if (statusTimer > 0) {
            g.drawString(font, statusMsg, panelX + 6, boardY + 98, 0xFFFFCC66, false);
        }

        // Launch Power Gauge & Rotary Handle area (y: 146..212)
        int knobX = panelX + 8;
        int knobY = boardY + 150;
        int knobW = SIDE_W - 16;
        g.drawString(font, Component.translatable("apoc_raid.arcade.pachinko.power", Math.round(launchPower * 100)), knobX, knobY, 0xFFDDDDDD, false);
        g.fill(knobX, knobY + 12, knobX + knobW, knobY + 24, 0xFF0E1018);
        int fillW = Math.round(knobW * launchPower);
        g.fill(knobX + 1, knobY + 13, knobX + fillW - 1, knobY + 23, holdingFire ? 0xFFFF5533 : 0xFF44CC88);
        g.renderOutline(knobX, knobY + 12, knobW, 12, 0xFF8892AA);

        int fireBtnY = knobY + 30;
        g.fill(knobX, fireBtnY, knobX + knobW, fireBtnY + 24, holdingFire ? 0xFFCC2244 : 0xFF334466);
        g.renderOutline(knobX, fireBtnY, knobW, 24, 0xFFFFC855);
        g.drawCenteredString(font, Component.translatable("apoc_raid.arcade.pachinko.fire"), knobX + knobW / 2, fireBtnY + 8, 0xFFFFFFFF);

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        int knobX = panelX + 8, knobY = boardY + 150, knobW = SIDE_W - 16;
        if (mouseX >= knobX && mouseX <= knobX + knobW && mouseY >= knobY + 10 && mouseY <= knobY + 28) {
            draggingKnob = true;
            launchPower = (float) Math.max(0.25, Math.min(1.0, (mouseX - knobX) / knobW));
            return true;
        }
        if (mouseX >= knobX && mouseX <= knobX + knobW && mouseY >= knobY + 30 && mouseY <= knobY + 56) {
            holdingFire = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingKnob) {
            int knobX = panelX + 8, knobW = SIDE_W - 16;
            launchPower = (float) Math.max(0.25, Math.min(1.0, (mouseX - knobX) / knobW));
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingKnob = false;
        holdingFire = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_SPACE) { holdingFire = true; return true; }
        if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_A) {
            launchPower = Math.max(0.25f, launchPower - 0.08f);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT || keyCode == GLFW.GLFW_KEY_D) {
            launchPower = Math.min(1.0f, launchPower + 0.08f);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_SPACE) holdingFire = false;
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    private void playUi(net.minecraft.sounds.SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    private void sendInput(float power, boolean finish) {
        if (session != 0 && Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(new ArcadePayloads.PachinkoInput(session, frame, power, finish));
    }

    /** However the screen goes: closed, or another screen opened over it. */
    @Override
    public void removed() {
        sendInput(0, true);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
