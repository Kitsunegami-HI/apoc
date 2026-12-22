package dev.apoc.ark.camp;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.map.TerrainSummary;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * The camp on the ground under the ark (decided item 49): a pad for the ferry, a few merchants and a delivery machine.
 * One is put at the ark's anchor the first time the ark stops there, once the ground round it has been surveyed
 * ({@link LandingPregen}), or on {@code /apoc_ark camp place}. It is a structure template ({@code [ark] campTemplate})
 * centred on the anchor, its bottom layer the floor, on ground levelled for it ({@link CampGround}). Nothing protects it.
 *
 * <p>What belongs to other mods is named by data markers in it (structure blocks in data mode), and is put in only if
 * the mod is there:
 * <ul>
 *   <li>{@code apoc_ark:block <block> <other>}: that block (optionally with {@code [state]} and {@code {nbt}}); without its mod, the other.</li>
 *   <li>{@code apoc_ark:entity <type> <facing> <nbt>}: that entity, facing that way; without its mod, nothing.</li>
 * </ul>
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Camps {
    private static final Logger LOG = LogUtils.getLogger();
    private static final TicketType<ChunkPos> TICKET = TicketType.create("apoc_ark_camp", Comparator.comparingLong(ChunkPos::toLong));

    /** A camp on its way, round {@code middle} (its y does not count): the ground there is being loaded ({@code chunks}). */
    private record Coming(ServerLevel level, ResourceLocation template, BlockPos middle, List<ChunkPos> chunks) {
        boolean loaded() {
            return chunks.stream().allMatch(c -> level.getChunkSource().getChunkNow(c.x, c.z) != null && level.areEntitiesLoaded(c.toLong()));
        }

        void letGo() {
            chunks.forEach(c -> level.getChunkSource().removeRegionTicket(TICKET, c, 0, c));
        }
    }

    private static final List<Coming> COMING = new ArrayList<>();

    private Camps() {}

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        LandingArea area = ArkConfig.ship().campTemplate().isEmpty() ? null : LandingArea.current(server).orElse(null);
        if (area != null && !ArkState.get(server).hasCamp(key(area)) && LandingPregen.done(server, area)) place(server);
        for (Coming camp : List.copyOf(COMING)) {
            if (!camp.loaded()) continue;
            COMING.remove(camp);
            // Over a fixed building, too, it stands for good: the map's next refresh does not put the building back there.
            BuildingQuery.lasting(() -> build(camp));
            camp.letGo();
        }
    }

    /**
     * A chunk still being generated as the server closes may keep it from ever closing ({@link LandingPregen#finishAsked}).
     * A camp not built yet is forgotten as placed, so it comes the next time the server starts.
     */
    @SubscribeEvent
    static void onStopping(ServerStoppingEvent event) {
        for (Coming camp : COMING) {
            camp.chunks().forEach(c -> camp.level().getChunk(c.x, c.z));
            camp.letGo();
            ArkState.get(event.getServer()).forgetCamp(camp.level().dimension().location() + " " + camp.middle().getX() + " " + camp.middle().getZ());
        }
        COMING.clear();
    }

    /** How the world's ark data notes the camp at {@code area}'s anchor. */
    private static String key(LandingArea area) {
        return area.surface().location() + " " + area.centerX() + " " + area.centerZ();
    }

    /** Puts a camp under the ark, over whatever is there: round that column, which is empty if it cannot. */
    public static Optional<ColumnPos> place(MinecraftServer server) {
        LandingArea area = LandingArea.current(server).orElse(null);
        ResourceLocation template = ArkConfig.ship().campTemplate().orElse(null);
        if (area == null || template == null) return Optional.empty();
        // Noted whether or not it can be: the log says why not, and it is not tried again every tick.
        ArkState.get(server).noteCamp(key(area));
        return place(server.getLevel(area.surface()), template, area.centerX(), area.centerZ())
                ? Optional.of(new ColumnPos(area.centerX(), area.centerZ())) : Optional.empty();
    }

    /** Puts the camp {@code template} round {@code x, z}, over whatever is there, once the ground there has loaded. False without such a template. */
    public static boolean place(ServerLevel level, ResourceLocation template, int x, int z) {
        Optional<StructureTemplate> camp = level.getStructureManager().get(template);
        if (camp.isEmpty()) {
            LOG.error("No camp template {}", template);
            return false;
        }
        Vec3i size = camp.get().getSize();
        int wide = size.getX() / 2 + 1 + CampGround.SLOPE, deep = size.getZ() / 2 + 1 + CampGround.SLOPE;
        BlockPos middle = new BlockPos(x, 0, z);
        List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(middle.offset(-wide, 0, -deep)), new ChunkPos(middle.offset(wide, 0, deep))).toList();
        chunks.forEach(c -> level.getChunkSource().addRegionTicket(TICKET, c, 0, c));
        COMING.add(new Coming(level, template, middle, chunks));
        return true;
    }

    /** For the GameTests: whether a camp is on its way to {@code x, z}. */
    public static boolean coming(int x, int z) {
        return COMING.stream().anyMatch(c -> c.middle().getX() == x && c.middle().getZ() == z);
    }

    private static void build(Coming coming) {
        ServerLevel level = coming.level();
        StructureTemplate camp = level.getStructureManager().getOrCreate(coming.template());
        Vec3i size = camp.getSize();
        int west = coming.middle().getX() - size.getX() / 2, north = coming.middle().getZ() - size.getZ() / 2;
        BlockPos corner = new BlockPos(west, CampGround.level(level, west, north, size.getX(), size.getZ()), north);
        StructurePlaceSettings settings = new StructurePlaceSettings();
        List<StructureTemplate.StructureBlockInfo> markers = markers(camp, corner, settings);
        camp.placeInWorld(level, corner, corner, settings, level.getRandom(), Block.UPDATE_CLIENTS);
        put(level, coming.template(), markers, camp.getBoundingBox(settings, corner), Rotation.NONE);
        // apoc-map's map of it would show the ground as it was.
        TerrainSummary.survey(level, coming.chunks().getFirst(), coming.chunks().getLast());
        LOG.info("Placed the camp {} in {} at {}", coming.template(), level.dimension().location(), coming.middle().atY(corner.getY()));
    }

    /** The data markers of {@code template} placed from {@code corner} as {@code settings} has it: what {@link #put} puts in. */
    public static List<StructureTemplate.StructureBlockInfo> markers(StructureTemplate template, BlockPos corner, StructurePlaceSettings settings) {
        return template.filterBlocks(corner, settings, Blocks.STRUCTURE_BLOCK);
    }

    /**
     * Puts in what the data {@code markers} of a template just placed name ({@link Camps}), turned with it; a bad marker is
     * logged and left out.
     *
     * @param filled the blocks of the template
     * @return the entities they put in
     */
    public static List<Entity> put(ServerLevel level, ResourceLocation id, List<StructureTemplate.StructureBlockInfo> markers, BoundingBox filled, Rotation rotation) {
        AABB box = AABB.of(filled).inflate(1);
        List<Entity> put = new ArrayList<>();
        for (StructureTemplate.StructureBlockInfo marker : markers) {
            String metadata = marker.nbt() == null ? "" : marker.nbt().getString("metadata");
            try {
                Entity entity = mark(level, id, marker.pos(), metadata, box, rotation);
                if (entity != null) put.add(entity);
            } catch (CommandSyntaxException | RuntimeException e) {
                level.setBlock(marker.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                LOG.warn("Template {} has a bad marker, \"{}\"", id, metadata, e);
            }
        }
        return put;
    }

    /** Puts in what the marker at {@code pos} names, the template turned {@code rotation}: the entity it put in, if any. */
    private static @Nullable Entity mark(ServerLevel level, ResourceLocation id, BlockPos pos, String metadata, AABB camp, Rotation rotation)
            throws CommandSyntaxException {
        String trimmed = metadata.trim();
        int space = firstWhitespace(trimmed);
        String kind = space < 0 ? trimmed : trimmed.substring(0, space);
        String rest = space < 0 ? "" : trimmed.substring(space + 1).trim();
        switch (kind) {
            case "apoc_ark:block" -> {
                List<String> specs = splitSpecs(rest);
                if (specs.size() != 2) throw new IllegalArgumentException("expected two block specs");
                ResourceLocation primaryId = ResourceLocation.parse(blockId(specs.get(0)));
                String chosen = BuiltInRegistries.BLOCK.containsKey(primaryId) ? specs.get(0) : specs.get(1);
                BlockStateParser.BlockResult parsed = BlockStateParser.parseForBlock(level.holderLookup(Registries.BLOCK), chosen, true);
                BlockState state = parsed.blockState().rotate(rotation);
                level.setBlock(pos, state, Block.UPDATE_CLIENTS);
                CompoundTag nbt = parsed.nbt();
                if (nbt != null) {
                    BlockEntity be = level.getBlockEntity(pos);
                    if (be != null) {
                        CompoundTag copy = nbt.copy();
                        copy.putInt("x", pos.getX());
                        copy.putInt("y", pos.getY());
                        copy.putInt("z", pos.getZ());
                        be.loadWithComponents(copy, level.registryAccess());
                        be.setChanged();
                    }
                }
                return null;
            }
            case "apoc_ark:entity" -> {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                String[] words = rest.split("\\s+", 3);
                CompoundTag nbt = TagParser.parseTag(words[2]);
                nbt.putString("id", words[0]);
                EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse(words[0])).orElse(null);
                float yaw = rotation.rotate(Direction.byName(words[1])).toYRot();
                return type == null ? null : stand(level, id, pos, type, nbt, yaw, camp);
            }
            default -> throw new IllegalArgumentException("no such marker");
        }
    }

    private static int firstWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) return i;
        }
        return -1;
    }

    /** Splits block specs on top-level whitespace, keeping {@code [...]}, {@code {...}}, and quoted strings intact. */
    private static List<String> splitSpecs(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        int brackets = 0, braces = 0;
        char quote = 0;
        boolean escaped = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                cur.append(c);
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == quote) quote = 0;
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
                cur.append(c);
            } else if (c == '[') {
                brackets++;
                cur.append(c);
            } else if (c == ']' && brackets > 0) {
                brackets--;
                cur.append(c);
            } else if (c == '{') {
                braces++;
                cur.append(c);
            } else if (c == '}' && braces > 0) {
                braces--;
                cur.append(c);
            } else if (brackets == 0 && braces == 0 && Character.isWhitespace(c)) {
                if (!cur.isEmpty()) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
            } else {
                cur.append(c);
            }
        }
        if (!cur.isEmpty()) out.add(cur.toString());
        return out;
    }

    private static String blockId(String spec) {
        int bracket = spec.indexOf('[');
        int brace = spec.indexOf('{');
        int end = bracket < 0 ? brace : brace < 0 ? bracket : Math.min(bracket, brace);
        return end < 0 ? spec : spec.substring(0, end);
    }

    /** Stands an entity at {@code pos}: the one there, if the camp has been here before, goes. */
    private static @Nullable Entity stand(ServerLevel level, ResourceLocation template, BlockPos pos, EntityType<?> type, CompoundTag nbt, float yaw, AABB camp) {
        level.getEntities(type, camp, old -> old.blockPosition().getX() == pos.getX() && old.blockPosition().getZ() == pos.getZ()).forEach(Entity::discard);
        @Nullable Entity entity = EntityType.loadEntityRecursive(nbt, level, e -> {
            e.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0);
            e.setYHeadRot(yaw);
            e.setYBodyRot(yaw);
            return e;
        });
        if (entity == null) return null;
        if (!SpawnOrigin.marked(entity)) SpawnOrigin.mark(entity, SpawnOrigin.of(SpawnOrigin.Kind.STRUCTURE, template));
        return level.addFreshEntity(entity) ? entity : null;
    }
}
