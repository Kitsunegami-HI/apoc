package dev.apoc.skills;

import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.Skills;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The lib's {@link Skills}: players learn by what they do; a companion someone owns does while her owner is out on a sortie
 * and she is on duty. A round, in which more and more of the same counts for less and less, is a sortie; off one, a day.
 */
public final class Learning implements Skills {
    @Override
    public void did(LivingEntity who, ResourceLocation skill, double amount) {
        MinecraftServer server = who.getServer();
        if (server == null || who.level().isClientSide() || !(amount > 0) || !Double.isFinite(amount)) return;
        Course course = course(who, skill);
        ServerPlayer player = who instanceof ServerPlayer p ? p : owner(server, who);
        if (course == null || player == null) return;
        UUID sortie = player.getData(Practice.TYPE).sortie;
        if (player != who && sortie == null) return;
        Practice practice = who.getData(Practice.TYPE);
        int was = practice.level(skill, course);
        practice.add(skill, course, amount, sortie != null ? sortie.toString() : "day " + server.overworld().getDayTime() / 24000);
        int is = practice.level(skill, course);
        if (is <= was) return;
        Component name = Component.translatable(Skills.name(skill));
        // In its own colour: a screen that shows what the action bar says may have another for it.
        player.displayClientMessage((player == who ? Component.translatable("apoc_skills.up", name, is) : Component.translatable("apoc_skills.up.other", who.getDisplayName(), name, is))
                .withStyle(ChatFormatting.GREEN), true);
        if (player == who) Sync.done(player);
    }

    /** Who owns {@code companion}, she being on duty and he here; null for none. */
    private static @Nullable ServerPlayer owner(MinecraftServer server, LivingEntity companion) {
        UUID owner = CompanionQuery.get().ownerOf(companion);
        return owner == null || !CompanionQuery.get().onDuty(companion.getUUID()) ? null : server.getPlayerList().getPlayer(owner);
    }

    /** How {@code who} learns {@code skill}, on the server; null for one who does not. */
    private static @Nullable Course course(LivingEntity who, ResourceLocation skill) {
        if (who instanceof Player) return Skill.courses(true).get(skill);
        return who.hasData(Practice.TYPE) || CompanionQuery.get().ownerOf(who) != null ? Skill.courses(false).get(skill) : null;
    }

    @Override
    public double times(LivingEntity who, ResourceLocation skill, ResourceLocation what) {
        if (who.level().isClientSide()) return Mine.is(who) ? Mine.times(skill, what) : 1;
        Course course = who.hasData(Practice.TYPE) ? course(who, skill) : null;
        return course == null ? 1 : course.times(who.getData(Practice.TYPE).level(skill, course), what);
    }

    @Override
    public int level(LivingEntity who, ResourceLocation skill) {
        if (who.level().isClientSide()) return Mine.is(who) ? Mine.level(skill) : 0;
        Course course = who.hasData(Practice.TYPE) ? course(who, skill) : null;
        return course == null ? 0 : who.getData(Practice.TYPE).level(skill, course);
    }

    /** Has {@code who} at {@code level} of {@code skill}, as near as they can come to it; whether they learn it at all. On the server. */
    public static boolean set(LivingEntity who, ResourceLocation skill, int level) {
        Course course = course(who, skill);
        if (course == null) return false;
        Practice practice = who.getData(Practice.TYPE);
        Grade born = practice.born(skill);
        practice.done.put(skill, Math.max(0, course.needed(Math.min(level, course.cap(born))) - course.needed(born.start())));
        if (who instanceof ServerPlayer player) Sync.done(player);
        return true;
    }

    @Override
    public void endow(LivingEntity who, Map<ResourceLocation, Grade> grades) {
        if (!who.level().isClientSide() && !(who instanceof Player)) who.getData(Practice.TYPE).born = Map.copyOf(grades);
    }
}
