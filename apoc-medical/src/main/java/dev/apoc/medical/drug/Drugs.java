package dev.apoc.medical.drug;

import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.Skills;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Firsts;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dose;
import dev.apoc.medical.body.HitLocation;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.body.Wound;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.illness.Catching;
import dev.apoc.medical.illness.Illnesses;
import dev.apoc.medical.infection.Infection;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Injury;
import dev.apoc.medical.miasma.Miasma;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.radiation.Radiation;
import dev.apoc.medical.temperature.Temperature;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The drugs (design: 医疗 药品与用药 v0.1): every file in {@code data/<namespace>/apoc_medical/drug/} ({@link Drug}),
 * read again on {@code /reload} and sent to clients (they need the use time and animation). Using one
 * ({@link #administer}) adds its drug load and starts a {@link Dose} on the body; each tick every dose works at the
 * strength its curve gives, treats its wounds once it reaches full strength, and ends when the curve does. The same drug
 * on the same part does not add up: it is refreshed (back to full strength if past it), while its load adds up all the
 * same. The load is metabolised with a half-life; too much is an overdose, from nausea up to sudden death.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Drugs {
    /** Death by overdose. */
    public static final ResourceKey<DamageType> OVERDOSE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("overdose"));
    /** What a drug that hurts does ({@link Drug.EffectTypes#HURT}): powder burnt in a wound. */
    public static final ResourceKey<DamageType> ROUGH_TREATMENT = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("rough_treatment"));

    private static volatile Map<ResourceLocation, Drug> byId = Map.of();
    private static volatile Map<Item, ResourceLocation> byItem = Map.of();
    /** The drugs that are any item of a tag, by id. Asked item by item: tags are bound only after the data is read. */
    private static volatile Map<ResourceLocation, ItemKind> byTag = Map.of();

    static final CodecJsonLoader<Drug> LOADER = new CodecJsonLoader<>("apoc_medical/drug", Drug.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Drug> entries) {
            Map<Item, ResourceLocation> items = new HashMap<>();
            Map<ResourceLocation, ItemKind> tags = new TreeMap<>();
            entries.forEach((id, drug) -> drug.item().only().ifPresentOrElse(item -> items.put(item, id), () -> tags.put(id, drug.item())));
            byId = entries;
            byItem = Map.copyOf(items);
            byTag = Collections.unmodifiableMap(tags);
        }
    };

    private Drugs() {}

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
        event.addListener(Interaction.LOADER);
    }

    /** The tables belong to the server that loaded them: a single player client keeps running after it stops. */
    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        byId = Map.of();
        byItem = Map.of();
        byTag = Map.of();
        Interaction.rules = List.of();
    }

    /** Clients get the drugs on joining and on every reload. */
    @SubscribeEvent
    static void sync(OnDatapackSyncEvent event) {
        DrugSync.Payload payload = DrugSync.payload(byId);
        event.getRelevantPlayers().forEach(p -> BodySync.sendTo(p, payload));
    }

    public static @Nullable Drug get(ResourceLocation id) {
        return byId.get(id);
    }

    /** One more drug, of one item, till the next reload. Public for GameTests, for what another mod's item is not there to try. */
    public static synchronized void put(ResourceLocation id, Drug drug) {
        Map<ResourceLocation, Drug> drugs = new HashMap<>(byId);
        Map<Item, ResourceLocation> items = new HashMap<>(byItem);
        drugs.put(id, drug);
        items.put(drug.item().only().orElseThrow(), id);
        byId = Map.copyOf(drugs);
        byItem = Map.copyOf(items);
    }

    /**
     * Whether {@code user}, not a player, would use the medical item {@code stack} on itself now, and how (lib's
     * {@code MedicalApi#plan}): only a plain use that puts the drug to work, not one that takes something off, nor of a
     * drug only players use ({@link #unaided}).
     */
    public static @Nullable dev.apoc.lib.service.MedicalApi.Use plan(LivingEntity user, net.minecraft.world.item.ItemStack stack) {
        ResourceLocation id = idOf(stack.getItem());
        Drug drug = id == null ? null : byId.get(id);
        Body body = drug == null || !unaided(drug) || user instanceof Player || !Bodies.has(user) ? null : Bodies.peek(user);
        if (body == null || !(choose(body, id, drug, Surgery.Site.of(Lying.is(user))) instanceof On on) || on.takeOff() || Radiation.needsBed(user, drug)) return null;
        return new dev.apoc.lib.service.MedicalApi.Use(useTicks(Math.max(1, drug.useTicks()), user, user), drug.animation().getSerializedName());
    }

    /**
     * Whether those not players (companions) use {@code drug} of their own accord: no desperate measure ({@link
     * Drug#improvised}), nor one that takes several or needs something besides, since they spend one of what they hold.
     */
    private static boolean unaided(Drug drug) {
        return !drug.playerOnly() && !drug.improvised() && drug.count() == 1 && drug.needs().isEmpty();
    }

    /** {@code user}, not a player, uses {@code stack} on itself now ({@code MedicalApi#use}). Whether it was used. */
    public static boolean selfUse(LivingEntity user, net.minecraft.world.item.ItemStack stack) {
        if (plan(user, stack) == null) return false;
        ResourceLocation id = idOf(stack.getItem());
        Drug drug = byId.get(id);
        Body body = Reconciler.settle(user);
        return administer(user, user, body, id, drug, choose(body, id, drug, Surgery.Site.of(Lying.is(user))), null) == Result.USED;
    }

    /**
     * Whether {@code user}, not a player (a companion), would use {@code stack} on {@code patient} now, another player or
     * non-player with a body, and how (lib's {@code MedicalApi#plan(user, patient, drug)}, 1.26.0): a use on the part that
     * needs it most ({@link #choose}), not one that takes something off, nor of a drug only players use ({@link #unaided}),
     * taking as long as it would take the user in hand
     * (longer while the user is down). A surgery kit operates as a player's does ({@link Surgery}): on a patient lying on
     * a surgery bed (lib 1.32.0) a part at zero brought back, the lethal wound ended, a part's maximum given back; off a bed
     * an arm, a leg or the abdomen at zero brought back, short of some of its maximum (the lead, 2026-12-19).
     */
    public static @Nullable dev.apoc.lib.service.MedicalApi.Use planOn(LivingEntity user, LivingEntity patient, net.minecraft.world.item.ItemStack stack) {
        ResourceLocation id = idOf(stack.getItem());
        Drug drug = id == null ? null : byId.get(id);
        if (drug == null || !unaided(drug) || user instanceof Player || user == patient || !Bodies.has(patient)) return null;
        Body body = Bodies.peek(patient);
        if (body == null || !(choose(body, id, drug, Surgery.Site.of(Lying.is(patient))) instanceof On on) || on.takeOff() || Radiation.needsBed(patient, drug)) return null;
        return new dev.apoc.lib.service.MedicalApi.Use(useTicks(Math.max(1, drug.useTicks()), user, patient), drug.animation().getSerializedName());
    }

    /**
     * {@code user}, not a player, uses {@code stack} on {@code patient} now ({@code MedicalApi#use(user, patient, drug)}),
     * near them ({@code treatRange}, as from the medical screen) and seeing them, both alive. Whether it was used.
     */
    public static boolean useOn(LivingEntity user, LivingEntity patient, net.minecraft.world.item.ItemStack stack) {
        if (planOn(user, patient, stack) == null || !user.isAlive() || !patient.isAlive() || patient.isSpectator() || user.level() != patient.level()
                || user.distanceTo(patient) > MedicalConfig.value(MedicalConfig.TREAT_RANGE) || !user.hasLineOfSight(patient)) return false;
        ResourceLocation id = idOf(stack.getItem());
        Drug drug = byId.get(id);
        Body body = Reconciler.settle(patient);
        return administer(user, patient, body, id, drug, choose(body, id, drug, Surgery.Site.of(Lying.is(patient))), null) == Result.USED;
    }

    /**
     * Whether {@code user}'s use of {@code stack} on {@code patient} now, as {@code MedicalApi#plan} would have it, stops
     * or holds back a bleed of theirs (lib 1.38.0 {@code MedicalApi#stopsBleeding}): it goes on a part (or the whole
     * body) with a bleed still flowing that it treats, takes off, seeks or holds back. So one who gets one down up stops
     * their bleeding first.
     */
    public static boolean stopsBleeding(LivingEntity user, LivingEntity patient, ItemStack stack) {
        ResourceLocation id = idOf(stack.getItem());
        Drug drug = id == null ? null : byId.get(id);
        if (drug == null || (user == patient ? plan(user, stack) : planOn(user, patient, stack)) == null) return false;
        Body body = Bodies.peek(patient);
        if (body == null || !(choose(body, id, drug, Surgery.Site.of(Lying.is(patient))) instanceof On on) || on.takeOff()) return false;
        boolean holds = drug.has(Drug.EffectTypes.STOP_BLEEDING);
        for (Part part : Part.ALL) {
            if (on.part() != null && part != on.part() || !(bleedFactor(body, part) > 0)) continue;
            for (Map.Entry<ResourceLocation, Wound> e : body.wounds(part).entrySet()) {
                ResourceLocation injury = e.getKey();
                if (!Injuries.bleeds(injury) || e.getValue().treated()) continue;
                if (holds || drug.treats().contains(injury) || drug.cures().contains(injury) || drug.seeks().contains(injury)
                        || drug.alsoTreats().contains(injury)) return true;
            }
        }
        return false;
    }

    /** The drug an item is, if any: by its own name before by a tag it is in. Server side; clients ask {@link DrugSync}. */
    public static @Nullable ResourceLocation idOf(Item item) {
        ResourceLocation id = byItem.get(item);
        if (id != null) return id;
        for (Map.Entry<ResourceLocation, ItemKind> e : byTag.entrySet()) if (e.getValue().is(item)) return e.getKey();
        return null;
    }

    public static Map<ResourceLocation, Drug> all() {
        return byId;
    }

    /** What a use of {@code drug} by {@code player} would go on, or why there is nothing to use it on. */
    public sealed interface Choice permits On, Nothing {}

    /**
     * Use it on {@code part} (null for a body or self drug); {@code takeOff}: the use takes the drug off that part instead;
     * {@code surgery}: it is a surgery kit operating on the part ({@link Surgery}), at {@code site} (on a surgery bed or off
     * one; {@link Surgery.Site#NONE} for no surgery).
     */
    public record On(@Nullable Part part, boolean takeOff, boolean surgery, Surgery.Site site) implements Choice {
        On(@Nullable Part part, boolean takeOff) {
            this(part, takeOff, false, Surgery.Site.NONE);
        }

        On(@Nullable Part part, boolean surgery, Surgery.Site site) {
            this(part, false, surgery, surgery ? site : Surgery.Site.NONE);
        }
    }

    /** Nothing to use it on; the reason is a line for the player. */
    public record Nothing(Component reason) implements Choice {}

    /**
     * Where a use goes. A body or self drug goes on the person. A part drug goes on the part that needs it most: the chest
     * for a lethal wound it stops; on someone lying on a surgery bed ({@code site}), a part a surgery kit operates on
     * ({@link Surgery}); one with a wound it treats, seeks or cures (in the order the data lists them, then the worse
     * wound, then the emptier part), and not already under the same drug; off a bed, after those, a part a surgery kit
     * operates on; without wounds to look for (a field kit), the emptiest part it can fill. A drug that stays on until
     * taken off (a tourniquet) comes off a part it is on when there is no other part for it, and goes back to the player;
     * it also comes off by itself, and goes back, once the wound it is there for is treated. {@link Surgery.Site#NONE}: a
     * plain use, which never operates.
     */
    public static Choice choose(Body body, ResourceLocation id, Drug drug, Surgery.Site site) {
        if (drug.target() != Drug.Target.PART) {
            Component why = whyNot(body, drug, Part.CHEST, site);
            return why == null ? new On(null, false) : new Nothing(why);
        }
        boolean looks = !drug.treats().isEmpty() || !drug.seeks().isEmpty() || !drug.cures().isEmpty();
        Part best = null;
        float bestScore = Float.NEGATIVE_INFINITY;
        for (Part part : Part.ALL) {
            if (on(body, id, part) || whyNot(body, drug, part, site) != null) continue;
            float score = PartRule.of(drug).stops(part, body.lethal(), body.stabilized()) ? Float.POSITIVE_INFINITY
                    : operates(body, drug, part, site) ? site == Surgery.Site.BED ? 100 + 1 - body.fraction(part)
                            : Math.max(woundScore(body, drug, part), FIELD_SURGERY)
                    : looks ? woundScore(body, drug, part) : healScore(body, drug, part);
            if (score > bestScore) {
                bestScore = score;
                best = part;
            }
        }
        if (best != null) return new On(best, operates(body, drug, best, site), site);
        if (drug.curve().indefinite()) {
            for (Part part : Part.ALL) if (on(body, id, part)) return new On(part, true);
        }
        return new Nothing(Component.translatable("apoc_medical.drug.nothing_to_treat"));
    }

    /** Off a surgery bed, where a part a surgery kit operates on and has no wound it looks for comes among the rest: last. */
    private static final float FIELD_SURGERY = -100;

    /**
     * Whether a use of {@code drug} can go on {@code part}, chosen by the player (the medical screen, #135): the rules
     * {@link #choose} picks a part by, for that part alone. A body or self drug goes on the person wherever it is put. A
     * drug that stays on until taken off (a tourniquet), put on the part it is on, comes off.
     */
    public static Choice chooseOn(Body body, ResourceLocation id, Drug drug, Part part, Surgery.Site site) {
        if (drug.target() == Drug.Target.PART && on(body, id, part)) {
            return drug.curve().indefinite() ? new On(part, true) : new Nothing(Component.translatable("apoc_medical.drug.already_on"));
        }
        Component why = whyNot(body, drug, part, site);
        if (why != null) return new Nothing(why);
        return drug.target() == Drug.Target.PART ? new On(part, operates(body, drug, part, site), site) : new On(null, false);
    }

    /** Why it cannot go there; a surgery kit's surgery counts only where the use may operate ({@code site}). */
    private static @Nullable Component whyNot(Body body, Drug drug, Part part, Surgery.Site site) {
        if (drug.has(Drug.EffectTypes.DETOX) && (!MedicalConfig.value(MedicalConfig.ADDICTION) || body.dependence().highest() == null))
            return Component.translatable("apoc_medical.drug.no_course");
        return PartRule.of(drug).whyNot(part, BodySync.part(body, part), body.lethal(), body.stabilized(),
                site != Surgery.Site.NONE && drug.item().any(Surgery::kit), site == Surgery.Site.BED);
    }

    /**
     * Whether a use of {@code drug} on {@code part} is surgery: a surgery kit, a use that may operate, and the part needing it
     * there; or a prosthetic, on a bed, where the limb is off.
     */
    private static boolean operates(Body body, Drug drug, @Nullable Part part, Surgery.Site site) {
        if (drug.has(Drug.EffectTypes.PROSTHETIC)) return site == Surgery.Site.BED && part != null && body.severed(part);
        return site != Surgery.Site.NONE && part != null && drug.item().any(Surgery::kit)
                && Surgery.needed(part, BodySync.part(body, part), body.lethal(), site == Surgery.Site.BED);
    }

    /** How much a part needs the drug: by which of its wounds it looks for (earlier first), then severity, then emptiness. */
    private static float woundScore(Body body, Drug drug, Part part) {
        float score = Float.NEGATIVE_INFINITY;
        int i = 0;
        for (Iterable<ResourceLocation> list : java.util.List.of(drug.treats(), drug.seeks(), drug.cures())) {
            for (ResourceLocation injury : list) {
                Wound wound = body.wound(part, injury);
                if (wound != null && !(wound.treated() && list == drug.treats())) {
                    score = Math.max(score, -i * 10f + wound.severity() + (1 - body.fraction(part)) * 0.1f);
                }
                i++;
            }
        }
        return score;
    }

    /** Healing kits prefer missing health, with a bonus when the part also has an untreated wound in {@code alsoTreats}. */
    private static float healScore(Body body, Drug drug, Part part) {
        float bonus = 0;
        for (ResourceLocation injury : drug.alsoTreats()) {
            Wound w = body.wound(part, injury);
            if (w != null && !w.treated()) bonus += 2f;
        }
        return -body.fraction(part) + bonus;
    }

    /** Whether the drug is at work on the part: not once only an aftermath is left of it, when it can go on afresh ({@link #administer}). */
    private static boolean on(Body body, ResourceLocation id, @Nullable Part part) {
        Drug drug = byId.get(id);
        for (Dose d : body.drugs()) if (d.same(id, part) && (drug == null || d.age() < drug.curve().length())) return true;
        return false;
    }

    /** What using a drug came to. */
    public enum Result {
        /** Nothing to use it on: the item is kept. */
        NOTHING,
        /** Used: the item is spent. */
        USED,
        /** A drug that stays on until taken off was taken off: the item is kept. */
        TAKEN_OFF
    }

    /*
     * What a use is (surgery or not, on a bed or off one, and for surgery on which part) is decided when it begins, from
     * {@link #choose} or {@link #chooseOn} with the patient on a bed or not, and kept: a plain use ends as a plain use
     * however the patient lies by then and whatever the part has come to ({@link #administer}), and a surgery ends as
     * that surgery on its part or not at all ({@link #operate}).
     */

    /**
     * {@code player} uses the drug {@code id} (the item's use has finished), a plain use: puts it to work on the part
     * chosen now, no surgery, or takes it off. A use in hand that began as surgery ends by {@link #operate} instead.
     */
    public static Result administer(ServerPlayer player, ResourceLocation id) {
        return finish(player, player, id, null, Surgery.Site.NONE, null);
    }

    /**
     * {@code user} uses the drug {@code id} on {@code patient}'s {@code part}, as chosen on the medical screen (#135), a
     * plain use, if it can go there now ({@link #chooseOn}, no surgery); a drug taken off goes back to the user.
     */
    public static Result administer(ServerPlayer user, LivingEntity patient, ResourceLocation id, Part part) {
        return finish(user, patient, id, part, Surgery.Site.NONE, null);
    }

    /**
     * {@code user} ends a surgery with the kit {@code id} on {@code patient}'s {@code part}, one that began as surgery at
     * {@code site}: only if the part still needs it there (someone else may have done it meanwhile), and for one begun on a
     * surgery bed only if the patient still lies on one. Otherwise nothing is done and nothing spent ({@link Result#NOTHING}).
     */
    public static Result operate(ServerPlayer user, LivingEntity patient, ResourceLocation id, Part part, Surgery.Site site) {
        return site == Surgery.Site.NONE ? Result.NOTHING : finish(user, patient, id, part, site, null);
    }

    /** Recheck the use once, choosing the part now for a plain use in hand. Only a use that goes ahead spends the item. */
    static Result finish(ServerPlayer user, LivingEntity patient, ResourceLocation id, @Nullable Part part, Surgery.Site site, @Nullable Runnable spend) {
        Drug drug = byId.get(id);
        if (drug == null || site == Surgery.Site.BED && !Lying.is(patient)) return Result.NOTHING;
        Body body = Reconciler.settle(patient);
        Choice choice = part == null ? choose(body, id, drug, site) : chooseOn(body, id, drug, part, site);
        if (site != Surgery.Site.NONE && !(choice instanceof On on && on.surgery())) return Result.NOTHING;
        if (choice instanceof Nothing nothing) user.displayClientMessage(nothing.reason(), true);
        return administer(user, patient, body, id, drug, choice, user.getAbilities().instabuild ? null : spend);
    }

    /**
     * The use goes on. The same drug again while it works refreshes the dose; once its main effect is over (only an
     * aftermath left, if that), the new dose replaces the old one and works afresh, what it does at full strength too. A
     * surgery operates on the part as well ({@link Surgery#operate}). Seeing to a real hurt is practice for {@code user}, a
     * player or not (lib 1.55.0 {@link Skills}): a surgery at surgery, any other at dressing.
     */
    private static Result administer(LivingEntity user, LivingEntity patient, Body body, ResourceLocation id, Drug drug, Choice choice, @Nullable Runnable spend) {
        if (!(choice instanceof On on) || Radiation.needsBed(patient, drug)) return Result.NOTHING;
        if (user == patient && drug.playerOnly() && (Downed.out(user) || body.held()
                || body.downed() && !drug.item().any(item -> item.builtInRegistryHolder().is(ApocTags.Items.USABLE_WHILE_DOWNED)))) return Result.NOTHING;
        if (on.takeOff()) {
            if (!(user instanceof ServerPlayer)) return Result.NOTHING;
            body.drugs().removeIf(d -> d.same(id, on.part()));
            giveBack(user, drug);
            return Result.TAKEN_OFF;
        }
        // Damage can kill the user and empty the inventory before this call returns.
        if (spend != null) spend.run();
        boolean operates = on.surgery();
        if (operates) Skills.get().did(user, Skills.SURGERY, 1);
        else if (hurt(body, drug, on.part())) Skills.get().did(user, Skills.DRESSING, 1);
        if (Subsystem.OVERDOSE.on()) {
            float load = drug.load();
            for (Interaction rule : Interaction.rules) if (rule.load() != 1 && rule.applies(body, drug)) load *= rule.load();
            body.setDrugLoad(body.drugLoad() + load);
        }
        if (patient instanceof ServerPlayer p && (!drug.classes().isEmpty() || drug.addiction().isPresent())) {
            if (MedicalConfig.value(MedicalConfig.ADDICTION)) {
                for (String kind : drug.classes()) body.dependence().take(kind, 0);
                drug.addiction().ifPresent(a -> body.dependence().take(a.kind(), a.amount()));
            }
            if (!drug.sideEffects().isEmpty()) Miasma.sample(body, Miasma.air(p));
        }
        Dose existing = null;
        for (Dose d : body.drugs()) if (d.same(id, on.part())) existing = d;
        if (existing != null && !drug.curve().indefinite() && existing.age() >= drug.curve().length()) {
            body.drugs().remove(existing);
            existing = null;
        }
        if (existing != null) {
            if (existing.age() > drug.curve().full()) existing.setAge(drug.curve().full());
            existing.setAftermathStarted(false);
            if (drug.has(Drug.EffectTypes.GET_UP)) {
                existing.setTreated(false);
                work(patient, body, existing);
            }
        } else {
            // Only a new dose gets a first tick. The others keep their own clocks.
            Dose dose = new Dose(id, on.part());
            body.drugs().add(dose);
            work(patient, body, dose);
        }
        if (operates && !patient.isDeadOrDying()) Surgery.operate(user, patient, on.part(), on.site(), drug);
        return Result.USED;
    }

    /**
     * Whether there is a real hurt on {@code part} (null: anywhere) that {@code drug} sees to: a wound it treats or takes off,
     * health missing that it gives back, a lethal wound it stops. Not one it only holds back until it is taken off again (a
     * tourniquet).
     */
    private static boolean hurt(Body body, Drug drug, @Nullable Part part) {
        if (drug.curve().indefinite()) return false;
        if (level(body, drug, Drug.EffectTypes.STABILIZE) > 0 && body.lethal() && !body.stabilized()) return true;
        for (Part p : Part.ALL) {
            if (part != null && p != part) continue;
            if (drug.has(Drug.EffectTypes.HEAL) && body.hp(p) < body.max(p)) return true;
            for (Map.Entry<ResourceLocation, Wound> e : body.wounds(p).entrySet()) {
                if (drug.cures().contains(e.getKey()) || !e.getValue().treated() && (drug.treats().contains(e.getKey()) || drug.alsoTreats().contains(e.getKey()))) return true;
            }
        }
        return false;
    }

    /** Every player and non-player with a body, every server tick: doses work and age, the load metabolises, an overdose shows. */
    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        for (LivingEntity player : Bodies.all(event.getServer())) {
            Body body = Bodies.peek(player);
            if (body == null || player.isDeadOrDying()) continue;
            if (!body.dependence().all().isEmpty()) {
                if (MedicalConfig.value(MedicalConfig.ADDICTION)) body.dependence().advance(1, kind -> working(body, kind));
                else body.dependence().clear();
            }
            if (!body.drugs().isEmpty()) {
                for (Dose d : body.drugs()) d.tick();
                work(player, body);
            }
            if (!Subsystem.OVERDOSE.on()) body.setDrugLoad(0);
            if (body.drugLoad() > 0) {
                metabolise(body, 1);
                Overdose.tick(player, body);
            }
        }
    }

    /**
     * Each dose at its strength now: wounds treated once it reaches full strength (at once for an instant drug); healing
     * and draining for this tick; doses whose curve has ended taken off.
     */
    public static void work(LivingEntity player, Body body) {
        work(player, body, null);
    }

    private static void work(LivingEntity player, Body body, @Nullable Dose justTaken) {
        boolean changed = false;
        List<Drain> drains = new java.util.ArrayList<>(), hurts = new java.util.ArrayList<>();
        for (Iterator<Dose> it = body.drugs().iterator(); it.hasNext(); ) {
            Dose dose = it.next();
            if (justTaken != null && dose != justTaken) continue;
            Drug drug = byId.get(dose.drug());
            if (drug == null) {
                it.remove();
                continue;
            }
            if (!dose.treated() && dose.age() >= drug.curve().full()) {
                dose.setTreated(true);
                if (body.downed() && !body.held() && level(body, drug, Drug.EffectTypes.GET_UP) > 0) Downed.revive(player, null);
                boolean bled = dose.part() != null && body.wound(dose.part(), Injuries.HEMORRHAGE) != null;
                changed |= treat(player, body, drug, dose.part());
                if (bled && drug.has(Drug.EffectTypes.CAUTERIZE) && body.wound(dose.part(), Injuries.HEMORRHAGE) == null) {
                    seared(body, dose.part(), level(body, drug, Drug.EffectTypes.CAUTERIZE));
                }
                if (!drug.cures().isEmpty() && player instanceof ServerPlayer p) Milestones.grant(p, Firsts.SURGERY);
                boolean infected = body.infected();
                boolean chest = dose.part() == null || dose.part() == Part.CHEST;
                if (level(body, drug, Drug.EffectTypes.STABILIZE) > 0 && body.lethal() && chest) body.setStabilized(true);
                if (level(body, drug, Drug.EffectTypes.CLEAN_INFECTION) > 0) Infection.clean(body);
                if (level(body, drug, Drug.EffectTypes.SUPPRESS_INFECTION) > 0) Infection.suppress(body);
                if (level(body, drug, Drug.EffectTypes.CURE_INFECTION) > 0) Infection.cure(body);
                float purged = level(body, drug, Drug.EffectTypes.PURGE_RADIATION) + level(body, drug, Drug.EffectTypes.DRIP);
                if (purged > 0) Radiation.purge(body, purged);
                float miasma = level(body, drug, Drug.EffectTypes.PURGE_MIASMA);
                if (miasma > 0) Miasma.purge(body, miasma);
                float purge = level(body, drug, Drug.EffectTypes.PURGE_LOAD);
                if (purge > 0) body.setDrugLoad(body.drugLoad() - purge);
                float course = level(body, drug, Drug.EffectTypes.DETOX);
                if (course > 0) body.dependence().detox(course);
                float food = level(body, drug, Drug.EffectTypes.STARVE);
                if (food > 0 && player instanceof Player p) {
                    p.getFoodData().setFoodLevel(Math.min(p.getFoodData().getFoodLevel(), Math.round(food)));
                    p.getFoodData().setSaturation(0);
                }
                float faint = level(body, drug, Drug.EffectTypes.FAINT);
                if (faint > 0) Downed.faint(player, body, Math.round(faint));
                drug.illnesses().forEach((illness, stage) -> Illnesses.cure(body, illness, stage));
                costs(player, body, dose, drug, hurts);
                if (infected && !body.infected() && !body.carrier() && player instanceof ServerPlayer p) Milestones.grant(p, Firsts.CURE);
            }
            int curveEnd = drug.curve().length();
            if (!drug.curve().indefinite() && dose.age() >= curveEnd + drug.aftermathTicks()) {
                it.remove();
                continue;
            }
            if (!drug.curve().indefinite() && dose.age() >= curveEnd) {
                if (!dose.aftermathStarted()) {
                    dose.setAftermathStarted(true);
                    for (Drug.Aftermath a : drug.aftermath()) {
                        if (a.type().equals(Drug.EffectTypes.FAINT)) Downed.faint(player, body, Math.round(a.level()));
                        else if (a.type().equals(Drug.EffectTypes.PURGE_RADIATION)) Radiation.purge(body, a.level());
                        else if (a.type().equals(Drug.EffectTypes.HURT)) hurts.add(new Drain(a.part().orElse(dose.part()), a.level()));
                        else if (a.type().equals(Drug.EffectTypes.REOPEN)) reopen(body, hurts, a.level());
                    }
                }
                int afterAge = dose.age() - curveEnd;
                for (Drug.Aftermath a : drug.aftermath()) {
                    if (afterAge >= a.ticks() || a.perSecond() <= 0) continue;
                    float amount = a.perSecond() / 20f;
                    if (a.type().equals(Drug.EffectTypes.HEAL)) {
                        changed |= dose.part() != null && Subsystem.PARTS.on() ? body.treat(dose.part(), amount, false) > 0 : healBody(body, amount, false);
                    } else if (a.type().equals(Drug.EffectTypes.DRAIN) && dose.part() != null && !body.downed()) {
                        drains.add(new Drain(dose.part(), amount));
                    }
                }
                continue;
            }
            float strength = drug.curve().strength(dose.age());
            if (drug.curve().indefinite() && dose.part() != null && !needed(body, drug, dose.part())) {
                // A drug that stays on until taken off (a tourniquet) comes off once the wound it is there for is
                // treated, and goes back to the player (a non-player drops it).
                it.remove();
                giveBack(player, drug);
                continue;
            }
            if (strength <= 0) continue;
            for (Drug.Effect e : drug.allEffects()) {
                if (e.perSecond() <= 0) continue;
                float amount = e.perSecond() * strength * factor(body, drug, e) / 20;
                if (e.type().equals(Drug.EffectTypes.HEAL)) {
                    changed |= dose.part() != null && Subsystem.PARTS.on() ? body.treat(dose.part(), amount, e.pastCap()) > 0 : healBody(body, amount, e.pastCap());
                } else if (e.type().equals(Drug.EffectTypes.DRAIN) && dose.part() != null && !body.downed()) {
                    drains.add(new Drain(dose.part(), amount));
                }
            }
        }
        if (changed && !player.isDeadOrDying() && !body.dead()) Bodies.apply(player, body);
        if (player instanceof Player p && p.getAbilities().invulnerable) return;
        // Draining goes through the damage pipeline as bleeding, so an emptied chest downs and an emptied head kills.
        for (Drain d : drains) {
            if (player.isDeadOrDying() || body.dead() || body.downed()) break;
            DamagePipeline.hurtDirectly(player, body, source(player, Conditions.BLEEDING), HitLocation.only(d.part()), d.amount());
        }
        for (Drain d : hurts) {
            if (player.isDeadOrDying() || body.dead()) break;
            DamagePipeline.hurtDirectly(player, body, source(player, ROUGH_TREATMENT), d.part() == null ? HitLocation.WHOLE_BODY : HitLocation.only(d.part()), d.amount());
        }
    }

    /** Only wounds still open when the lock wears off count. Check heavy ones before upgrading light ones. */
    private static void reopen(Body body, List<Drain> hurts, float damage) {
        if (!Subsystem.BLEEDING.on()) return;
        for (Part part : Part.ALL) {
            Wound heavy = body.wound(part, Injuries.HEAVY_BLEED);
            if (heavy != null && !heavy.treated()) hurts.add(new Drain(part, damage));
            Wound light = body.wound(part, Injuries.LIGHT_BLEED);
            if (light == null || light.treated()) continue;
            body.removeWound(part, Injuries.LIGHT_BLEED);
            body.addWound(part, Injuries.HEAVY_BLEED, light.severity());
        }
    }

    /** Health to come off a part, or the whole body for null. */
    private record Drain(@Nullable Part part, float amount) {}

    /**
     * What a drug costs once, as it reaches full strength (the lead, 2026-12-26: desperate measures): health, booked as
     * damage after the doses ({@code hurts}), a wound left, an illness caught, the cold, a noise.
     */
    private static void costs(LivingEntity patient, Body body, Dose dose, Drug drug, List<Drain> hurts) {
        Part part = dose.part();
        for (Drug.Effect e : drug.allEffects()) {
            float factor = factor(body, drug, e);
            if (factor <= 0) continue;
            float power = e.level() * factor;
            ResourceLocation type = e.type(), which = e.id().orElse(null);
            if (type.equals(Drug.EffectTypes.HURT)) {
                hurts.add(new Drain(e.part().orElse(part), power));
            } else if (type.equals(Drug.EffectTypes.WOUND)) {
                if (part != null && Injuries.on(which)) body.addWound(part, which, power);
            } else if (type.equals(Drug.EffectTypes.CATCH_ILLNESS)) {
                if (patient instanceof ServerPlayer p) Catching.maybe(p, body, which, e.chance() * factor);
            } else if (type.equals(Drug.EffectTypes.CHILL)) {
                if (patient instanceof ServerPlayer p) Temperature.chill(p, body, power);
            } else if (type.equals(Drug.EffectTypes.NOISE) && patient.level() instanceof ServerLevel level) {
                SoundEvent sound = which == null ? null : BuiltInRegistries.SOUND_EVENT.get(which);
                // As far as the noise carries: a sound is heard 16 blocks off for each 1 of volume.
                if (sound != null) level.playSound(null, patient.getX(), patient.getY(), patient.getZ(), sound, patient.getSoundSource(), Math.max(1, power / 16), 1);
                NoiseEvent.post(level, patient.position(), power, dose.drug(), patient);
            }
        }
    }

    /** Whether a drug that stays on is still needed on a part: one of the wounds it treats or seeks is there, untreated. */
    private static boolean needed(Body body, Drug drug, Part part) {
        if (drug.treats().isEmpty() && drug.seeks().isEmpty()) return true;
        for (Iterable<ResourceLocation> list : java.util.List.of(drug.treats(), drug.seeks())) {
            for (ResourceLocation injury : list) {
                Wound wound = body.wound(part, injury);
                if (wound != null && !wound.treated()) return true;
            }
        }
        return false;
    }

    /** Hands a drug that came off back to the player (dropped at their feet if there is no room; a non-player drops it). */
    private static void giveBack(LivingEntity player, Drug drug) {
        ItemStack back = drug.item().only().map(ItemStack::new).orElse(ItemStack.EMPTY);
        if (!(player instanceof Player p)) player.spawnAtLocation(back);
        else if (!p.getInventory().add(back)) p.drop(back, false);
    }

    /** Takes off the wounds the drug cures and treats those it treats, on the part (or everywhere, for a body drug); whether any changed. */
    private static boolean treat(LivingEntity patient, Body body, Drug drug, @Nullable Part part) {
        boolean changed = false;
        for (Part p : Part.ALL) {
            if (part != null && p != part) continue;
            for (ResourceLocation injury : drug.cures()) {
                if (!body.removeWound(p, injury)) continue;
                Firsts.treated(patient, injury);
                changed = true;
            }
            for (ResourceLocation injury : drug.alsoTreats()) {
                Wound wound = body.wound(p, injury);
                if (wound == null || wound.treated()) continue;
                Injury def = Injuries.get(injury);
                if (def != null && def.treated().isPresent()) wound.setTreated(true);
                else body.removeWound(p, injury);
                Firsts.treated(patient, injury);
                changed = true;
            }
            for (ResourceLocation injury : drug.treats()) {
                Wound wound = body.wound(p, injury);
                if (wound == null || wound.treated()) continue;
                Injury def = Injuries.get(injury);
                if (def != null && def.treated().isPresent()) wound.setTreated(true);
                else body.removeWound(p, injury);
                Firsts.treated(patient, injury);
                changed = true;
                // One wound per part drug: a bandage stops one bleed.
                if (part != null) return true;
            }
        }
        return changed;
    }

    /** What searing a stump shut leaves on it: a burn, and {@code pain} besides (decision 42). */
    private static void seared(Body body, Part part, float pain) {
        if (Injuries.on(Injuries.BURN)) body.addWound(part, Injuries.BURN, 1);
        Injury ache = Injuries.get(Injuries.STUMP_PAIN);
        if (ache != null && ache.effects().pain() > 0 && pain > 0) body.addWound(part, Injuries.STUMP_PAIN, pain / ache.effects().pain());
    }

    private static boolean healBody(Body body, float amount, boolean pastCap) {
        if (!pastCap || !Subsystem.PARTS.on()) {
            float before = body.total();
            body.heal(amount);
            return body.total() != before;
        }
        boolean changed = false;
        for (Part p : Part.ALL) changed |= body.treat(p, amount * p.baseMax() / Part.BASE_TOTAL, true) > 0;
        return changed;
    }

    /** {@code ticks} of metabolism: the load halves every {@code loadHalfLifeSeconds}. */
    public static void metabolise(Body body, int ticks) {
        double halfLife = 20.0 * MedicalConfig.value(MedicalConfig.LOAD_HALF_LIFE);
        body.setDrugLoad((float) (body.drugLoad() * Math.pow(0.5, ticks / halfLife)));
        if (body.drugLoad() < 1e-3f) body.setDrugLoad(0);
    }

    /** A delay and an aftermath are both time without a working dose. */
    public static boolean working(Body body, String kind) {
        for (Dose dose : body.drugs()) {
            Drug drug = get(dose.drug());
            if (drug != null && drug.classes().contains(kind) && drug.curve().strength(dose.age()) > 0) return true;
        }
        return false;
    }

    private static float factor(Body body, Drug drug, Drug.Effect effect) {
        if (drug.classes().isEmpty()) return 1;
        boolean side = false;
        for (Drug.Effect e : drug.sideEffects()) if (e == effect) side = true;
        float factor = side || !MedicalConfig.value(MedicalConfig.ADDICTION) ? 1 : body.dependence().strength(drug.classes());
        for (Interaction rule : Interaction.rules) {
            float times = side ? rule.miasma() : rule.effect();
            if (times != 1 && rule.applies(body, drug)) factor *= times;
        }
        return factor;
    }

    /** At full strength, including one-off effects. Aftermath never goes through this calculation. */
    public static float level(Body body, Drug drug, ResourceLocation type) {
        float sum = 0;
        for (Drug.Effect e : drug.effects()) if (e.type().equals(type)) sum += e.level() * factor(body, drug, e);
        for (Drug.Effect e : drug.sideEffects()) if (e.type().equals(type)) sum += e.level() * factor(body, drug, e);
        return sum;
    }

    /** The sum of one effect's level over the doses working now (for a part: those on it and those on the whole body). */
    public static float level(Body body, ResourceLocation type, @Nullable Part part) {
        float sum = 0;
        for (Dose dose : body.drugs()) {
            if (part != null && dose.part() != null && dose.part() != part) continue;
            Drug drug = byId.get(dose.drug());
            if (drug == null) continue;
            if (!drug.curve().indefinite() && dose.age() >= drug.curve().length()) {
                int afterAge = dose.age() - drug.curve().length();
                for (Drug.Aftermath a : drug.aftermath()) {
                    if (a.type().equals(type) && afterAge < a.ticks()) sum += a.level();
                }
                continue;
            }
            float strength = drug.curve().strength(dose.age());
            if (strength <= 0) continue;
            sum += level(body, drug, type) * strength;
        }
        return sum;
    }

    public static boolean active(Body body, ResourceLocation type) {
        return level(body, type, null) >= 0.5f;
    }

    public static boolean exhausted(Body body) {
        return active(body, Drug.EffectTypes.EXHAUSTED) && !active(body, Drug.EffectTypes.STIMULATE);
    }

    /** What share of a part's bleeding still flows under the drugs on it: 1 with none, 0 with a tourniquet. */
    public static float bleedFactor(Body body, Part part) {
        return Math.max(0, 1 - level(body, Drug.EffectTypes.STOP_BLEEDING, part));
    }

    /** Only a whole-body hemostatic reaches a stump. */
    public static float wholeBleedFactor(Body body) {
        float held = 0;
        for (Dose d : body.drugs()) {
            Drug drug = get(d.drug());
            if (d.part() == null && drug != null) held += level(body, drug, Drug.EffectTypes.STOP_BLEEDING) * drug.curve().strength(d.age());
        }
        return Math.max(0, 1 - held);
    }

    /** The pain the drugs take away. */
    public static float painRelief(Body body) {
        return level(body, Drug.EffectTypes.SUPPRESS_PAIN, null);
    }

    /** The pain the drugs give. */
    public static float pain(Body body) {
        return level(body, Drug.EffectTypes.PAIN, null);
    }

    /**
     * How long an item that takes {@code ticks} takes {@code user} on {@code patient}: longer for one who is down, less on a
     * surgery bed, and less the more {@code user} has dressed (lib 1.55.0 {@link Skills}). Either side.
     */
    public static int useTicks(int ticks, LivingEntity user, LivingEntity patient) {
        double times = (Downed.is(user) ? MedicalConfig.value(MedicalConfig.DOWNED_USE_FACTOR) : 1) * Lying.pace(patient)
                * Skills.get().times(user, Skills.DRESSING, Skills.USE_TIME);
        return times == 1 ? ticks : Math.max(1, (int) Math.round(ticks * times));
    }

    static DamageSource source(LivingEntity player, ResourceKey<DamageType> type) {
        return new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type));
    }

    /** Whether {@code stack} is a drug the server knows. */
    public static boolean isDrug(ItemStack stack) {
        return idOf(stack.getItem()) != null;
    }

}
