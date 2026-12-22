package dev.apoc.anomaly.relic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.About;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.RadiationQuery;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What relics can do that more than one of them does. What only one does is best in a file of its own. */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public final class Effects {
    private static final DeferredRegister<MapCodec<? extends RelicEffect>> TYPES = DeferredRegister.create(RelicEffect.TYPE, ApocAnomaly.MODID);

    static {
        TYPES.register("radiation", () -> Radiation.TYPE);
        TYPES.register("mob_effect", () -> Potion.TYPE);
        TYPES.register("attribute", () -> Attributed.TYPE);
        TYPES.register("noise", () -> Noise.TYPE);
        TYPES.register("quiet", () -> Quiet.TYPE);
        TYPES.register("rouse", () -> Rouse.TYPE);
        TYPES.register("glow", () -> Glow.TYPE);
        TYPES.register("mend", () -> Mend.TYPE);
        TYPES.register("muffle", () -> Muffle.TYPE);
        TYPES.register("tossed", () -> Tossed.TYPE);
        TYPES.register("discharge", () -> Thunder.Discharge.TYPE);
        TYPES.register("shock", () -> Thunder.Shock.TYPE);
        TYPES.register("seek", () -> Seek.TYPE);
        TYPES.register("chime", () -> Chime.TYPE);
        TYPES.register("warmth", () -> Warmth.TYPE);
        TYPES.register("beacon", () -> Beacon.TYPE);
    }

    private Effects() {}

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
        Glow.register(modBus);
        Shown.register(modBus);
        RadiationQuery.add(Effects::radiation);
    }

    /**
     * Gives off radiation, wherever it is taken: as much as {@code dose} each second within a block of it, less and less to
     * nothing at the working's radius. Whom the working is for does not matter: radiation is for all.
     */
    public record Radiation(float dose) implements RelicEffect {
        public static final MapCodec<Radiation> TYPE = Codec.floatRange(0, 1000).fieldOf("dose").xmap(Radiation::new, Radiation::dose);

        @Override
        public MapCodec<Radiation> codec() {
            return TYPE;
        }
    }

    private static double radiation(ServerLevel level, Vec3 at) {
        double[] all = {0};
        Relics.working(level, Radiation.class, (source, working) -> {
            double far = source.at().position().distanceTo(at);
            // Whoever has it is right by it, however small its reach.
            if (far <= 1) all[0] += ((Radiation) working.effect()).dose();
            else if (far < working.radius()) all[0] += ((Radiation) working.effect()).dose() * (1 - far / working.radius());
        });
        return all[0];
    }

    /** Keeps an effect on whom it works on, a few seconds past each second. */
    public record Potion(Holder<MobEffect> id, int amplifier, int duration, boolean visible) implements RelicEffect {
        public static final MapCodec<Potion> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
                MobEffect.CODEC.fieldOf("id").forGetter(Potion::id),
                ExtraCodecs.intRange(0, 9).optionalFieldOf("amplifier", 0).forGetter(Potion::amplifier),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("duration", 60).forGetter(Potion::duration),
                Codec.BOOL.optionalFieldOf("visible", false).forGetter(Potion::visible)
        ).apply(i, Potion::new));

        @Override
        public MapCodec<Potion> codec() {
            return TYPE;
        }

        @Override
        public void second(LivingEntity who, Relics.Source source) {
            who.addEffect(new MobEffectInstance(id, duration, amplifier, true, visible, true));
        }
    }

    /** Changes an attribute for as long as it lasts. */
    public record Attributed(Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) implements RelicEffect {
        public static final MapCodec<Attributed> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
                Attribute.CODEC.fieldOf("attribute").forGetter(Attributed::attribute),
                Codec.DOUBLE.fieldOf("amount").forGetter(Attributed::amount),
                AttributeModifier.Operation.CODEC.optionalFieldOf("operation", AttributeModifier.Operation.ADD_VALUE).forGetter(Attributed::operation)
        ).apply(i, Attributed::new));

        @Override
        public MapCodec<Attributed> codec() {
            return TYPE;
        }

        @Override
        public void begin(LivingEntity who, ResourceLocation name) {
            AttributeInstance of = who.getAttribute(attribute);
            if (of != null) of.addOrUpdateTransientModifier(new AttributeModifier(name, amount, operation));
        }

        @Override
        public void end(LivingEntity who, ResourceLocation name) {
            AttributeInstance of = who.getAttribute(attribute);
            if (of != null) of.removeModifier(name);
        }
    }

    /** Makes a noise every {@code every} seconds, so loud; with a {@code sound}, players hear it as far as it carries. */
    public record Noise(float loudness, int every, Optional<Holder<SoundEvent>> sound) implements RelicEffect {
        public static final MapCodec<Noise> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.floatRange(0, 256).fieldOf("loudness").forGetter(Noise::loudness),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("every", 5).forGetter(Noise::every),
                SoundEvent.CODEC.optionalFieldOf("sound").forGetter(Noise::sound)
        ).apply(i, Noise::new));

        public Noise(float loudness, int every) {
            this(loudness, every, Optional.empty());
        }

        @Override
        public MapCodec<Noise> codec() {
            return TYPE;
        }

        @Override
        public void source(ServerLevel level, Relics.Source source, Relic.Working working) {
            if (level.getServer().getTickCount() / 20 % every == 0) make(level, source, loudness, sound);
        }

        /** {@code source} makes a noise, once. */
        static void make(ServerLevel level, Relics.Source source, float loudness, Optional<Holder<SoundEvent>> sound) {
            NoiseEvent.post(level, source.pos(), loudness, ApocAnomaly.id("relic"), source.at() instanceof LivingEntity who ? who : null);
            // A sound of volume 1 is heard for 16 blocks, and one of more for as many times that.
            Vec3 at = source.pos();
            sound.ifPresent(s -> level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, Math.max(1, loudness / 16), 1));
        }
    }

    /** The noises made within the working's radius are so many times as loud. Whom the working is for does not matter. */
    public record Quiet(float by) implements RelicEffect {
        public static final MapCodec<Quiet> TYPE = Codec.floatRange(0, 10).fieldOf("by").xmap(Quiet::new, Quiet::by);

        @Override
        public MapCodec<Quiet> codec() {
            return TYPE;
        }
    }

    private static float quiet(ServerLevel level, Vec3 at) {
        // Of several, the one that does the most: they are no quieter together.
        AtomicReference<Float> most = new AtomicReference<>(1f);
        Relics.working(level, Quiet.class, (source, working) -> {
            float by = ((Quiet) working.effect()).by();
            if (source.pos().distanceTo(at) <= working.radius() + 1 && Math.abs(by - 1) > Math.abs(most.get() - 1)) most.set(by);
        });
        return most.get();
    }

    @SubscribeEvent
    static void making(NoiseEvent.Making event) {
        float by = quiet(event.level(), event.pos());
        if (by != 1) event.scale(by);
    }

    /**
     * The game's own vibrations (a door, a block broken) carry as far as their kind does, which nobody can change, and
     * apoc-mobs hears those as well: where it is quiet they do not go out at all, or half a noise would be heard whole.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void vibration(VanillaGameEvent event) {
        if (event.getLevel() instanceof ServerLevel level && quiet(level, event.getEventPosition()) < 1) event.setCanceled(true);
    }

    /** Sets off the anomalies within the working's radius of it, each as it comes near. */
    public record Rouse() implements RelicEffect {
        public static final MapCodec<Rouse> TYPE = MapCodec.unit(new Rouse());

        @Override
        public MapCodec<Rouse> codec() {
            return TYPE;
        }

        @Override
        public void source(ServerLevel level, Relics.Source source, Relic.Working working) {
            About.near(level, source.pos(), working.radius()).forEach(AnomalyEntity::goOff);
        }
    }
}
