package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * Skills learned by doing (design doc: skills): who does a thing often comes to do it a little quicker, steadier or for less.
 * Provided by apoc-skills, which keeps everyone's practice; how much of it makes a level, what a level gives and what doing
 * the same over and over still counts for are its data. The others say what was just done ({@link #did}), and ask what the
 * number they are about to use is to be multiplied by ({@link #times}). Players have them, and companions someone owns.
 * Without a provider nobody learns anything: {@link #times} is 1 and {@link #level} 0. Lib 1.55.0.
 *
 * <p>The names of the skills and of the numbers they change are the table below: one more skill is one more name here and
 * one more file of apoc-skills' data. What is shown of them is translated by {@link #name}.
 */
public interface Skills {
    // The guns, each kind by itself.
    ResourceLocation PISTOL = ApocLib.id("pistol"), SMG = ApocLib.id("smg"), RIFLE = ApocLib.id("rifle"), SNIPER = ApocLib.id("sniper"),
            SHOTGUN = ApocLib.id("shotgun"), MACHINE_GUN = ApocLib.id("machine_gun");
    ResourceLocation MELEE = ApocLib.id("melee"), SEARCHING = ApocLib.id("searching"), DRESSING = ApocLib.id("dressing"), SURGERY = ApocLib.id("surgery"),
            REPAIRING = ApocLib.id("repairing"), RUNNING = ApocLib.id("running"), SNEAKING = ApocLib.id("sneaking");

    /** Every skill, in the order they are shown. */
    List<ResourceLocation> ALL = List.of(PISTOL, SMG, RIFLE, SNIPER, SHOTGUN, MACHINE_GUN, MELEE, SEARCHING, DRESSING, SURGERY, REPAIRING, RUNNING, SNEAKING);

    // What they change, each a number of whoever asks. Guns: how long a reload takes, how hard it kicks.
    ResourceLocation RELOAD_TIME = ApocLib.id("reload_time"), RECOIL = ApocLib.id("recoil");
    // Guns in the hands of one not a player, who aims by numbers: how far a round strays; how many times that at first, and how
    // long until it settles; how long to bring the gun up, and to begin aiming at one just seen; how many times wider on the
    // move; how much wider each round of a burst; how often the head is aimed at, and from how far.
    ResourceLocation SPREAD = ApocLib.id("spread"), FIRST_SPREAD = ApocLib.id("first_spread"), SETTLE_TIME = ApocLib.id("settle_time"),
            RAISE_TIME = ApocLib.id("raise_time"), REACTION_TIME = ApocLib.id("reaction_time"), MOVING_SPREAD = ApocLib.id("moving_spread"),
            BURST_CLIMB = ApocLib.id("burst_climb"), HEAD_AIM = ApocLib.id("head_aim"), HEAD_RANGE = ApocLib.id("head_range");
    // The rest: how long a blow takes to charge; how long to find a thing in a container; how long a medical item takes; what
    // surgery off a bed takes off a part's maximum; what a repair takes off what a piece can have again; what running costs in
    // food; how far a runner's steps are heard.
    ResourceLocation CHARGE_TIME = ApocLib.id("charge_time"), SEARCH_TIME = ApocLib.id("search_time"), USE_TIME = ApocLib.id("use_time"),
            MAX_LOSS = ApocLib.id("max_loss"), REPAIR_LOSS = ApocLib.id("repair_loss"), RUN_HUNGER = ApocLib.id("run_hunger"), FOOTSTEPS = ApocLib.id("footsteps");

    /** Every number they change, in the order they are shown. */
    List<ResourceLocation> WHAT = List.of(SPREAD, RELOAD_TIME, RECOIL, HEAD_AIM, HEAD_RANGE, REACTION_TIME, SETTLE_TIME, RAISE_TIME, FIRST_SPREAD, MOVING_SPREAD,
            BURST_CLIMB, CHARGE_TIME, SEARCH_TIME, USE_TIME, MAX_LOSS, REPAIR_LOSS, RUN_HUNGER, FOOTSTEPS);

    /**
     * What someone is born with in a skill.
     *
     * @param start the level they start at
     * @param cap   the highest they can come to
     */
    record Grade(int start, int cap) {
        public Grade {
            if (start < 0 || cap < start) throw new IllegalArgumentException("from " + start + " to " + cap);
        }
    }

    /**
     * {@code who} just did a thing that practises {@code skill}: {@code amount} of it, in the skill's own measure (damage done
     * with a gun, containers searched, metres run). Say only what counted for something, not a shot at a dummy or a friend, nor
     * a bandage on no wound. On the server; of one who learns nothing, it is dropped.
     */
    void did(LivingEntity who, ResourceLocation skill, double amount);

    /**
     * What {@code who}'s level in {@code skill} multiplies their {@code what} by: 1 for one who has not practised it, or for a
     * number the skill does not change. On the client, only of the player whose client it is; 1 of anyone else.
     */
    double times(LivingEntity who, ResourceLocation skill, ResourceLocation what);

    /** The level of {@code who} in {@code skill}: 0 for one who has not practised it. On the client as {@link #times}. */
    int level(LivingEntity who, ResourceLocation skill);

    /**
     * What {@code who}, one not a player (a companion), is born with, by skill; of one not named, they start at 0 and come to
     * 10. It is not kept: say it again each time they come into the world. What they have learned since is theirs, above it. On
     * the server.
     */
    void endow(LivingEntity who, Map<ResourceLocation, Grade> grades);

    /** The translation key of a skill of {@link #ALL}, or a number of {@link #WHAT}. */
    static String name(ResourceLocation id) {
        return id.toLanguageKey("skill");
    }

    Skills ABSENT = new Skills() {
        @Override
        public void did(LivingEntity who, ResourceLocation skill, double amount) {}

        @Override
        public double times(LivingEntity who, ResourceLocation skill, ResourceLocation what) {
            return 1;
        }

        @Override
        public int level(LivingEntity who, ResourceLocation skill) {
            return 0;
        }

        @Override
        public void endow(LivingEntity who, Map<ResourceLocation, Grade> grades) {}
    };
    ServiceKey<Skills> KEY = new ServiceKey<>(ApocLib.id("skills"), Skills.class, ABSENT);

    static Skills get() {
        return ApocServices.get(KEY);
    }
}
