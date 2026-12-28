package dev.apoc.medical.temperature;

import com.google.common.collect.ImmutableList;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.event.ClimateEvent;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.HitLocation;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.damage.Reconciler;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * Body temperature (design doc, raid: M3b natural disasters and body temperature). Each second a player feels how warm
 * it is around them ({@link Felt}) and their core temperature ({@link Body#core}) goes towards it: down while it feels
 * colder than {@code [rules.temperature] comfort}, the faster the colder, and back up to 37 while it does not. Below
 * each of four marks they are worse off; that is the illness {@link #HYPOTHERMIA}, whose stage is the temperature, so
 * warming up is all it takes to be over it. Below the last the cold kills, a point at a time.
 *
 * <p>Other mods add to what is felt with {@link ClimateEvent}: apoc-raid a cold wave, apoc-ark an open deck.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Temperature {
    /** The illness, and the damage type it kills by. */
    public static final ResourceLocation HYPOTHERMIA = ApocMedical.id("hypothermia");
    public static final ResourceKey<DamageType> FROZE = ResourceKey.create(Registries.DAMAGE_TYPE, HYPOTHERMIA);
    /** Something hot to eat: it keeps the player warm for a while ({@code hotFood}). */
    public static final TagKey<Item> HOT_FOOD = TagKey.create(Registries.ITEM, ApocMedical.id("hot_food"));
    /** Cold damage: each point of it cools the core ({@code chillPerDamage}). */
    public static final TagKey<DamageType> CHILLING = TagKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("chilling"));

    /** A number of degrees Celsius: what a piece of clothing or a heat source adds. */
    public record Degrees(float celsius) {
        public static final Codec<Degrees> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(-100, 100).fieldOf("celsius").forGetter(Degrees::celsius)
        ).apply(i, Degrees::new));
    }

    /** {@code data/<namespace>/data_maps/item/warmth.json}: how much warmer a piece of clothing worn makes the player. Sent to clients, for tooltips. */
    public static final DataMapType<Item, Degrees> WARMTH = DataMapType.builder(ApocMedical.id("warmth"), Registries.ITEM, Degrees.CODEC)
            .synced(Degrees.CODEC, false).build();
    /** {@code data/<namespace>/data_maps/block/heat.json}: how much warmer a block makes it right next to it; a lit one only, if it can be unlit. */
    public static final DataMapType<Block, Degrees> HEAT = DataMapType.builder(ApocMedical.id("heat"), Registries.BLOCK, Degrees.CODEC).build();

    /** What clothing in {@link ApocTags.Items#WARM_CLOTHING} without a warmth of its own gives, by where it is worn. */
    private static final float WARM_HEAD = 3, WARM_CHEST = 7, WARM_LEGS = 5, WARM_FEET = 3;
    private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    /** The same noise as vanilla's for how much colder it is high up, from the same seed. */
    private static final PerlinSimplexNoise HEIGHT_NOISE = new PerlinSimplexNoise(new WorldgenRandom(new LegacyRandomSource(1234L)), ImmutableList.of(0));

    private Temperature() {}

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(WARMTH);
        event.register(HEAT);
    }

    /**
     * How warm it feels to a player, in degrees Celsius, term by term.
     *
     * @param place    the biome where they are, colder high up
     * @param night    the night's cold
     * @param snow     being snowed on
     * @param wet      being in water, rained on, or still wet
     * @param heat     the warmest heat source near
     * @param clothing what they wear, half while wet
     * @param food     something hot eaten lately
     * @param climate  what other mods add ({@link ClimateEvent})
     */
    public record Felt(float place, float night, float snow, float wet, float heat, float clothing, float food, float climate) {
        /** Nothing worked out: for whoever is not kept at a temperature. */
        public static final Felt NONE = new Felt(0, 0, 0, 0, 0, 0, 0, 0);

        public float total() {
            return place + night + snow + wet + heat + clothing + food + climate;
        }
    }

    /** How warm it feels to {@code player} now. */
    public static Felt felt(ServerPlayer player, Body body) {
        ServerLevel level = player.serverLevel();
        BlockPos feet = player.blockPosition(), eyes = BlockPos.containing(player.getEyePosition());
        boolean open = openAbove(level, eyes);
        float place = place(level, feet);
        float night = night(level) ? (float) (double) MedicalConfig.value(MedicalConfig.NIGHT) * (open ? 1 : 0.5f) : 0;
        float snow = snowedOn(level, eyes) ? (float) (double) MedicalConfig.value(MedicalConfig.SNOW) : 0;
        boolean wet = player.isInWater() || rainedOn(player) || body.wetTicks() > 0;
        float wetness = player.isInWater() ? (float) (double) MedicalConfig.value(MedicalConfig.WATER)
                : wet ? (float) (double) MedicalConfig.value(MedicalConfig.WET) : 0;
        float clothing = 0;
        for (EquipmentSlot slot : WORN) clothing += warmth(player.getItemBySlot(slot), slot);
        // What is worn in apoc-gear's slots (a face cloth, say) by its own warmth; the slot defaults are the vanilla slots'.
        for (ItemStack worn : GearQuery.get().worn(player)) clothing += warmth(worn, EquipmentSlot.BODY);
        if (wet) clothing *= 0.5f;
        float food = body.warmFoodTicks() > 0 ? (float) (double) MedicalConfig.value(MedicalConfig.HOT_FOOD) : 0;
        ClimateEvent climate = NeoForge.EVENT_BUS.post(new ClimateEvent(player, feet));
        return new Felt(place, night, snow, wetness, heat(level, player.position()), clothing, food, climate.total());
    }

    /**
     * What a place feels like: vanilla's temperature there, in degrees Celsius. That is the biome's, as its modifier has it
     * (frozen oceans are warmer in places), colder above y 80 by a little more or less from place to place, as vanilla
     * works it out for snow (whose own method is private).
     */
    public static float place(ServerLevel level, BlockPos pos) {
        Biome biome = level.getBiome(pos).value();
        float t = biome.getModifiedClimateSettings().temperatureModifier().modifyTemperature(pos, biome.getBaseTemperature());
        if (pos.getY() > 80) {
            float noise = (float) (HEIGHT_NOISE.getValue((float) pos.getX() / 8.0F, (float) pos.getZ() / 8.0F, false) * 8.0);
            t -= (noise + pos.getY() - 80) * 0.05f / 40;
        }
        float celsius = (float) (t * MedicalConfig.value(MedicalConfig.PLACE_SCALE) + MedicalConfig.value(MedicalConfig.PLACE_OFFSET));
        return Math.min(celsius, (float) (double) MedicalConfig.value(MedicalConfig.PLACE_MAX));
    }

    /** Night by the time of day (not by how dark the sky is: a thunderstorm at noon is not night); never where time stands still. */
    static boolean night(ServerLevel level) {
        if (level.dimensionType().hasFixedTime()) return false;
        long time = level.getDayTime() % 24000;
        return time >= 13000 && time < 23000;
    }

    /** Nothing that keeps the rain off overhead (glass does). */
    public static boolean openAbove(ServerLevel level, BlockPos eyes) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, eyes).getY() <= eyes.getY();
    }

    private static boolean rainedOn(ServerPlayer player) {
        return player.level().isRainingAt(player.blockPosition()) || player.level().isRainingAt(BlockPos.containing(player.getEyePosition()));
    }

    private static boolean snowedOn(ServerLevel level, BlockPos eyes) {
        return level.isRaining() && openAbove(level, eyes) && level.getBiome(eyes).value().getPrecipitationAt(eyes) == Biome.Precipitation.SNOW;
    }

    /** What {@code stack} worn in {@code slot} adds. */
    public static float warmth(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty()) return 0;
        Degrees own = stack.getItemHolder().getData(WARMTH);
        if (own != null) return own.celsius();
        if (!stack.is(ApocTags.Items.WARM_CLOTHING)) return 0;
        return switch (slot) {
            case HEAD -> WARM_HEAD;
            case CHEST -> WARM_CHEST;
            case LEGS -> WARM_LEGS;
            case FEET -> WARM_FEET;
            default -> 0;
        };
    }

    /** The warmest heat source around {@code at}: all of its heat within a block and a half, none from {@code heatRadius} on. */
    public static float heat(ServerLevel level, Vec3 at) {
        int r = MedicalConfig.value(MedicalConfig.HEAT_RADIUS);
        BlockPos centre = BlockPos.containing(at.x, at.y + 0.5, at.z);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        float best = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    pos.setWithOffset(centre, dx, dy, dz);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) continue;
                    Degrees heat = state.getBlockHolder().getData(HEAT);
                    if (heat == null || heat.celsius() <= best) continue;
                    if (state.hasProperty(BlockStateProperties.LIT) && !state.getValue(BlockStateProperties.LIT)) continue;
                    double d = Math.sqrt(pos.getCenter().distanceToSqr(at.x, at.y + 0.5, at.z));
                    float share = (float) Math.max(0, Math.min(1, (r - d) / Math.max(0.5, r - 1.5)));
                    best = Math.max(best, heat.celsius() * share);
                }
            }
        }
        return best;
    }

    /** How cold the body is: 1–4 as each mark is passed, 0 for not at all. */
    public static int stage(Body body) {
        if (!Subsystem.TEMPERATURE.on()) return 0;
        float core = body.core();
        if (core < MedicalConfig.value(MedicalConfig.FREEZING_BELOW)) return 4;
        if (core < MedicalConfig.value(MedicalConfig.NUMB_BELOW)) return 3;
        if (core < MedicalConfig.value(MedicalConfig.SHIVERING_BELOW)) return 2;
        return core < MedicalConfig.value(MedicalConfig.CHILLED_BELOW) ? 1 : 0;
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        boolean second = event.getServer().getTickCount() % 20 == 0;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Body body = Bodies.peek(player);
            if (body == null || player.isDeadOrDying() || player.isSpectator()) continue;
            touched(player, body);
            if (second) second(player, body, kept(player) ? felt(player, body) : Felt.NONE);
        }
    }

    /** Whether {@code player} is kept at a temperature: it is switched on, and they are not invulnerable (creative). */
    public static boolean kept(ServerPlayer player) {
        return Subsystem.TEMPERATURE.on() && !player.getAbilities().invulnerable;
    }

    /** One tick: in water or rain even for a moment, and the player is wet for {@code wetSeconds}. */
    public static void touched(ServerPlayer player, Body body) {
        if (player.isInWaterOrRain()) body.setWetTicks(20 * MedicalConfig.value(MedicalConfig.WET_SECONDS));
    }

    /** One second of feeling {@code felt}. Public for GameTests, which run the clock by hand. */
    public static void second(ServerPlayer player, Body body, Felt felt) {
        body.setWetTicks(player.isInWater() || rainedOn(player) ? 20 * MedicalConfig.value(MedicalConfig.WET_SECONDS) : body.wetTicks() - 20);
        body.setWarmFoodTicks(body.warmFoodTicks() - 20);
        if (!kept(player)) {
            body.setCore(Body.NORMAL_CORE);
            body.stopFreezing();
            return;
        }
        float core = body.core(), t = felt.total(), comfort = (float) (double) MedicalConfig.value(MedicalConfig.COMFORT);
        if (t < comfort) {
            core -= (float) ((comfort - t) * MedicalConfig.value(MedicalConfig.COOLING));
        } else if (core < Body.NORMAL_CORE) {
            core = Math.min(Body.NORMAL_CORE, core + (float) (MedicalConfig.value(MedicalConfig.WARMING) + (t - comfort) * MedicalConfig.value(MedicalConfig.WARMING_PER_DEGREE)));
        }
        if (player.getTicksFrozen() > 0) core -= (float) (MedicalConfig.value(MedicalConfig.FROZEN) * (player.isFullyFrozen() ? 2 : 1));
        setCore(body, core);
        if (stage(body) < 4) {
            body.stopFreezing();
        } else if (body.freezingSecond() >= MedicalConfig.value(MedicalConfig.FREEZING_EVERY)) {
            body.stopFreezing();
            DamageSource froze = new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(FROZE));
            DamagePipeline.hurtDirectly(player, Reconciler.settle(player), froze, HitLocation.WHOLE_BODY,
                    (float) (double) MedicalConfig.value(MedicalConfig.FREEZING_DAMAGE));
        }
    }

    /** Sets the core to {@code core}: no lower than {@code lowest}, no higher than 37. */
    private static void setCore(Body body, float core) {
        body.setCore(Math.max((float) (double) MedicalConfig.value(MedicalConfig.LOWEST), Math.min(Body.NORMAL_CORE, core)));
    }

    /** {@code degrees} off the core at once (snow held to a wound), of a player kept at a temperature. */
    public static void chill(ServerPlayer player, Body body, float degrees) {
        if (kept(player)) setCore(body, body.core() - degrees);
    }

    /** Before apoc-medical books it (which leaves vanilla's number at what vanilla health loses, nothing for a limb). */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void chilled(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.getSource().is(CHILLING) || !(event.getNewDamage() > 0)) return;
        Body body = Bodies.peek(player);
        if (body == null || !Subsystem.TEMPERATURE.on() || player.getAbilities().invulnerable) return;
        setCore(body, body.core() - (float) (event.getNewDamage() * MedicalConfig.value(MedicalConfig.CHILL_PER_DAMAGE)));
    }

    @SubscribeEvent
    static void eaten(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getItem().is(HOT_FOOD)) {
            Bodies.of(player).setWarmFoodTicks(20 * MedicalConfig.value(MedicalConfig.HOT_FOOD_SECONDS));
        }
    }
}
