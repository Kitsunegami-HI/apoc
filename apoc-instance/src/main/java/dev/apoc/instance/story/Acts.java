package dev.apoc.instance.story;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.fx.ScreenFx;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Reward;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/** What a {@link Story} can have happen that has to do with the instance itself. For a player who is in none, nothing does. */
public final class Acts {
    private static final Logger LOG = LogUtils.getLogger();
    private static final DeferredRegister<MapCodec<? extends Reward>> TYPES = DeferredRegister.create(ApocRegistries.REWARD_TYPE, ApocInstance.MODID);

    static {
        TYPES.register("command", () -> Run.CODEC);
        TYPES.register("say", () -> Say.CODEC);
        TYPES.register("credit", () -> Credit.CODEC);
        TYPES.register("close", () -> Close.CODEC);
    }

    private Acts() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /**
     * {@code apoc_instance:command}: runs commands as the player, at permission level 2. He hears nothing of it; what one that
     * fails has to say is in the log.
     *
     * @param at  the marker they run at, facing as it does; with none, where the player is
     * @param run the commands, without the slash
     */
    public record Run(Optional<String> at, List<String> run) implements Reward {
        static final MapCodec<Run> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.optionalFieldOf("at").forGetter(Run::at),
                Codec.withAlternative(Codec.STRING.listOf(), Codec.STRING, List::of).fieldOf("run").forGetter(Run::run)
        ).apply(i, Run::new));

        @Override
        public MapCodec<Run> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            Instance instance = Instances.around(player).orElse(null);
            if (instance == null) return;
            CommandSourceStack source = player.createCommandSourceStack().withPermission(2).withSource(new Failures(instance));
            if (at.isPresent()) {
                BlockPos pos = instance.place(at.get()).orElse(null);
                if (pos == null) return;
                source = source.withPosition(Vec3.atBottomCenterOf(pos)).withRotation(instance.facing(at.get()));
            }
            for (String command : run) player.server.getCommands().performPrefixedCommand(source, command);
        }
    }

    /** Whom the commands of {@code instance}'s story talk to: only what goes wrong is taken down. */
    private record Failures(Instance instance) implements CommandSource {
        @Override
        public void sendSystemMessage(Component what) {
            LOG.warn("In the story of {}: {}", instance, what.getString());
        }

        @Override
        public boolean acceptsSuccess() {
            return false;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }
    }

    /**
     * {@code apoc_instance:say}: a line at the bottom of the screen of everybody inside, said by nobody who is there: a
     * radio, a loudspeaker. A companion's are apoc-companion's {@code apoc_companion:say}.
     *
     * @param seconds how long it stands there
     */
    public record Say(Component who, Component line, float seconds) implements Reward {
        static final MapCodec<Say> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ComponentSerialization.CODEC.fieldOf("who").forGetter(Say::who),
                ComponentSerialization.CODEC.fieldOf("line").forGetter(Say::line),
                Codec.floatRange(0.5F, 60).optionalFieldOf("seconds", 4F).forGetter(Say::seconds)
        ).apply(i, Say::new));

        @Override
        public MapCodec<Say> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            Instances.around(player).ifPresent(instance -> Instances.of(player.server).inside(instance)
                    .forEach(one -> Shown.send(one, new Shown.Line(who, line, Math.round(seconds * 20)))));
        }
    }

    /**
     * {@code apoc_instance:credit}: a title card at the edge of everybody's screen in there, for a while: who made it, who plays
     * whom (docs/title-cards.md). Nobody is kept from anything; one after the other, if they come too fast.
     */
    public record Credit(ResourceLocation card) implements Reward {
        static final MapCodec<Credit> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("card").forGetter(Credit::card)
        ).apply(i, Credit::new));

        @Override
        public MapCodec<Credit> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            Instances.around(player).ifPresent(instance -> Instances.of(player.server).inside(instance).forEach(one -> ScreenFx.title(one, card)));
        }
    }

    /** {@code apoc_instance:close}: closes the instance, as its button does: everybody is sent out, and everything in it is gone. */
    public record Close() implements Reward {
        static final MapCodec<Close> CODEC = MapCodec.unit(new Close());

        @Override
        public MapCodec<Close> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            Instances.around(player).ifPresent(Instances.of(player.server)::close);
        }
    }
}
