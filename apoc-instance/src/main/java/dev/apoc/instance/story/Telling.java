package dev.apoc.instance.story;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.world.Setting;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;

/**
 * How far the {@link Story stories} of the instances in one dimension have got, and their going on: nothing happens while
 * nobody alive is inside, and what has happened does not happen again, whoever leaves, dies or comes back, and whether the
 * server stops.
 *
 * <p>Whatever happens happens to one player: the one who had the last step over, or, with them gone, whoever is inside.
 *
 * <p>Kept with the dimension ({@code data/apoc_instance_stories.dat} beside its chunks), and written when those are, not
 * with {@code InstanceState}, which is written more often: a door the story opened, a mob it let out are in the chunks,
 * and after a crash the one is to be as old as the other.
 */
@EventBusSubscriber(modid = ApocInstance.MODID)
public final class Telling extends SavedData {
    private static final String NAME = "apoc_instance_stories";
    private static final Factory<Telling> FACTORY = new Factory<>(Telling::new, Telling::load, null);
    /** How often what a step waits for is looked at, in ticks. */
    private static final int LOOK_EVERY = 5;

    /** How far one instance's has got. */
    private static final class Place {
        /** Which step is on, how many of its acts have happened, and how many ticks ago the last of them. */
        int step, acts, waited;
        /** Who had the last step over. */
        @Nullable UUID who;
    }

    /** By the instances' numbers, which are never given again. */
    private final Map<Integer, Place> places = new HashMap<>();

    private static Telling of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    // ---- What is on.

    /** Which step of its story is on in {@code instance}, from 0 on; as many as it has steps once it is over. */
    public static int at(ServerLevel level, Instance instance) {
        Place place = of(level).places.get(instance.id());
        return place == null ? 0 : place.step;
    }

    static Optional<Story.Step> step(ServerLevel level, Instance instance) {
        return instance.phase() != Instance.Phase.OPEN ? Optional.empty()
                : instance.story().map(Story::steps).filter(steps -> at(level, instance) < steps.size()).map(steps -> steps.get(at(level, instance)));
    }

    /** Goes to the step {@code to} of {@code instance}'s story and begins it; what would have happened on the way there does not. */
    public static void go(ServerLevel level, Instance instance, int to) {
        Telling telling = of(level);
        Place place = new Place();
        place.step = to;
        telling.places.put(instance.id(), place);
        telling.setDirty();
    }

    /** {@code instance} is gone. */
    public static void forget(ServerLevel level, Instance instance) {
        Telling telling = of(level);
        if (telling.places.remove(instance.id()) != null) telling.setDirty();
    }

    // ---- Going on.

    /** {@code player} has come into {@code instance}, or back. */
    public static void cameIn(ServerPlayer player, Instance instance) {
        if (instance.phase() == Instance.Phase.OPEN) instance.story().ifPresent(story -> story.comingIn().forEach(what -> what.grant(player)));
    }

    /** A tick of {@code instance}'s story, which is open. */
    public static void tick(ServerLevel level, Instance instance) {
        Story story = instance.story().orElse(null);
        if (story == null) return;
        List<ServerPlayer> inside = Instances.of(level.getServer()).inside(instance);
        if (!inside.isEmpty()) of(level).tick(instance, story, inside);
    }

    private void tick(Instance instance, Story story, List<ServerPlayer> inside) {
        Place place = places.computeIfAbsent(instance.id(), id -> new Place());
        if (place.step >= story.steps().size()) return;
        setDirty();
        Story.Step step = story.steps().get(place.step);
        ServerPlayer who = inside.stream().filter(p -> p.getUUID().equals(place.who)).findFirst().orElse(inside.getFirst());
        for (; place.acts < step.acts().size() && place.waited >= step.acts().get(place.acts).ticks(); place.waited = 0) {
            step.acts().get(place.acts++).what().grant(who);
            // It may have closed the instance.
            if (instance.phase() != Instance.Phase.OPEN) return;
        }
        place.waited++;
        ServerPlayer over = !step.until().isEmpty() ? met(step, who, inside) : place.acts == step.acts().size() ? who : null;
        if (over == null) return;
        place.step++;
        place.acts = place.waited = 0;
        place.who = over.getUUID();
    }

    /** For whom of those inside all that {@code step} waits for holds, {@code who} asked first; null for nobody. */
    private static @Nullable ServerPlayer met(Story.Step step, ServerPlayer who, List<ServerPlayer> inside) {
        if (who.server.getTickCount() % LOOK_EVERY != 0) return null;
        if (met(step, who)) return who;
        return inside.stream().filter(one -> one != who && met(step, one)).findFirst().orElse(null);
    }

    private static boolean met(Story.Step step, ServerPlayer one) {
        return step.until().stream().allMatch(condition -> condition.test(one));
    }

    @SubscribeEvent
    static void onFall(LivingFallEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level) || Setting.of(level).isEmpty()) return;
        if (Instances.of(level.getServer()).at(level, event.getEntity().blockPosition()).flatMap(i -> step(level, i)).filter(Story.Step::safeFall).isPresent()) event.setCanceled(true);
    }

    // ---- Kept.

    /** For the GameTests: written out and read back in, as a restart would. */
    public static void reload(ServerLevel level) {
        level.getDataStorage().set(NAME, load(of(level).save(new CompoundTag(), level.registryAccess()), level.registryAccess()));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        places.forEach((id, place) -> {
            CompoundTag one = new CompoundTag();
            one.putInt("instance", id);
            one.putInt("step", place.step);
            one.putInt("acts", place.acts);
            one.putInt("waited", place.waited);
            if (place.who != null) one.putUUID("who", place.who);
            list.add(one);
        });
        tag.put("stories", list);
        return tag;
    }

    private static Telling load(CompoundTag tag, HolderLookup.Provider registries) {
        Telling telling = new Telling();
        ListTag list = tag.getList("stories", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            Place place = new Place();
            place.step = one.getInt("step");
            place.acts = one.getInt("acts");
            place.waited = one.getInt("waited");
            place.who = one.hasUUID("who") ? one.getUUID("who") : null;
            telling.places.put(one.getInt("instance"), place);
        }
        return telling;
    }
}
