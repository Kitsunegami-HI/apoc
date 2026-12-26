package dev.apoc.raid.loot.world;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.FieldSearch;
import dev.apoc.lib.service.FieldSkills;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.SearchContainerBlock;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.Quality;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.search.Searchable;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** A helper reaches the object herself. No fake player, menu packets, corpse or general inventory access. */
public final class FieldSearchAccess implements FieldSearch {
    @Override public @Nullable BlockPos browsing(ServerPlayer player) {
        if (!(player.containerMenu instanceof SearchMenu menu) || !menu.stillValid(player)) return null;
        if (menu.target() instanceof LootContainerBlockEntity box) return box.getBlockPos();
        if (menu.target() instanceof WorldContainer world) return world.position();
        return null;
    }

    @Override public @Nullable Site inspect(ServerPlayer player, BlockPos face) {
        ServerLevel level = player.serverLevel();
        if (player.isSpectator() || !level.isLoaded(face) || !level.getWorldBorder().isWithinBounds(face)) return null;
        var state = level.getBlockState(face);
        if (state.isAir()) return null;
        BlockPos main;
        if (state.getBlock() instanceof SearchContainerBlock block) {
            if (!block.reach(face, state).stream().allMatch(level::isLoaded)) return null;
            var box = block.container(level, face, state);
            if (box == null) return null;
            main = box.getBlockPos();
        } else {
            if (!SearchableBlocks.mayOpen(player, level, face, state)) return null;
            var parts = SearchableBlocks.blocksOf(level, face, state);
            if (parts.isEmpty()) return null;
            main = parts.getFirst();
        }
        return level.isLoaded(main) && level.mayInteract(player, face) && level.mayInteract(player, main)
                && level.getWorldBorder().isWithinBounds(main) ? new Site(main.immutable(), face.immutable()) : null;
    }

    private static boolean reaches(ServerPlayer owner, Mob worker, Site site) {
        ServerLevel level = owner.serverLevel();
        if (worker.level() != level || !worker.isAlive() || worker.isRemoved() || !owner.isAlive() || owner.isRemoved()
                || !owner.getUUID().equals(CompanionQuery.get().ownerOf(worker))
                || !CompanionQuery.get().onDuty(worker.getUUID())) return false;
        Vec3 eye = worker.getEyePosition(), center = Vec3.atCenterOf(site.face());
        if (eye.distanceToSqr(center) > 3.5 * 3.5) return false;
        var hit = level.clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, worker));
        return hit.getType() == HitResult.Type.MISS || site.face().equals(hit.getBlockPos()) || site.main().equals(hit.getBlockPos());
    }

    @Override public @Nullable Session open(ServerPlayer player, Mob worker, Site site) {
        if (!site.equals(inspect(player, site.face())) || !reaches(player, worker, site)
                || !PlayerActionEvent.allowed(player, ApocRaid.id("field_search"))) return null;
        ServerLevel level = player.serverLevel();
        Searchable target;
        if (level.getBlockEntity(site.main()) instanceof LootContainerBlockEntity box) {
            if (!box.search().searchers().isEmpty()) return null;
            box.prepare(Regions.forLoot(level, site.main()), player);
            target = box;
        } else {
            target = SearchableBlocks.prepareForFollower(player, site.face());
            if (target == null) return null;
        }
        SearchState state = target.search();
        Object token = new Object();
        if (!state.claim(token)) return null;
        if (target instanceof WorldContainer) SearchableBlocks.lid(level, site.main(), true);
        var epoch = Regions.forLoot(level, site.main()).epoch();
        return new Session() {
            private boolean ready;

            private boolean current() {
                if (!state.owns(token) || level != player.level() || !site.equals(inspect(player, site.face()))
                        || !reaches(player, worker, site) || epoch != Regions.forLoot(level, site.main()).epoch()) return false;
                if (target instanceof LootContainerBlockEntity box) return level.getBlockEntity(site.main()) == box && !box.isRemoved();
                var chunk = level.getChunkAt(site.main());
                if (!chunk.hasData(SearchableBlocks.DATA)) return false;
                var pile = chunk.getData(SearchableBlocks.DATA).pile(site.main(), level.getBlockState(site.main()));
                return pile != null && pile.search() == state;
            }

            @Override public Step step() {
                if (!current()) { close(); return Step.INTERRUPTED; }
                int rank = Math.clamp(FieldSkills.get().level(worker, FieldSkills.Skill.SEARCH), 0, 12);
                if (state.advance(level.getGameTime(), List.of(player), 1 + rank * .04)) {
                    target.searchChanged();
                    if (state.searchedFor(player)) FieldSkills.get().practiced(worker, FieldSkills.Skill.SEARCH);
                }
                ready = state.searchedFor(player);
                return ready ? Step.READY : Step.SEARCHING;
            }

            @Override public int slots() { return ready ? state.size() : 0; }

            @Override public ItemStack visible(int slot) {
                return slot >= 0 && slot < slots() && state.owns(token) && state.revealed(slot) && state.placedBy(slot) == null
                        ? state.item(slot).copy() : ItemStack.EMPTY;
            }

            @Override public boolean notable(int slot) {
                var item = visible(slot);
                return !item.isEmpty() && Quality.of(item).compareTo(Quality.EPIC) >= 0;
            }

            @Override public int take(int slot, ItemStack expected, int count, IItemHandler destination) {
                if (count < 1 || count > expected.getCount()) return 0;
                if (!current() || expected.isEmpty() || !ItemStack.matches(visible(slot), expected)
                        || !PlayerActionEvent.allowed(player, ApocRaid.id("field_search"))) return 0;
                if (!ItemHandlerHelper.insertItemStacked(destination, expected.copyWithCount(count), true).isEmpty()) return 0;
                if (!current() || !ItemStack.matches(visible(slot), expected)) return 0;
                // Both inventories live on this server thread. Leave any rejected remainder in its original slot.
                ItemStack rest = ItemHandlerHelper.insertItemStacked(destination, expected.copyWithCount(count), false);
                int taken = count - rest.getCount();
                if (taken > 0) {
                    state.setItem(slot, expected.copyWithCount(expected.getCount() - taken));
                    target.searchChanged();
                    target.taken(player, expected.copyWithCount(taken));
                }
                return taken;
            }

            @Override public void close() {
                if (!state.owns(token)) return;
                state.release(token);
                target.closedBy(player);
            }
        };
    }
}
