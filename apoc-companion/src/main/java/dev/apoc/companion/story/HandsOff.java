package dev.apoc.companion.story;

import dev.apoc.companion.ApocCompanion;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Whether a player's wounds are left to himself (the prologue: each kind of wound he dresses with his own hands the first
 * time). His squad's brain asks before it gives anyone the job of treating him, and nothing else changes. Kept with him,
 * through death too, but only for the dimension it was switched on in: the story that did may be broken off anywhere.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class HandsOff {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocCompanion.MODID);
    /** The dimension it is on in; empty: off. */
    private static final Supplier<AttachmentType<Optional<ResourceKey<Level>>>> IN = ATTACHMENTS.register("hands_off", () -> AttachmentType.builder(Optional::<ResourceKey<Level>>empty)
            .serialize(ResourceKey.codec(Registries.DIMENSION).optionalFieldOf("in").codec(), Optional::isPresent).copyOnDeath().build());

    private HandsOff() {}

    static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    static void set(ServerPlayer player, boolean on) {
        if (on) player.setData(IN, Optional.of(player.level().dimension()));
        else player.removeData(IN);
    }

    public static boolean on(ServerPlayer player) {
        return player.getExistingData(IN).flatMap(in -> in).filter(player.level().dimension()::equals).isPresent();
    }

    @SubscribeEvent
    static void onChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
        event.getEntity().removeData(IN);
    }
}
