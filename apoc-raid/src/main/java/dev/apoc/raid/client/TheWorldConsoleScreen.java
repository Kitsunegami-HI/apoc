package dev.apoc.raid.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.arcade.ArcadePayloads;
import dev.apoc.raid.arcade.PocketMcGame;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Playable 2009 PSP handheld screen for "The World" running "MyCraft 0.0.11a": a 160x90 software DDA voxel raycaster
 * with Classic Grass and Cobblestone, WASD + Space + Mouse/Arrow look, Left-Click break, Right-Click place.
 */
public final class TheWorldConsoleScreen extends Screen {
    private static final int FB_W = 160;
    private static final int FB_H = 90;
    private static final int LCD_W = 320;
    private static final int LCD_H = 180;

    private final Optional<BlockPos> blockPos;
    private final PocketMcGame game;
    private final int[] abgr = new int[FB_W * FB_H];
    private NativeImage image;
    private DynamicTexture texture;
    private ResourceLocation texId;

    private boolean keyW, keyA, keyS, keyD, keySpace, keyLeft, keyRight, keyUp, keyDown;
    private double lastMouseX = Double.NaN;
    private double lastMouseY = Double.NaN;
    private boolean dirty;
    private int lcdX, lcdY;

    public TheWorldConsoleScreen(Optional<BlockPos> blockPos, byte[] worldBytes) {
        super(Component.translatable("item.apoc_raid.the_world_console"));
        this.blockPos = blockPos;
        this.game = new PocketMcGame(worldBytes);
    }

    @Override
    protected void init() {
        lcdX = (width - LCD_W) / 2;
        lcdY = (height - LCD_H) / 2;
        if (image == null) {
            image = new NativeImage(FB_W, FB_H, false);
            texture = new DynamicTexture(image);
            texId = Minecraft.getInstance().getTextureManager().register("apoc_raid_the_world_lcd", texture);
        }
        int shellBottom = lcdY + LCD_H + 14;
        addRenderableWidget(Button.builder(Component.translatable("apoc_raid.arcade.console.reset"), btn -> {
            game.resetIsland();
            dirty = true;
            playClick(1.2f);
        }).bounds(lcdX + LCD_W - 72, shellBottom, 72, 18).build());
    }

    @Override
    public void tick() {
        double fwd = (keyW ? 1 : 0) - (keyS ? 1 : 0);
        double str = (keyD ? 1 : 0) - (keyA ? 1 : 0);
        if (keyLeft) game.turn(-0.11, 0);
        if (keyRight) game.turn(0.11, 0);
        if (keyUp) game.turn(0, 0.08);
        if (keyDown) game.turn(0, -0.08);
        game.tickMove(fwd, str, keySpace, 0.05);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);

        // Smooth camera look when moving cursor inside the PSP LCD area
        boolean inLcd = mouseX >= lcdX && mouseX < lcdX + LCD_W && mouseY >= lcdY && mouseY < lcdY + LCD_H;
        if (inLcd) {
            if (!Double.isNaN(lastMouseX)) {
                double dx = mouseX - lastMouseX;
                double dy = mouseY - lastMouseY;
                if (Math.abs(dx) < 60 && Math.abs(dy) < 60) {
                    game.turn(dx * 0.011, -dy * 0.009);
                }
            }
            lastMouseX = mouseX;
            lastMouseY = mouseY;
        } else {
            lastMouseX = Double.NaN;
            lastMouseY = Double.NaN;
        }

        // PSP Piano-Black Handheld Shell
        int shellL = lcdX - 64;
        int shellR = lcdX + LCD_W + 64;
        int shellT = lcdY - 22;
        int shellB = lcdY + LCD_H + 38;
        g.fill(shellL, shellT, shellR, shellB, 0xFF14161B);
        g.fill(shellL + 3, shellT + 3, shellR - 3, shellB - 3, 0xFF1F222A);
        // Silver trim border
        g.renderOutline(shellL + 2, shellT + 2, (shellR - shellL) - 4, (shellB - shellT) - 4, 0xFF8C94A6);
        // LCD recessed bezel
        g.fill(lcdX - 3, lcdY - 3, lcdX + LCD_W + 3, lcdY + LCD_H + 3, 0xFF0A0C0F);

        // Left D-pad (lights up with WASD)
        int dcx = shellL + 32;
        int dcy = lcdY + 62;
        g.fill(dcx - 6, dcy - 20, dcx + 6, dcy - 6, keyW ? 0xFF55FF55 : 0xFF343946);
        g.fill(dcx - 6, dcy + 6, dcx + 6, dcy + 20, keyS ? 0xFF55FF55 : 0xFF343946);
        g.fill(dcx - 20, dcy - 6, dcx - 6, dcy + 6, keyA ? 0xFF55FF55 : 0xFF343946);
        g.fill(dcx + 6, dcy - 6, dcx + 20, dcy + 6, keyD ? 0xFF55FF55 : 0xFF343946);
        g.fill(dcx - 6, dcy - 6, dcx + 6, dcy + 6, 0xFF282C36);
        // Analog nub
        g.fill(dcx - 9, dcy + 36, dcx + 9, dcy + 54, 0xFF2D313D);
        g.renderOutline(dcx - 9, dcy + 36, 18, 18, 0xFF596070);

        // Right PlayStation-style 4 face buttons (△ ○ × □)
        int bcx = shellR - 32;
        int bcy = lcdY + 72;
        g.fill(bcx - 6, bcy - 22, bcx + 6, bcy - 10, keyUp ? 0xFF66FFAA : 0xFF2B303C);
        g.fill(bcx - 6, bcy + 10, bcx + 6, bcy + 22, keySpace ? 0xFF66B2FF : 0xFF2B303C);
        g.fill(bcx - 22, bcy - 6, bcx - 10, bcy + 6, game.selected == PocketMcGame.GRASS ? 0xFFFF88CC : 0xFF2B303C);
        g.fill(bcx + 10, bcy - 6, bcx + 22, bcy + 6, game.selected == PocketMcGame.COBBLE ? 0xFFFF6666 : 0xFF2B303C);
        g.drawCenteredString(font, "△", bcx, bcy - 20, 0xFF55EEAA);
        g.drawCenteredString(font, "×", bcx, bcy + 12, 0xFF66AAFF);
        g.drawCenteredString(font, "□", bcx - 16, bcy - 4, 0xFFFF88CC);
        g.drawCenteredString(font, "○", bcx + 16, bcy - 4, 0xFFFF6666);
        // Power LED (green)
        g.fill(shellR - 14, lcdY + 18, shellR - 9, lcdY + 26, 0xFF33FF55);

        // Render software 3D voxel framebuffer onto DynamicTexture
        game.renderAbgr(abgr, FB_W, FB_H);
        for (int y = 0; y < FB_H; y++) {
            int row = y * FB_W;
            for (int x = 0; x < FB_W; x++) {
                image.setPixelRGBA(x, y, abgr[row + x]);
            }
        }
        texture.upload();
        g.blit(texId, lcdX, lcdY, LCD_W, LCD_H, 0, 0, FB_W, FB_H, FB_W, FB_H);

        // Retro Alpha top-left version text + selected block badge on LCD
        g.drawString(font, "MyCraft 0.0.11a", lcdX + 4, lcdY + 4, 0xFFFFFFFF, true);
        Component sel = Component.translatable(game.selected == PocketMcGame.GRASS
                ? "apoc_raid.arcade.console.grass" : "apoc_raid.arcade.console.cobble");
        g.drawString(font, sel, lcdX + 4, lcdY + LCD_H - 12, 0xFFFFFF88, true);

        // Header & bottom controls bar on the PSP shell
        g.drawCenteredString(font, Component.translatable("apoc_raid.arcade.console.brand"), width / 2, shellT + 7, 0xFFD0D8E8);
        g.drawString(font, Component.translatable("apoc_raid.arcade.console.controls"), lcdX, lcdY + LCD_H + 18, 0xFFA0A8B8, false);

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (mouseX >= lcdX && mouseX < lcdX + LCD_W && mouseY >= lcdY && mouseY < lcdY + LCD_H) {
            if (button == 0) {
                if (game.breakTarget()) {
                    dirty = true;
                    playClick(0.85f);
                }
                return true;
            } else if (button == 1) {
                if (game.placeTarget()) {
                    dirty = true;
                    playClick(1.25f);
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            game.selected = game.selected == PocketMcGame.GRASS ? PocketMcGame.COBBLE : PocketMcGame.GRASS;
            playClick(1.5f);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_W) { keyW = true; return true; }
        if (keyCode == GLFW.GLFW_KEY_S) { keyS = true; return true; }
        if (keyCode == GLFW.GLFW_KEY_A) { keyA = true; return true; }
        if (keyCode == GLFW.GLFW_KEY_D) { keyD = true; return true; }
        if (keyCode == GLFW.GLFW_KEY_SPACE) { keySpace = true; return true; }
        if (keyCode == GLFW.GLFW_KEY_LEFT) { keyLeft = true; return true; }
        if (keyCode == GLFW.GLFW_KEY_RIGHT) { keyRight = true; return true; }
        if (keyCode == GLFW.GLFW_KEY_UP) { keyUp = true; return true; }
        if (keyCode == GLFW.GLFW_KEY_DOWN) { keyDown = true; return true; }
        if (keyCode == GLFW.GLFW_KEY_1) { game.selected = PocketMcGame.GRASS; playClick(1.4f); return true; }
        if (keyCode == GLFW.GLFW_KEY_2) { game.selected = PocketMcGame.COBBLE; playClick(1.6f); return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_W) keyW = false;
        if (keyCode == GLFW.GLFW_KEY_S) keyS = false;
        if (keyCode == GLFW.GLFW_KEY_A) keyA = false;
        if (keyCode == GLFW.GLFW_KEY_D) keyD = false;
        if (keyCode == GLFW.GLFW_KEY_SPACE) keySpace = false;
        if (keyCode == GLFW.GLFW_KEY_LEFT) keyLeft = false;
        if (keyCode == GLFW.GLFW_KEY_RIGHT) keyRight = false;
        if (keyCode == GLFW.GLFW_KEY_UP) keyUp = false;
        if (keyCode == GLFW.GLFW_KEY_DOWN) keyDown = false;
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    private void playClick(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.STONE_PLACE, pitch, 0.35f));
    }

    @Override
    public void onClose() {
        if (dirty) {
            PacketDistributor.sendToServer(new ArcadePayloads.SaveConsoleWorld(blockPos, game.pack()));
        }
        super.onClose();
    }

    /** However the screen goes (closed, or another screen opened over it), its LCD texture is let go of with it. */
    @Override
    public void removed() {
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(texId);
            texture = null;
            image = null;
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
