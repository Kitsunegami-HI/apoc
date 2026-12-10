package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalClientConfig;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.DrugSync;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.BodyWatch;
import dev.apoc.medical.net.ClientBody;
import dev.apoc.medical.net.TreatPackets;
import dev.apoc.ui.Skins;
import dev.apoc.ui.client.DropCheck;
import dev.apoc.ui.client.DropTarget;
import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.TextBlock;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiIcon;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import dev.apoc.ui.client.UiSprites;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The medical screen (#135): the player's own body or that of another near, part by part, with the wounds one can see; a
 * drug dragged from the inventory onto a part is used there. It asks the server and shows what the server says
 * ({@code Treatments}, {@link BodyWatch}); shutting it stops the use.
 *
 * <p>An overdose, an infection and the like show as symptoms only, never by name or number (design doc, medical).
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class MedicalScreen extends UiScreen {
    /** How long the server's refusal stays on show, in milliseconds. */
    private static final long NOTICE = 3000;

    private final LocalPlayer player;
    private final AbstractClientPlayer patient;
    private Part picked = Part.CHEST;
    private @Nullable Component notice;
    private long noticed;
    private BodyFigure figure;
    private TextBlock details, whole;
    private Rect head, health, bar;

    MedicalScreen(LocalPlayer player, AbstractClientPlayer patient) {
        super(patient == player ? Component.translatable("apoc_medical.screen.title")
                : Component.translatable("apoc_medical.screen.title.other", patient.getDisplayName()));
        this.player = player;
        this.patient = patient;
        if (patient != player) PacketDistributor.sendToServer(new BodyWatch.Look(patient.getId()));
    }

    @Override
    public UiSkin skin() {
        return UiSkin.of(Skins.LEDGER);
    }

    private @Nullable BodyState state() {
        return patient == player ? ClientBody.get() : ClientBody.of(patient.getId());
    }

    @Override
    protected void init() {
        int gap = UiSkin.get().gap();
        Panel panel = addPanel(new Panel(Rect.centred(width, height, Math.min(width - 16, 340), Math.min(height - 8, 264)), title));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect body = panel.content();
        Rect lower = body.bottom(ItemGrid.inventoryHeight());
        bar = body.withoutBottom(lower.height() + gap).bottom(11);
        Rect upper = body.withoutBottom(lower.height() + bar.height() + 2 * gap);

        int scale = Math.max(1, upper.height() / BodyFigure.HEIGHT);
        figure = addRenderableWidget(new BodyFigure(upper.x(), upper.y(), scale, patient, this::state, () -> picked, p -> picked = p));
        for (Part p : Part.ALL) {
            addDropTarget(DropTarget.region(() -> figure.rectOf(p), drag -> check(drag.stack(), p), (drag, r) -> use(drag.slot(), p)));
        }

        Rect right = upper.withoutLeft(figure.getWidth() + 2 * gap);
        head = right.top(10);
        health = right.withoutTop(12).top(UiSkin.get().metric(UiSkin.PROGRESS_HEIGHT));
        details = addRenderableWidget(new TextBlock(right.withoutTop(12 + health.height() + gap)));
        ItemGrid inventory = addRenderableWidget(ItemGrid.playerInventory(lower.x(), lower.y(), player.getInventory())
                .draggable(!Downed.is(player))
                .dimmed(slot -> !player.getInventory().getItem(slot).isEmpty() && drug(player.getInventory().getItem(slot)) == null));
        whole = addRenderableWidget(new TextBlock(lower.withoutLeft(inventory.getWidth() + 2 * gap)));
        addDrawn((g, x, y, t) -> draw(g));
    }

    // --- using drugs

    private static @Nullable DrugSync.Info drug(ItemStack stack) {
        return stack.isEmpty() ? null : DrugSync.info(stack.getItem());
    }

    private DropCheck check(ItemStack stack, Part part) {
        DrugSync.Info drug = drug(stack);
        BodyState body = state();
        if (drug == null || body == null) return DropCheck.IGNORE;
        Component why = drug.rule().whyNot(part, body.parts().get(part.ordinal()), body.down().lethal(), body.down().stabilized());
        return why == null ? DropCheck.OK : DropCheck.deny(why);
    }

    private void use(int slot, Part part) {
        picked = part;
        notice = null;
        PacketDistributor.sendToServer(new TreatPackets.UseOnPart(patient.getId(), slot, part.id()));
    }

    /** What the server puts in the action bar, which the screen covers: why it refused a drug. */
    @SubscribeEvent
    static void told(ClientChatReceivedEvent.System event) {
        if (event.isOverlay() && Minecraft.getInstance().screen instanceof MedicalScreen screen) {
            screen.notice = event.getMessage();
            screen.noticed = Util.getMillis();
        }
    }

    // --- what it says

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        BodyState body = state();
        details.lines(body == null ? List.of() : details(body));
        whole.lines(body == null ? List.of() : whole(body));
        super.render(g, mouseX, mouseY, partialTick);
    }

    /** The picked part's name, state and health; and, between the figure and the inventory, what is under way. */
    private void draw(GuiGraphics g) {
        UiSkin skin = UiSkin.get();
        BodyState body = state();
        if (body != null) {
            BodyState.PartState part = body.parts().get(picked.ordinal());
            boolean lethal = picked == Part.CHEST && body.down().lethal();
            Component hp = Component.translatable("apoc_medical.screen.hp", number(part.hp()), number(part.max()));
            Component name = Component.translatable("apoc_medical.screen.part", BodyFigure.name(picked), condition(part, lethal));
            UiDraw.textIn(g, name, head.withoutRight(UiDraw.font().width(hp) + 4), skin.colour(UiSkin.TITLE));
            UiDraw.textIn(g, hp, head, skin.colour(UiSkin.BODY), UiDraw.Align.RIGHT);
            UiDraw.sprite(g, UiSprites.PROGRESS_TRACK, health);
            UiDraw.fill(g, share(health.inset(1), part.hp() / Math.max(part.max(), 1e-3f)),
                    HudMath.partColor(part, lethal, MedicalClientConfig.bodyHudColorBlind()));
        }
        ClientTreatment.Use use = ClientTreatment.use(player.getId());
        if (use != null) {
            UiDraw.sprite(g, UiSprites.PROGRESS_TRACK, bar);
            Rect done = share(bar, use.progress(0));
            // Too short a fill would squeeze its nine-slice ends together.
            if (done.width() >= 4) UiDraw.sprite(g, UiSprites.PROGRESS_FILL, done);
            Component what = Component.translatable("apoc_medical.screen.using", use.under().item().getDescription(),
                    Component.translatable("apoc_medical.part." + use.under().part()));
            UiDraw.textIn(g, what, bar, skin.colour(UiSkin.BODY), UiDraw.Align.CENTRE);
        } else if (notice != null && Util.getMillis() - noticed < NOTICE) {
            UiDraw.textIn(g, notice, bar, skin.colour(UiSkin.NEGATIVE));
        } else if (!Downed.is(player)) {
            UiDraw.textIn(g, Component.translatable("apoc_medical.screen.hint"), bar, skin.colour(UiSkin.MUTED));
        }
    }

    /** The left {@code share} (0–1) of a bar. */
    private static Rect share(Rect bar, float share) {
        return bar.left(Math.round(bar.width() * Math.max(0, Math.min(1, share))));
    }

    /** A health figure to a tenth, without a needless ".0". */
    private static String number(float value) {
        float tenths = Math.round(value * 10) / 10f;
        return tenths == Math.round(tenths) ? Integer.toString(Math.round(tenths)) : Float.toString(tenths);
    }

    private static Component condition(BodyState.PartState part, boolean lethal) {
        return Component.translatable("apoc_medical.screen.condition." + (lethal ? "lethal" : part.disabled() ? "disabled" : part.heavy() ? "heavy"
                : part.hp() < part.max() ? "light" : "whole"));
    }

    /** The picked part: its wounds, and what a disabled limb cannot do. */
    private List<TextBlock.Line> details(BodyState body) {
        BodyState.PartState part = body.parts().get(picked.ordinal());
        List<TextBlock.Line> lines = new ArrayList<>();
        for (BodyState.WoundState w : part.wounds()) {
            Component name = Component.translatable(BodyHud.key(w.injury()));
            lines.add(w.treated() ? TextBlock.Line.of(mark(w.injury(), true), Component.translatable("apoc_medical.screen.treated", name), UiSkin.MUTED)
                    : TextBlock.Line.of(mark(w.injury(), false), name));
        }
        if (lines.isEmpty()) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.screen.no_wounds"), UiSkin.MUTED));
        if (picked.limb() && part.disabled()) {
            boolean leg = picked == Part.LEFT_LEG || picked == Part.RIGHT_LEG;
            lines.add(TextBlock.Line.of(Component.translatable(leg ? "apoc_medical.screen.limp" : "apoc_medical.screen.tremor"), UiSkin.NEGATIVE));
            boolean loose = part.wounds().stream().anyMatch(w -> w.injury().equals(Injuries.FRACTURE) && !w.treated());
            if (loose) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.screen.loose_fracture"), UiSkin.NEGATIVE));
        }
        return lines;
    }

    /** The whole body, as the HUD says it: down, the lethal wound, pain, breath, and symptoms without their cause. */
    private static List<TextBlock.Line> whole(BodyState body) {
        List<TextBlock.Line> lines = new ArrayList<>();
        BodyState.DownState down = body.down();
        if (down.downed()) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.hud.downed", HudMath.clock(down.downedSeconds())), UiSkin.NEGATIVE));
        } else if (down.lethal()) {
            lines.add(TextBlock.Line.of(down.stabilized() ? Component.translatable("apoc_medical.hud.lethal.stabilized")
                    : Component.translatable("apoc_medical.hud.lethal", HudMath.clock(down.lethalSeconds())), UiSkin.NEGATIVE));
        }
        int pain = HudMath.painLevel(body.pain());
        if (pain > 0) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.hud.pain." + pain)));
        if (body.breathless()) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.hud.breathless")));
        int overdose = body.feel().overdose();
        if (overdose > 0) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.hud.overdose." + Math.min(3, overdose))));
        if (lines.isEmpty()) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.screen.no_symptoms"), UiSkin.MUTED));
        return lines;
    }

    /** A wound's mark at twice its size. */
    private static UiIcon mark(ResourceLocation injury, boolean treated) {
        return (g, x, y) -> {
            g.pose().pushPose();
            g.pose().translate(x + 1, y + 1, 0);
            g.pose().scale(2, 2, 1);
            BodyHud.mark(g, Minecraft.getInstance().getGuiSprites(), injury, treated, 0, 0);
            g.pose().popPose();
        };
    }

    // --- shutting it

    @Override
    public void tick() {
        if (patient != player && (patient.isRemoved() || !patient.isAlive()
                || player.distanceTo(patient) > MedicalConfig.value(MedicalConfig.TREAT_RANGE))) onClose();
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (super.keyPressed(key, scanCode, modifiers)) return true;
        if (!MedicalKeys.OPEN.matches(key, scanCode)) return false;
        onClose();
        return true;
    }

    @Override
    public void removed() {
        // Leaving the world shuts it too, with nobody left to tell.
        if (Minecraft.getInstance().getConnection() == null) return;
        if (ClientTreatment.use(player.getId()) != null) PacketDistributor.sendToServer(new TreatPackets.Cancel());
        if (patient != player) PacketDistributor.sendToServer(new BodyWatch.Look(BodyWatch.NOBODY));
    }
}
