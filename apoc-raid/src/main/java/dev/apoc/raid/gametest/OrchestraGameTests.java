package dev.apoc.raid.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.noise.Music;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** With Starbloom Orchestra installed ({@link GunModTests}): its piano, played. That mod is not on the compiler's path, so it is asked by name. */
@PrefixGameTestTemplate(false)
public final class OrchestraGameTests {
    private static final String MUSIC = "dev.starbloom.orchestra.music.";

    private OrchestraGameTests() {}

    /** Notes a player plays are heard as one noise every two seconds, from the player; sitting there and playing nothing is not. */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty", timeoutTicks = 400)
    public static void aPlayedPianoIsHeard(GameTestHelper h) throws ReflectiveOperationException {
        BlockEntity piano = piano(h);
        // Not one of the game's: a mock's connection does not know that mod's payloads
        ServerPlayer player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "[Pianist]"));
        player.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 3))));
        Method sit = piano.getClass().getMethod("setPerformer", UUID.class);
        sit.invoke(piano, player.getUUID());
        h.assertTrue(heard(player).isEmpty(), "somebody who sits at the piano and plays nothing is heard");

        Class<?> note = Class.forName(MUSIC + "MusicPayloads$LiveNote"), notes = Class.forName(MUSIC + "MusicPayloads$LiveNotes");
        Object played = notes.getConstructor(BlockPos.class, List.class).newInstance(piano.getBlockPos(), List.of(note.getConstructor(int.class, int.class, int.class).newInstance(0, 60, 90)));
        Method live = Class.forName(MUSIC + "Instruments").getDeclaredMethod("live", notes, IPayloadContext.class);
        live.setAccessible(true);
        IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(), new Class<?>[]{IPayloadContext.class}, (its, method, args) -> method.getName().equals("player") ? player : null);
        live.invoke(null, played, context);
        live.invoke(null, played, context);
        h.assertTrue(heard(player).equals(List.of((float) RaidConfig.noise().music())), "two notes at once are heard as " + heard(player));
        h.runAfterDelay(45, () -> {
            try {
                sit.invoke(piano, player.getUUID());
                live.invoke(null, played, context);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            h.assertTrue(heard(player).size() == 2, "a note two seconds later is heard as " + heard(player));
            h.succeed();
        });
    }

    /** A piano that plays by itself is heard as it begins and then every five seconds, from where it stands; once it is stopped no more. */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty", timeoutTicks = 600)
    public static void aPianoThatPlaysByItselfIsHeard(GameTestHelper h) throws ReflectiveOperationException {
        BlockEntity piano = piano(h);
        Method stop = piano.getClass().getMethod("stopPlayback");
        piano.getClass().getMethod("playTemporary", UUID.class, long.class, int.class).invoke(piano, UUID.randomUUID(), 1L, 600_000);
        h.assertTrue(heard(piano) == 1, "as it begins a piano is heard " + heard(piano) + " times");
        h.runAfterDelay(210, () -> {
            int by = heard(piano);
            h.assertTrue(by == 3, "after ten seconds a piano that plays by itself was heard " + by + " times");
            try {
                stop.invoke(piano);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            h.runAfterDelay(110, () -> {
                h.assertTrue(heard(piano) == by, "a piano that was stopped is still heard");
                h.succeed();
            });
        });
    }

    /** A grand piano, two by two, its front to the south; the block entity of its main part. */
    private static BlockEntity piano(GameTestHelper h) {
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("starbloom_orchestra:nocturne_grand_piano"));
        IntegerProperty part = (IntegerProperty) block.getStateDefinition().getProperty("part");
        BlockPos at = new BlockPos(3, 1, 2);
        for (int i = 0; i < 4; i++) {
            BlockState state = block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH).setValue(part, i);
            h.getLevel().setBlock(h.absolutePos(at.offset(-(i & 1), 0, -(i >> 1))), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        BlockEntity piano = h.getLevel().getBlockEntity(h.absolutePos(at));
        h.assertTrue(piano != null, "the piano has no block entity at its main part");
        return piano;
    }

    private static List<Float> heard(ServerPlayer by) {
        return NoiseTestHooks.heard().stream().filter(n -> n.kind().equals(Music.MUSIC) && n.source() == by).map(NoiseEvent::loudness).toList();
    }

    private static int heard(BlockEntity piano) {
        return (int) NoiseTestHooks.heard().stream().filter(n -> n.kind().equals(Music.MUSIC) && n.source() == null && n.pos().equals(piano.getBlockPos().getCenter())).count();
    }
}
