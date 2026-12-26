package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalClientConfig;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.DrugSync;
import dev.apoc.medical.drug.Lying;
import dev.apoc.medical.drug.Surgery;
import dev.apoc.medical.illness.Illnesses;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.BodyWatch;
import dev.apoc.medical.net.ClientBody;
import dev.apoc.medical.net.TreatPackets;
import dev.apoc.medical.scan.Scan;
import dev.apoc.medical.temperature.Temperature;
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
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The medical screen (#135): the player's own body or that of another near (a player, or a non-player with a body), part
 * by part, with the wounds one can see; a
 * drug dragged from the inventory onto a part is used there. It asks the server and shows what the server says
 * ({@code Treatments}, {@link BodyWatch}); shutting it stops the use. While the patient lies on a surgery bed a surgery kit
 * operates on the part as well, dragged there or by the surgery button, which uses one from the viewer's inventory
 * ({@link Surgery}). What a drug costs, if its data says so, is told by the item and over the inventory while it is dragged.
 *
 * <p>Laid out as a record card (#133): above, the figure, the picked part and all seven parts; below, the inventory and
 * the whole body; between them a strip for what is under way. Everything fits in a 320 × 240 window.
 *
 * <p>An overdose, an infection and the like show as symptoms only, never by name or number (design doc, medical), unless
 * a health scanner opened it: then what it found ({@link Scan}) leads the whole body's lines, as it was when scanned. A viewer
 * who has dressed many wounds is told a little more ({@link Advice}).
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class MedicalScreen extends UiScreen {
    /** How long the server's refusal stays on show, in milliseconds. */
    private static final long NOTICE = 3000;
    /** The window's size, where there is room for it. */
    private static final int WIDTH = 380, HEIGHT = 272;
    /** A section's heading and the line under it; what is between two columns, with a line down its middle. */
    private static final int HEADING = 11, BETWEEN = 13;
    /** The strip over the inventory, the bar at its bottom, and what is under it. */
    private static final int STRIP = 15, BAR = 5, UNDER_STRIP = 2;
    /** Either side of the figure on its chart. */
    private static final int CHART_PAD = 7;
    /** The picked part's name and health, its condition, and its bar. */
    private static final int HEAD = 18, CONDITION = 11, HEALTH = 5;
    /** The button for surgery. */
    private static final int BUTTON = 16;
    /** The monitor under the whole body's lines. */
    private static final int MONITOR = 21;

    private final LocalPlayer player;
    private final LivingEntity patient;
    private final @Nullable Scan scan;
    /**
     * Whether the patient lies on a surgery bed, so can be operated on; whether the viewer is downed and looking at
     * themselves (give-up button); whether the viewer is down or out cold (nothing to drag).
     */
    private boolean onBed, wasDown, wasOut;
    private Part picked = Part.CHEST;
    private @Nullable Component notice;
    private long noticed;
    private BodyFigure figure;
    private TextBlock details, whole;
    private @Nullable UiButton operate;
    /** The columns above (the figure's chart, the picked part, all seven) and below (the inventory, the whole body); the strip between. */
    private Rect chart, part, list, pack, rest, strip;

    /** @param scan what a health scanner found, to show while it is open; null without one */
    MedicalScreen(LocalPlayer player, LivingEntity patient, @Nullable Scan scan) {
        super(patient == player ? Component.translatable("apoc_medical.screen.title")
                : Component.translatable("apoc_medical.screen.title.other", patient.getDisplayName()));
        this.player = player;
        this.patient = patient;
        this.scan = scan;
        this.onBed = Lying.is(patient);
        this.wasDown = patient == player && Downed.is(player);
        this.wasOut = Downed.is(player) || Downed.out(player);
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
        Component record = record();
        Panel panel = addPanel(new Panel(Rect.centred(width, height, Math.min(width - 8, WIDTH), Math.min(height - 2, HEIGHT)), title)
                .titleReserve(UiDraw.font().width(record) + 2 * gap));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect close = panel.closeRect();
        Rect number = panel.titleBarRect().withoutRight(panel.titleBarRect().right() - close.x() + gap);

        Rect body = panel.content();
        Rect lower = body.bottom(ItemGrid.inventoryHeight());
        strip = body.withoutBottom(lower.height() + UNDER_STRIP).bottom(STRIP);
        Rect upper = body.withoutBottom(lower.height() + UNDER_STRIP + STRIP + gap);
        int scale = Math.max(1, (upper.height() - HEADING) / BodyFigure.HEIGHT);
        chart = upper.left(BodyFigure.WIDTH * scale + 2 * CHART_PAD);
        Rect beside = upper.withoutLeft(chart.width() + BETWEEN);
        list = beside.right(PartList.width((beside.width() - BETWEEN) * 45 / 100));
        part = beside.withoutRight(list.width() + BETWEEN);
        pack = lower.left(ItemGrid.width(9));
        rest = lower.withoutLeft(pack.width() + BETWEEN);

        addDrawn((g, x, y, t) -> {
            UiDraw.textIn(g, record, number, UiSkin.get().colour(UiSkin.MUTED), UiDraw.Align.RIGHT);
            card(g, scale);
        });
        Rect sheet = chart.withoutTop(HEADING);
        Rect at = sheet.centred(BodyFigure.WIDTH * scale, BodyFigure.HEIGHT * scale);
        figure = addRenderableWidget(new BodyFigure(at.x(), at.y(), scale, patient, this::state, () -> picked, p -> picked = p));
        for (Part p : Part.ALL) {
            addDropTarget(DropTarget.region(() -> figure.rectOf(p), drag -> check(drag.stack(), p), (drag, r) -> use(drag.slot(), p)));
        }
        Rect below = part.withoutTop(HEADING + HEAD + CONDITION + HEALTH + 2 * gap);
        operate = null;
        if (onBed) {
            operate = addRenderableWidget(new UiButton(below.bottom(BUTTON), Component.translatable("apoc_medical.screen.operate"),
                    b -> PacketDistributor.sendToServer(new TreatPackets.Operate(patient.getId(), picked.id()))));
            below = below.withoutBottom(BUTTON + gap);
        } else if (wasDown) {
            addRenderableWidget(new UiButton(below.bottom(BUTTON), Component.translatable("apoc_medical.screen.give_up"),
                    b -> {
                        PacketDistributor.sendToServer(new TreatPackets.GiveUp());
                        onClose();
                    }));
            below = below.withoutBottom(BUTTON + gap);
        }
        details = addRenderableWidget(new TextBlock(below));
        addRenderableWidget(new PartList(list.withoutTop(HEADING), this::state, () -> picked, p -> picked = p));
        addRenderableWidget(ItemGrid.playerInventory(pack.x(), pack.y(), player.getInventory())
                .draggable(!wasOut)
                .dimmed(slot -> !player.getInventory().getItem(slot).isEmpty() && drug(player.getInventory().getItem(slot)) == null)
                .extraTooltip(slot -> {
                    Component note = note(player.getInventory().getItem(slot));
                    return note == null ? List.of() : List.of(note.copy().withStyle(ChatFormatting.GRAY));
                }));
        whole = addRenderableWidget(new TextBlock(rest.withoutTop(HEADING).withoutBottom(MONITOR + gap)));
        addDrawn((g, x, y, t) -> draw(g));
    }

    /** The number on the card: the patient's, and always the same. */
    private Component record() {
        return Component.translatable("apoc_medical.screen.record", String.format("%04d", Math.floorMod(patient.getUUID().hashCode(), 10000)));
    }

    // --- using drugs

    private static @Nullable DrugSync.Info drug(ItemStack stack) {
        return stack.isEmpty() ? null : DrugSync.info(stack.getItem());
    }

    /** What a drug costs, in a line ({@code Drug#note}); null for one with nothing to say. */
    private static @Nullable Component note(ItemStack stack) {
        DrugSync.Info drug = drug(stack);
        return drug == null ? null : drug.note().orElse(null);
    }

    private DropCheck check(ItemStack stack, Part part) {
        DrugSync.Info drug = drug(stack);
        BodyState body = state();
        if (drug == null || body == null) return DropCheck.IGNORE;
        Component why = drug.rule().whyNot(part, body.parts().get(part.ordinal()), body.down().lethal(), body.down().stabilized(),
                Surgery.kit(stack), Lying.is(patient));
        if (why == null) why = drug.lacks(player, stack);
        return why == null ? DropCheck.OK : DropCheck.deny(why);
    }

    private void use(int slot, Part part) {
        picked = part;
        notice = null;
        PacketDistributor.sendToServer(new TreatPackets.UseOnPart(patient.getId(), slot, part.id()));
    }

    /** Whether surgery on the surgery bed the patient lies on could do anything for {@code part}. */
    private boolean operable(Part part) {
        BodyState body = state();
        return body != null && Surgery.needed(part, body.parts().get(part.ordinal()), body.down().lethal(), true);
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
        if (operate != null) operate.enabledUnless(operable(picked) ? null : Component.translatable("apoc_medical.surgery.nothing_here"));
        details.lines(body == null ? List.of() : details(body));
        List<TextBlock.Line> lines = new ArrayList<>();
        if (scan != null) lines.addAll(found(scan, body));
        if (body != null) lines.addAll(whole(body));
        whole.lines(lines);
        super.render(g, mouseX, mouseY, partialTick);
    }

    /** The card under the widgets: headings, lines, the figure's chart and the monitor. */
    private void card(GuiGraphics g, int scale) {
        int line = UiSkin.get().colour(UiSkin.DIVIDER);
        heading(g, "part", new Rect(chart.x(), chart.y(), part.right() - chart.x(), HEADING), true);
        heading(g, "parts", list.top(HEADING), true);
        heading(g, "pack", strip.top(HEADING), false);
        heading(g, "body", rest.top(HEADING), true);
        for (Rect r : new Rect[] {list, rest}) UiDraw.fill(g, new Rect(r.x() - BETWEEN / 2 - 1, r.y(), 1, r.height()), line);

        Rect sheet = chart.withoutTop(HEADING);
        // Squares a quarter of the head's size, about the figure's middle, so its parts sit on the lines.
        Rect at = sheet.centred(BodyFigure.WIDTH * scale, BodyFigure.HEIGHT * scale);
        squares(g, sheet, at.centreX(), at.y(), 4 * scale);
        UiDraw.outline(g, sheet, line);

        BodyState body = state();
        Rect monitor = rest.bottom(MONITOR);
        squares(g, monitor, monitor.x(), monitor.centreY(), 5);
        UiDraw.outline(g, monitor, line);
        trace(g, monitor.inset(1), body != null && (body.down().downed() || body.down().lethal()));
    }

    /** A section's name after a red mark, with a line from it to the right edge if {@code lined}. */
    private static void heading(GuiGraphics g, String key, Rect r, boolean lined) {
        UiSkin skin = UiSkin.get();
        Component name = Component.translatable("apoc_medical.screen.section." + key);
        UiDraw.fill(g, new Rect(r.x(), r.y(), 2, 7), skin.colour(UiSkin.FOCUS));
        UiDraw.textIn(g, name, r.inset(5, 0, 0, 0).top(8), skin.colour(UiSkin.HEADER));
        int end = 5 + UiDraw.font().width(name) + 4;
        if (lined) UiDraw.fill(g, r.withoutLeft(end).withoutTop(3).top(1), skin.colour(UiSkin.DIVIDER));
    }

    /** Squared paper: faint lines every {@code step} pixels through x,y. */
    private static void squares(GuiGraphics g, Rect r, int x, int y, int step) {
        UiDraw.fill(g, r, 0xFFFFFFFF);
        int line = UiSkin.get().colour(UiSkin.DIVIDER) & 0xFFFFFF | 0x60000000;
        for (int i = r.x() + Math.floorMod(x - r.x(), step); i < r.right(); i += step) UiDraw.fill(g, new Rect(i, r.y(), 1, r.height()), line);
        for (int i = r.y() + Math.floorMod(y - r.y(), step); i < r.bottom(); i += step) UiDraw.fill(g, new Rect(r.x(), i, r.width(), 1), line);
    }

    /** A heartbeat, a pixel a step: how far over the line, 1 at its peak. The line is flat till the next. */
    private static final float[] BEAT = {0.1f, 0.2f, 0.2f, 0.1f, 0, 0, -0.15f, 0.4f, 1, 0.1f, -0.6f, -0.2f, 0, 0, 0, 0.1f, 0.2f, 0.3f, 0.3f, 0.2f, 0.1f};

    /**
     * A heart monitor's trace, drawn left to right over and over and fading behind: a picture, no more of a reading than
     * the beat quickening while down or dying. Its slow sweep keeps to the photosensitivity rules (design doc: apoc-fx).
     */
    private static void trace(GuiGraphics g, Rect r, boolean quick) {
        int colour = UiSkin.get().colour(UiSkin.FOCUS) & 0xFFFFFF, beat = quick ? 28 : 48, ahead = 10;
        int head = (int) (Util.getMillis() * 40 / 1000 % Math.max(1, r.width()));
        for (int x = 0; x < r.width(); x++) {
            int age = Math.floorMod(head - x, r.width());
            if (age > r.width() - ahead) continue;
            int from = over(r, x - 1, beat), to = over(r, x, beat);
            int alpha = 255 - 190 * age / r.width();
            g.fill(r.x() + x, r.centreY() - Math.max(from, to), r.x() + x + 1, r.centreY() - Math.min(from, to) + 1, alpha << 24 | colour);
        }
    }

    /** How many pixels over the middle the trace is at {@code x}. */
    private static int over(Rect r, int x, int beat) {
        int at = Math.floorMod(x, beat);
        return at < BEAT.length ? Math.round(BEAT[at] * (r.height() / 2 - 1)) : 0;
    }

    /** The picked part's name, health and condition; and, over the inventory, what is under way. */
    private void draw(GuiGraphics g) {
        UiSkin skin = UiSkin.get();
        BodyState body = state();
        if (body != null) {
            BodyState.PartState state = body.parts().get(picked.ordinal());
            boolean lethal = picked == Part.CHEST && body.down().lethal();
            Rect in = part.withoutTop(HEADING);
            Component hp = Component.literal(number(state.hp())), of = Component.translatable("apoc_medical.screen.hp", number(state.max()));
            int baseline = in.y() + HEAD - 4, right = in.right() - UiDraw.font().width(of);
            UiDraw.text(g, of.getVisualOrderText(), right, baseline - 7, skin.colour(UiSkin.MUTED));
            right -= 4 + UiDraw.font().width(hp) * 2;
            big(g, hp, right, baseline, 2, skin.colour(UiSkin.TITLE));
            Component name = BodyFigure.name(picked);
            double times = UiDraw.font().width(name) * texel(1.5) <= right - in.x() - 4 ? 1.5 : 1;
            big(g, name, in.x(), baseline, times, skin.colour(UiSkin.TITLE));

            in = in.withoutTop(HEAD);
            chip(g, in.x(), in.y(), condition(state, lethal), HudMath.partColor(state, lethal, MedicalClientConfig.bodyHudColorBlind()));
            PartList.health(g, in.withoutTop(CONDITION + UiSkin.get().gap()).top(HEALTH), state, lethal);
        }

        ClientTreatment.Use use = ClientTreatment.use(player.getId());
        Rect bar = strip.bottom(BAR);
        Rect said = strip.withoutBottom(BAR + 1).withoutLeft(5 + UiDraw.font().width(Component.translatable("apoc_medical.screen.section.pack")) + BETWEEN);
        if (use != null) {
            UiDraw.sprite(g, UiSprites.PROGRESS_TRACK, bar);
            Rect done = bar.left(Math.round(bar.width() * Math.max(0, use.progress(0))));
            // Too short a fill would squeeze its nine-slice ends together.
            if (done.width() >= 4) UiDraw.sprite(g, UiSprites.PROGRESS_FILL, done);
            Component what = Component.translatable("apoc_medical.screen.using", use.under().item().getDescription(),
                    Component.translatable("apoc_medical.part." + use.under().part()));
            UiDraw.textIn(g, what, said, skin.colour(UiSkin.BODY), UiDraw.Align.RIGHT);
            return;
        }
        UiDraw.fill(g, bar.withoutTop(2).top(1), skin.colour(UiSkin.DIVIDER));
        Component note = ui().isDragging() ? note(ui().drag().stack()) : null;
        if (note != null) {
            UiDraw.textIn(g, note, said, skin.colour(UiSkin.BODY), UiDraw.Align.RIGHT);
        } else if (notice != null && Util.getMillis() - noticed < NOTICE) {
            UiDraw.textIn(g, notice, said, skin.colour(UiSkin.NEGATIVE), UiDraw.Align.RIGHT);
        } else if (!Downed.is(player) && !Downed.out(player)) {
            UiDraw.textIn(g, Component.translatable("apoc_medical.screen.hint"), said, skin.colour(UiSkin.MUTED), UiDraw.Align.RIGHT);
        }
    }

    /** {@code times} as drawn: a whole number of screen pixels to a pixel of the font, so it stays sharp. */
    private static float texel(double times) {
        return HudMath.texelScale(Minecraft.getInstance().getWindow().getGuiScale(), times);
    }

    /** Text {@code times} its size, standing on {@code baseline}. */
    private static void big(GuiGraphics g, Component text, int x, int baseline, double times, int argb) {
        float scale = texel(times);
        g.pose().pushPose();
        g.pose().translate(x, baseline - Math.round(7 * scale), 0);
        g.pose().scale(scale, scale, 1);
        UiDraw.text(g, text.getVisualOrderText(), 0, 0, argb);
        g.pose().popPose();
    }

    /** A label on a patch of {@code colour}, in white or black, whichever reads better. */
    private static void chip(GuiGraphics g, int x, int y, Component text, int colour) {
        Rect r = new Rect(x, y, UiDraw.font().width(text) + 6, CONDITION);
        UiDraw.fill(g, r, colour);
        int light = (colour >> 16 & 0xFF) * 299 + (colour >> 8 & 0xFF) * 587 + (colour & 0xFF) * 114;
        UiDraw.textIn(g, text, r.inset(3, 0), light > 140_000 ? 0xFF101820 : 0xFFFFFFFF);
    }

    /** A health figure to a tenth, without a needless ".0". */
    private static String number(float value) {
        float tenths = Math.round(value * 10) / 10f;
        return tenths == Math.round(tenths) ? Integer.toString(Math.round(tenths)) : Float.toString(tenths);
    }

    private static Component condition(BodyState.PartState part, boolean lethal) {
        return Component.translatable("apoc_medical.screen.condition." + (lethal ? "lethal" : part.severed() ? "severed" : part.disabled() ? "disabled" : part.heavy() ? "heavy"
                : part.hp() < part.max() ? "light" : "whole"));
    }

    /** The picked part: its wounds, and what a disabled limb cannot do. */
    private List<TextBlock.Line> details(BodyState body) {
        BodyState.PartState part = body.parts().get(picked.ordinal());
        boolean advised = Advice.from(Advice.DRUGS, player);
        List<TextBlock.Line> lines = new ArrayList<>();
        for (BodyState.WoundState w : part.wounds()) {
            Component name = Component.translatable(BodyHud.key(w.injury()));
            lines.add(w.treated() ? TextBlock.Line.of(mark(w.injury(), true), Component.translatable("apoc_medical.screen.treated", name), UiSkin.MUTED)
                    : TextBlock.Line.of(mark(w.injury(), false), name));
            if (advised && !w.treated()) advise(lines, w.injury());
        }
        if (lines.isEmpty()) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.screen.no_wounds"), UiSkin.MUTED));
            if (advised && !part.disabled() && part.hp() < part.max()) advise(lines, null);
        }
        if (part.prosthetic()) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.screen.prosthetic"), UiSkin.MUTED));
        if (part.reduced()) {
            lines.add(TextBlock.Line.gap());
            lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.screen.reduced", number(part.max()), number(part.full())), UiSkin.NEGATIVE));
        }
        boolean leg = picked == Part.LEFT_LEG || picked == Part.RIGHT_LEG;
        if (part.severed()) {
            lines.add(TextBlock.Line.gap());
            if (part.has(Injuries.HEMORRHAGE)) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.screen.severed.raw"), UiSkin.NEGATIVE));
            lines.add(TextBlock.Line.of(Component.translatable(leg ? "apoc_medical.screen.severed.leg" : "apoc_medical.screen.severed.arm"), UiSkin.NEGATIVE));
        } else if (picked.limb() && part.disabled()) {
            lines.add(TextBlock.Line.gap());
            lines.add(TextBlock.Line.of(Component.translatable(leg ? "apoc_medical.screen.limp" : "apoc_medical.screen.tremor"), UiSkin.NEGATIVE));
            boolean loose = part.wounds().stream().anyMatch(w -> w.injury().equals(Injuries.FRACTURE) && !w.treated());
            if (loose) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.screen.loose_fracture"), UiSkin.NEGATIVE));
        }
        return lines;
    }

    /** What to use on a wound of the picked part, or for the health it lacks. */
    private void advise(List<TextBlock.Line> lines, @Nullable ResourceLocation injury) {
        Component use = Advice.on(picked, injury, player);
        if (use != null) lines.add(TextBlock.Line.of(use, UiSkin.POSITIVE));
    }

    /** The whole body, as the HUD says it: down, the lethal wound, pain, breath, and symptoms without their cause. */
    private List<TextBlock.Line> whole(BodyState body) {
        List<TextBlock.Line> lines = new ArrayList<>();
        BodyState.DownState down = body.down();
        if (down.downed()) {
            lines.add(TextBlock.Line.of(Component.translatable(down.unconscious() ? "apoc_medical.hud.unconscious" : "apoc_medical.hud.downed",
                    HudMath.clock(down.downedSeconds())), UiSkin.NEGATIVE));
        } else if (down.faintSeconds() > 0) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.hud.fainted", HudMath.clock(down.faintSeconds())), UiSkin.NEGATIVE));
        } else if (down.lethal()) {
            lines.add(TextBlock.Line.of(down.stabilized() ? Component.translatable("apoc_medical.hud.lethal.stabilized")
                    : Component.translatable("apoc_medical.hud.lethal", HudMath.clock(down.lethalSeconds())), UiSkin.NEGATIVE));
        }
        int pain = HudMath.painLevel(body.pain());
        if (pain > 0) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.hud.pain." + pain)));
        if (body.feel().nearOverdose() && Advice.from(Advice.OVERDOSE, player)) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.screen.near_overdose"), UiSkin.WARNING));
        }
        if (body.breathless()) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.hud.breathless")));
        for (Component line : HudMath.symptomLines(body.feel().symptoms())) lines.add(TextBlock.Line.of(line));
        if (lines.isEmpty()) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.screen.no_symptoms"), UiSkin.MUTED));
        return lines;
    }

    /** What a health scanner found, under its own heading: the limbs that are off, as {@code body} has them, first. */
    private static List<TextBlock.Line> found(Scan scan, @Nullable BodyState body) {
        List<TextBlock.Line> lines = new ArrayList<>();
        lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.scan"), UiSkin.HEADER));
        boolean whole = true;
        if (body != null) for (Part p : Part.ALL) {
            if (body.parts().get(p.ordinal()).prosthetic()) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.scan.prosthetic", BodyFigure.name(p))));
            if (!body.parts().get(p.ordinal()).severed()) continue;
            whole = false;
            lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.scan.severed", BodyFigure.name(p)), UiSkin.NEGATIVE));
        }
        String core = String.format(Locale.ROOT, "%.1f", scan.core());
        Component temperature = Float.isFinite(scan.felt())
                ? Component.translatable("apoc_medical.scan.temperature.felt", core, Math.round(scan.felt()))
                : Component.translatable("apoc_medical.scan.temperature", core);
        lines.add(scan.core() < Body.NORMAL_CORE - 0.05f ? TextBlock.Line.of(temperature, UiSkin.NEGATIVE) : TextBlock.Line.of(temperature));
        if (scan.overdose() > 0) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.scan.overdose." + Math.min(3, scan.overdose()), scan.load()), UiSkin.NEGATIVE));
        } else if (scan.load() > 0) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.scan.load", scan.load())));
        }
        String clock = HudMath.clock(scan.seconds());
        if (scan.stage() > 0) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.scan.infected.stage", scan.stage(), clock), UiSkin.NEGATIVE));
        } else if (scan.stage() == 0) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.scan.infected", clock), UiSkin.NEGATIVE));
        }
        if (scan.carrier()) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.scan.carrier"), UiSkin.NEGATIVE));
        if (scan.dose() > 0) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.scan.radiation", scan.dose()), UiSkin.NEGATIVE));
        if (scan.miasma() > 0) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.scan.miasma", scan.miasma()), UiSkin.NEGATIVE));
        for (ResourceLocation id : scan.others()) lines.add(TextBlock.Line.of(Component.translatable(Illnesses.nameKey(id)), UiSkin.NEGATIVE));
        if (scan.cold() > 0) lines.add(TextBlock.Line.of(Component.translatable(Illnesses.nameKey(Temperature.HYPOTHERMIA)), UiSkin.NEGATIVE));
        if (scan.clear() && whole) lines.add(TextBlock.Line.of(Component.translatable("apoc_medical.scan.clear")));
        lines.add(TextBlock.Line.gap());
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
        boolean bed = Lying.is(patient);
        boolean down = patient == player && Downed.is(player);
        boolean out = Downed.is(player) || Downed.out(player);
        if ((bed == onBed && down == wasDown && out == wasOut) || state() == null) return;
        boolean bedChanged = bed != onBed;
        onBed = bed;
        wasDown = down;
        wasOut = out;
        rebuildWidgets();
        if (!bedChanged) return;
        if (onBed) for (Part p : Part.ALL) if (operable(p)) {
            picked = p;
            break;
        }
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
        // Whether a use shows yet or not: it may have been asked for and not heard of.
        PacketDistributor.sendToServer(new TreatPackets.Cancel());
        if (patient != player) PacketDistributor.sendToServer(new BodyWatch.Look(BodyWatch.NOBODY));
    }
}
