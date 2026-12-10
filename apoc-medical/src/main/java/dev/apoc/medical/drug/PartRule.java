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
 */
public record PartRule(boolean anywhere, List<Part> parts, List<ResourceLocation> treats, List<ResourceLocation> seeks, List<ResourceLocation> cures, boolean stabilizes) {
    static final StreamCodec<RegistryFriendlyByteBuf, PartRule> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, PartRule::anywhere,
            ByteBufCodecs.<RegistryFriendlyByteBuf, Part>list().apply(ByteBufCodecs.idMapper(i -> Part.ALL[i], Part::ordinal).cast()), PartRule::parts,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), PartRule::treats,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), PartRule::seeks,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), PartRule::cures,
            ByteBufCodecs.BOOL, PartRule::stabilizes,
            PartRule::new);

    static PartRule of(Drug drug) {
        return new PartRule(drug.target() != Drug.Target.PART, drug.parts(), drug.treats(), drug.seeks(), drug.cures(), drug.has(Drug.EffectTypes.STABILIZE));
    }

    /** Whether it would stop a lethal wound's drain on {@code part}. */
    boolean stops(Part part, boolean lethal, boolean stabilized) {
        return stabilizes && lethal && !stabilized && (anywhere || part == Part.CHEST);
    }

    /** Why it cannot go on {@code part}, in the state given, of a body with or without a lethal wound; null if it can. */
    public @Nullable Component whyNot(Part part, BodyState.PartState state, boolean lethal, boolean stabilized) {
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
        return state.hp() < state.max() ? null : Component.translatable("apoc_medical.drug.part_full");
    }
}
