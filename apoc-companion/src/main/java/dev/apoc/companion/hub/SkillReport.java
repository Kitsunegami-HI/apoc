package dev.apoc.companion.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Roster;
import dev.apoc.lib.service.Skills;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * What the companions of a player are good at (lib 1.55.0 {@link Skills}), beside his view of them ({@link HubView}): each
 * skill she has a level in, with what it gives. One in the roster is as good as she was going into it.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public record SkillReport(Map<UUID, List<Entry>> of) implements CustomPacketPayload {
    /** One skill: her level, and what each number it changes is multiplied by. */
    public record Entry(ResourceLocation skill, int level, List<Gives> gives) {
        static final StreamCodec<FriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(ResourceLocation.STREAM_CODEC, Entry::skill,
                ByteBufCodecs.VAR_INT, Entry::level, Gives.STREAM_CODEC.apply(ByteBufCodecs.list()), Entry::gives, Entry::new);
    }

    public record Gives(ResourceLocation what, double times) {
        static final StreamCodec<FriendlyByteBuf, Gives> STREAM_CODEC = StreamCodec.composite(ResourceLocation.STREAM_CODEC, Gives::what,
                ByteBufCodecs.DOUBLE, Gives::times, Gives::new);
    }

    public static final Type<SkillReport> TYPE = new Type<>(ApocCompanion.id("skill_report"));
    public static final StreamCodec<FriendlyByteBuf, SkillReport> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.map(HashMap::new, UUIDUtil.STREAM_CODEC, Entry.STREAM_CODEC.apply(ByteBufCodecs.list())), r -> new HashMap<>(r.of), SkillReport::new);

    /** Of those in the roster, until each is out of it again. */
    private static final Map<UUID, List<Entry>> AWAY = new HashMap<>();

    @Override
    public Type<SkillReport> type() {
        return TYPE;
    }

    public static SkillReport of(ServerPlayer owner) {
        Map<UUID, List<Entry>> all = new HashMap<>();
        for (UUID id : Hires.of(owner.server).companionsOf(owner.getUUID())) {
            CompanionEntity her = Whereabouts.find(owner.server, id);
            all.put(id, her != null ? of(her) : AWAY.computeIfAbsent(id, i -> Roster.asKept(owner.serverLevel(), i).map(SkillReport::of).orElse(List.of())));
        }
        return new SkillReport(all);
    }

    private static List<Entry> of(CompanionEntity her) {
        List<Entry> skills = new ArrayList<>();
        for (ResourceLocation skill : Skills.ALL) {
            int level = Skills.get().level(her, skill);
            if (level == 0) continue;
            List<Gives> gives = new ArrayList<>();
            for (ResourceLocation what : Skills.WHAT) {
                double times = Skills.get().times(her, skill, what);
                if (times != 1) gives.add(new Gives(what, times));
            }
            skills.add(new Entry(skill, level, gives));
        }
        return skills;
    }

    @SubscribeEvent
    static void back(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof CompanionEntity her && !event.getLevel().isClientSide()) AWAY.remove(her.getUUID());
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        AWAY.clear();
    }
}
