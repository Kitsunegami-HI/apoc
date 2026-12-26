package dev.apoc.medical.drug;

import dev.apoc.medical.body.Part;
import dev.apoc.medical.net.BodyState;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * Which parts a drug goes on: the part of its data both sides need, the server to allow a use ({@link Drugs}) and the
 * client to mark where it can be dropped (the medical screen, #135).
 *
 * @param anywhere   it goes on the whole body or the person, so any part will do
 * @param parts      the parts it can go on; empty for all
 * @param treats     the wounds it treats, and
 * @param seeks      those it is there for without treating them: with either, it goes where there is one
 * @param cures      and those it takes off, treated or not
 * @param stabilizes it stops a lethal wound's drain: the chest is where it goes for that. Without anything else it is there
 *                   for, it is for that alone
 * @param prosthetic it takes the place of a limb that came off, one of {@code parts}, on a surgery bed, and goes nowhere else
 */
public record PartRule(boolean anywhere, List<Part> parts, List<ResourceLocation> treats, List<ResourceLocation> seeks,
        List<ResourceLocation> alsoTreats, List<ResourceLocation> cures, boolean stabilizes, boolean prosthetic) {
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Part>> PART_LIST_CODEC =
            ByteBufCodecs.<RegistryFriendlyByteBuf, Part>list().apply(ByteBufCodecs.idMapper(i -> Part.ALL[i], Part::ordinal).cast());
    private static final StreamCodec<io.netty.buffer.ByteBuf, List<ResourceLocation>> ID_LIST_CODEC =
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list());

    static final StreamCodec<RegistryFriendlyByteBuf, PartRule> STREAM_CODEC = StreamCodec.of(
            (buf, rule) -> {
                buf.writeBoolean(rule.anywhere);
                PART_LIST_CODEC.encode(buf, rule.parts);
                ID_LIST_CODEC.encode(buf, rule.treats);
                ID_LIST_CODEC.encode(buf, rule.seeks);
                ID_LIST_CODEC.encode(buf, rule.alsoTreats);
                ID_LIST_CODEC.encode(buf, rule.cures);
                buf.writeBoolean(rule.stabilizes);
                buf.writeBoolean(rule.prosthetic);
            },
            buf -> new PartRule(buf.readBoolean(), PART_LIST_CODEC.decode(buf), ID_LIST_CODEC.decode(buf),
                    ID_LIST_CODEC.decode(buf), ID_LIST_CODEC.decode(buf), ID_LIST_CODEC.decode(buf), buf.readBoolean(), buf.readBoolean()));

    static PartRule of(Drug drug) {
        return new PartRule(drug.target() != Drug.Target.PART, drug.parts(), drug.treats(), drug.seeks(), drug.alsoTreats(), drug.cures(),
                drug.has(Drug.EffectTypes.STABILIZE), drug.has(Drug.EffectTypes.PROSTHETIC));
    }

    /** Whether it would stop a lethal wound's drain on {@code part}. */
    boolean stops(Part part, boolean lethal, boolean stabilized) {
        return stabilizes && lethal && !stabilized && (anywhere || part == Part.CHEST);
    }

    /**
     * Why it cannot go on {@code part}, in the state given, of a body with or without a lethal wound; null if it can. A
     * surgery kit ({@code kit}, {@link Surgery#kit}) also goes where surgery is needed ({@link Surgery#needed}): on a
     * patient lying on a surgery bed ({@code bed}) a part at zero, a lethal wound's chest or a part short of its maximum;
     * off one an arm, a leg or the abdomen at zero. Where only a bed's surgery would do, it says so.
     */
    public @Nullable Component whyNot(Part part, BodyState.PartState state, boolean lethal, boolean stabilized, boolean kit, boolean bed) {
        if (prosthetic) {
            if (!parts.contains(part)) return Component.translatable("apoc_medical.drug.wrong_part");
            if (!state.severed()) return Component.translatable("apoc_medical.drug.not_severed");
            return bed ? null : Component.translatable("apoc_medical.drug.needs_bed");
        }
        Component why = whyNot(part, state, lethal, stabilized);
        if (why == null || !kit) return why;
        if (Surgery.needed(part, state, lethal, bed)) return null;
        return Surgery.needed(part, state, lethal, true) ? Component.translatable("apoc_medical.drug.needs_bed") : why;
    }

    /** Why it cannot go on {@code part} off a surgery bed, or as anything but a surgery kit; null if it can. */
    private @Nullable Component whyNot(Part part, BodyState.PartState state, boolean lethal, boolean stabilized) {
        if (stops(part, lethal, stabilized)) return null;
        boolean looks = !treats.isEmpty() || !seeks.isEmpty() || !cures.isEmpty();
        if (stabilizes && (anywhere || !looks)) return Component.translatable("apoc_medical.drug.no_lethal_wound");
        if (anywhere) return null;
        if (!parts.isEmpty() && !parts.contains(part)) return Component.translatable("apoc_medical.drug.wrong_part");
        if (looks) {
            for (BodyState.WoundState w : state.wounds()) {
                if (seeks.contains(w.injury()) || cures.contains(w.injury()) || treats.contains(w.injury()) && !w.treated()) return null;
            }
            return Component.translatable("apoc_medical.drug.nothing_here");
        }
        if (state.disabled()) return Component.translatable("apoc_medical.drug.part_disabled");
        if (part == Part.CHEST && lethal) return Component.translatable("apoc_medical.drug.lethal_chest");
        for (BodyState.WoundState w : state.wounds()) {
            if (alsoTreats.contains(w.injury()) && !w.treated()) return null;
        }
        return state.hp() < state.max() ? null : Component.translatable("apoc_medical.drug.part_full");
    }
}
