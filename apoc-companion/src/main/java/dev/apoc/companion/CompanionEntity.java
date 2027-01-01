package dev.apoc.companion;

import dev.apoc.companion.body.Body;
import dev.apoc.companion.body.BoatGoal;
import dev.apoc.companion.body.FireGoal;
import dev.apoc.companion.body.JobGoal;
import dev.apoc.companion.body.ReflexGoal;
import dev.apoc.companion.brain.FireControl;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.brain.Weapons;
import dev.apoc.companion.character.Persona;
import dev.apoc.companion.character.Personas;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.shop.GuardGoal;
import dev.apoc.companion.shop.HelpUpGoal;
import dev.apoc.companion.shop.TreatSelfGoal;
import dev.apoc.companion.speech.Speech;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.SquadView;
import dev.apoc.mobs.ai.boat.DeckNavigation;
import dev.apoc.mobs.ai.boat.Decks;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.network.chat.Component;
import javax.annotation.Nullable;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The companion. The trader keeps shop at her stall ({@link #openShop}). A recruited companion
 * ({@link Recruiting}) belongs to one player ({@link OwnableEntity}), one of his squad: its brain gives her a job ({@link SquadBrains}) and her
 * body does it ({@link Body}): her place as they follow him, his orders, someone to help up. She fires as his rule of
 * engagement lets her ({@link FireControl}), reflexes first ({@link ReflexGoal}), and treats herself, all from what she
 * carries ({@link Carried}). Who she is, her character, is data ({@link Persona}); what she says shows as subtitles to
 * her squad ({@link Speech}). Her owner using her (not sneaking) opens her equipment screen, and she waves; others get a
 * greeting; at her stall, anyone gets her screen to take her on. She wears what a player wears in the same slots:
 * vanilla's armour and hands, and apoc-gear's eyes, face, rig and backpack (its attachment, on her as on a player).
 * Which clothes she has on under it all, her outfit, is a setting of hers.
 */
public class CompanionEntity extends PathfinderMob implements OwnableEntity {
    /** What her client side plays when she greets someone. */
    public static final byte GREET = 101;

    private static final EntityDataAccessor<Integer> OUTFIT = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    /** Which character she is, her id as text: her clients draw her model by it ({@link Outfit#model(ResourceLocation)}). */
    private static final EntityDataAccessor<String> CHARACTER = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
    /** What she is doing that her clips show ({@link Doing}); a count of rounds fired; the last reload (a count, ticks, dry). */
    private static final EntityDataAccessor<Integer> STANCE = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> GUN = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LEAN = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SHOTS = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> RELOADS = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> RELOAD_TICKS = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> RELOAD_DRY = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    /** The last one-off action of her whole body (a clip's name), how long it takes (ticks), and a count, to play it again. */
    private static final EntityDataAccessor<String> ACTION = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> ACTION_TICKS = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTIONS = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    /** She keeps shop: standing still, she waits behind her counter. */
    private static final EntityDataAccessor<Boolean> SHOP = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    /** Who she is a companion of, if anyone. */
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    /**
     * Lying limp, a ragdoll on her clients (the companion spec, section 12): out cold (apoc-medical's word, kept here as
     * it changes) and waiting to be rescued, or for her revival fee in the infirmary (待救, {@code rescue.Rescues}: her
     * plight, kept here as it changes). The last hit: the way it pushed her, as long as it was hard (its damage), and a
     * count, so each is told once. Public for the GameTests' look at her synced data.
     */
    public static final EntityDataAccessor<Boolean> OUT_COLD = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<Boolean> AWAITING_RESCUE = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<org.joml.Vector3f> LAST_HIT = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.VECTOR3);
    public static final EntityDataAccessor<Integer> HITS = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    /** Her face ({@link dev.apoc.companion.face.Face}, chosen by her {@link #mood}), and whether she is saying a line. */
    public static final EntityDataAccessor<Integer> FACE = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SATIETY = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<ItemStack> MEAL = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Long> REACTION = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.LONG);
    public long reaction() { return entityData.get(REACTION); }
    public void setReaction(long stamp) { entityData.set(REACTION, stamp); }

    private static final EntityDataAccessor<Byte> TOGETHER = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BYTE);
    private final dev.apoc.companion.bond.Together together = new dev.apoc.companion.bond.Together(this);

    public dev.apoc.companion.bond.Together together() { return together; }
    public dev.apoc.companion.bond.Together.Pose togetherPose() {
        return Doing.of(dev.apoc.companion.bond.Together.Pose.class, entityData.get(TOGETHER));
    }

    public void setTogether(dev.apoc.companion.bond.Together.Pose pose) {
        entityData.set(TOGETHER, (byte) pose.ordinal());
    }

    private static final EntityDataAccessor<Boolean> RELAXED = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    private final dev.apoc.companion.bond.BondAI rapport = new dev.apoc.companion.bond.BondAI(this);
    private final dev.apoc.companion.body.Meals meals = new dev.apoc.companion.body.Meals(this);

    public int satiety() { return entityData.get(SATIETY); }
    public void setSatiety(int amount) { entityData.set(SATIETY, Math.clamp(amount, 0, 100)); }
    public dev.apoc.companion.bond.BondAI rapport() { return rapport; }

    public dev.apoc.companion.body.Meals meals() { return meals; }
    public ItemStack meal() { return entityData.get(MEAL); }
    public void showMeal(ItemStack prop) { entityData.set(MEAL, prop); }
    // Pose 1..4 = bedside phase, bit 3 = active visit, bit 4 = response to a nearby marker.
    private static final EntityDataAccessor<Integer> CARE = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    public int bedside() { return entityData.get(CARE); }
    public void bedside(int pose) {
        if (bedside() == pose) return;
        entityData.set(CARE, pose);
        updateFace();
    }

    public boolean relaxed() { return entityData.get(RELAXED); }
    public void setRelaxed(boolean value) { entityData.set(RELAXED, value); }

    public void enjoyedMeal() {
        mood.cue(dev.apoc.companion.face.Face.CONTENT, 65, level().getGameTime());
    }

    private static final EntityDataAccessor<Boolean> TALKING = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);

    // --- keeping shop (design doc: the trader; the lead, 2026-12-18)

    /** How far from her shop she keeps (blocks); how far she sees what comes at her (blocks). */
    public static final int SHOP_REACH = 6;
    public static final double GUARD_RANGE = 24;
    /** How long she holds being hurt against someone (ticks); how long after the last threat she counts as calm (ticks). */
    static final int GRUDGE = 1200, CALM = 60;
    /** Who comes within this of her (blocks), and not greeted in a minute, she calls out to. */
    static final double GREET_NEAR = 5;
    static final int GREET_AGAIN = 1200;

    /**
     * The scoreboard tag she bears while she keeps shop: apoc-ark's stall (千両屋 in the landing area) takes along, when it
     * moves, only who bears it, so once she leaves her shop (a player takes her on) she stays.
     */
    public static final String KEEPS_SHOP = "apoc.keeps_shop";

    /** Where her shop is; null while she keeps none. */
    private @Nullable net.minecraft.core.BlockPos shop;
    /**
     * She opens shop where she is put, the first time she ticks: {@code open_shop} in her data, as the stall's marker
     * gives it (its template knows where she stands, not where that is in the world).
     */
    private boolean openShopHere;
    /** Who has hurt her or her owner, until when (game time) she holds it against them; when she last had something to shoot at. */
    private final java.util.Map<UUID, Long> grudges = new java.util.HashMap<>();
    private long lastThreat = Long.MIN_VALUE / 2;
    private final java.util.Map<UUID, Long> calledOut = new java.util.HashMap<>();
    /** What she carries to treat herself with, keeping shop. */
    private final java.util.List<ItemStack> supplies = new java.util.ArrayList<>();
    /** When her owner was last hurt by someone, as he counts it (his tick), so each time is seen once. */
    private int ownerHurtAt = Integer.MIN_VALUE;
    /** The event she last spoke to ({@link Lines}), and what she has said ({@link Speech}). */
    private String lastLine = "";
    private final Speech.Voice voice = new Speech.Voice();
    /** Which face she wears, and until when she is saying her line (game time). */
    private final dev.apoc.companion.face.Mood mood = new dev.apoc.companion.face.Mood();
    private long talkingUntil;
    /** Whether she has said she is out of rounds since she last had any. */
    private boolean saidDry;
    /** Which character she is ({@link Personas}), as {@link #CHARACTER} has it. */
    private net.minecraft.resources.ResourceLocation character = Persona.SENRYOU;
    /**
     * Whether she stands waiting for a captain to take her on (design doc: companions, 入队; the lead, 2026-12-20): one of
     * the characters who join when asked, standing aboard the ark ({@link dev.apoc.companion.recruit.Candidates}).
     */
    private boolean candidate;
    /** Her body at her job; whom she aims at this tick (worked out once a tick), and when. */
    private final Body body = new Body(this);
    private final PathNavigation land = navigation;
    private @Nullable DeckNavigation deck;
    private @Nullable Entity aboard;
    private final Cargo cargo = new Cargo();
    public Cargo cargo() { return cargo; }
    private @Nullable LivingEntity aimedAt;
    private long aimedTick = Long.MIN_VALUE;
    /** Her weapon's class, and the tick it was read on. */
    private WeaponClass weapon = WeaponClass.NONE;
    private long weaponTick = Long.MIN_VALUE;
    /** Who last hurt her, and when (game time). */
    private @Nullable LivingEntity hitBy;
    private long hitAt = Long.MIN_VALUE / 2;
    /** How many hits that hard ({@link dev.apoc.companion.brain.Jams#HIT_HARD}) she has taken: one cuts her clearing a jam short. */
    private int hardHits;
    /**
     * What she knows of her enemies by her own senses (apoc-mobs' {@link dev.apoc.mobs.npc.Awareness}, in her profile:
     * {@link dev.apoc.companion.brain.CombatProfile}): noticing over time, her field of view, hearing, where each was last
     * seen; and rounds coming close (suppression). Her squad brain reads it.
     */
    private final dev.apoc.mobs.npc.Awareness awareness = new dev.apoc.mobs.npc.Awareness(this);

    public CompanionEntity(EntityType<? extends CompanionEntity> type, Level level) {
        super(type, level);
        moveControl = new dev.apoc.companion.body.Footwork(this);
        setPersistenceRequired();
        for (EquipmentSlot slot : EquipmentSlot.values()) setDropChance(slot, 0);
        // Wooden doors she opens, as villagers do (the squad AI plan, 九).
        if (getNavigation() instanceof GroundPathNavigation ground) ground.setCanOpenDoors(true);
        awareness.onNotice(e -> SquadBrains.noticed(this, e));
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.ATTACK_DAMAGE, 1)
                .add(Attributes.ATTACK_SPEED, 4)
                .add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                // How far her ways reach: across a field to where she is sent (vanilla's villagers' reach).
                .add(Attributes.FOLLOW_RANGE, 48);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OUTFIT, Outfit.FIELD.ordinal());
        builder.define(CHARACTER, Persona.SENRYOU.toString());
        builder.define(STANCE, 0);
        builder.define(GUN, 0);
        builder.define(LEAN, 0);
        builder.define(SHOTS, 0);
        builder.define(RELOADS, 0);
        builder.define(RELOAD_TICKS, 0);
        builder.define(RELOAD_DRY, false);
        builder.define(ACTION, "");
        builder.define(ACTION_TICKS, 0);
        builder.define(ACTIONS, 0);
        builder.define(SHOP, false);
        builder.define(OWNER, Optional.empty());
        builder.define(OUT_COLD, false);
        builder.define(AWAITING_RESCUE, false);
        builder.define(LAST_HIT, new org.joml.Vector3f());
        builder.define(HITS, 0);
        builder.define(FACE, 0);
        builder.define(TALKING, false);
        builder.define(SATIETY, 70);
        builder.define(MEAL, ItemStack.EMPTY);
        builder.define(RELAXED, false);
        builder.define(REACTION, 0L);
        builder.define(TOGETHER, (byte) 0);
        builder.define(CARE, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(0, new BoatGoal(this));
        // Keeping shop: what comes at her first, then a player down, then herself; back to her shop when she has strayed.
        // A companion (each goal says which it is for): her reflexes; a job that will not wait (an order to be somewhere,
        // someone to help up, far behind, in an aiming player's way); firing as the rule lets her; herself; her job.
        goalSelector.addGoal(1, new ReflexGoal(this));
        goalSelector.addGoal(1, new GuardGoal(this));
        goalSelector.addGoal(2, new HelpUpGoal(this));
        goalSelector.addGoal(2, new JobGoal(this, true));
        goalSelector.addGoal(2, new dev.apoc.companion.body.FightGoal(this));
        goalSelector.addGoal(3, new FireGoal(this));
        goalSelector.addGoal(4, new TreatSelfGoal(this));
        // Up from her place in the ferry when she is to be out of it; into it after her player.
        goalSelector.addGoal(0, new dev.apoc.companion.body.BoardGoal.GettingUp(this));
        goalSelector.addGoal(4, new dev.apoc.companion.body.BoardGoal(this));
        goalSelector.addGoal(5, new JobGoal(this, false));
        goalSelector.addGoal(5, new dev.apoc.companion.rescue.WaitGoal(this));
        goalSelector.addGoal(6, new OpenDoorGoal(this, true));
        goalSelector.addGoal(7, new MoveTowardsRestrictionGoal(this, 1.0));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    /**
     * She keeps shop at {@code at} from now on, as 千两: in her trader's clothes, with her apron's lining on (chest and
     * belly, none for her head), her gun (loaded: she restocks) and her supplies, and keeps near it.
     */
    public void openShop(net.minecraft.core.BlockPos at) {
        shop = at.immutable();
        restrictTo(shop, SHOP_REACH);
        setOutfit(Outfit.SHOP);
        setKeepsShop(true);
        setCustomName(Component.translatable("apoc_companion.senryou"));
        setItemSlot(EquipmentSlot.CHEST, new ItemStack(ApocCompanion.SHOP_LINING.get()));
        if (getMainHandItem().isEmpty()) {
            setItemSlot(EquipmentSlot.MAINHAND, dev.apoc.companion.shop.ShopGear.gun());
            Firearm gun = firearm();
            if (gun != null) gun.load(this);
        }
        supplies.clear();
        supplies.addAll(dev.apoc.companion.shop.ShopGear.supplies());
    }

    /** She keeps shop no more (a player has taken her on): no shop to keep to, no supplies of its own, not the stall's. */
    public void leaveShop() {
        shop = null;
        clearRestriction();
        setKeepsShop(false);
        supplies.clear();
    }

    /** Where her shop is, else {@code or}. */
    public net.minecraft.core.BlockPos shopOr(net.minecraft.core.BlockPos or) {
        return shop != null ? shop : or;
    }

    /** Whether she is to open shop where she is the first time she ticks (put there by the stall's marker). */
    public boolean opensShopHere() {
        return openShopHere;
    }

    public java.util.List<ItemStack> supplies() {
        return supplies;
    }

    // --- her owner

    @Override
    public @Nullable UUID getOwnerUUID() {
        return entityData.get(OWNER).orElse(null);
    }

    /** She is {@code owner}'s companion from now on; nobody's for null. Only this: {@link Recruiting#join} does the rest. */
    public void setOwnerUUID(@Nullable UUID owner) {
        entityData.set(OWNER, Optional.ofNullable(owner));
    }

    /** How to work the gun in her main hand; null for no gun (or one of a gun mod's version mobs cannot work). */
    public @Nullable Firearm firearm() {
        try {
            return Firearms.of(getMainHandItem());
        } catch (LinkageError e) {
            Firearms.unlinked(e);
            return null;
        }
    }

    /**
     * What she shoots at now. Someone's companion: whom her player's rule of engagement lets her ({@link FireControl}),
     * worked out once a tick. Keeping shop: the nearest in her sight within {@link #GUARD_RANGE} of the infected (not those
     * lying dormant), and of those she holds a grudge against (who hurt her) who are not down. Null for none.
     */
    public @Nullable LivingEntity threat() {
        if (getOwnerUUID() != null) {
            if (aimedTick != level().getGameTime()) {
                aimedTick = level().getGameTime();
                aimedAt = FireControl.target(this);
                if (aimedAt != null || SquadBrains.of(this) != null && SquadBrains.of(this).board().anyKnown()) lastThreat = level().getGameTime();
            }
            return aimedAt;
        }
        LivingEntity best = null;
        double nearest = GUARD_RANGE * GUARD_RANGE;
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(GUARD_RANGE), e -> e != this && e.isAlive())) {
            boolean foe = e.getType().is(dev.apoc.lib.tag.ApocTags.Entities.INFECTED) && !(e instanceof dev.apoc.mobs.entity.Infected i && i.isDormant())
                    || holdsAgainst(e) && !ApocServices.get(MedicalApi.KEY).isDowned(e);
            if (!foe || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            double d = distanceToSqr(e);
            if (d < nearest && hasLineOfSight(e)) {
                nearest = d;
                best = e;
            }
        }
        if (best != null) lastThreat = level().getGameTime();
        return best;
    }

    /** Whether she holds being hurt (her, or her owner) against {@code e} still. */
    public boolean holdsAgainst(Entity e) {
        Long until = grudges.get(e.getUUID());
        return until != null && until >= level().getGameTime();
    }

    /**
     * Whether {@code e} is an enemy of hers: one of the infected (not lying dormant) or someone who hurt one of her squad
     * ({@code brain}'s rules, when she is in one) or her or her owner; never one of her squad, nor one down, nor a player
     * in creative or spectating.
     */
    public boolean enemy(LivingEntity e, @Nullable SquadBrain brain, long now) {
        if (e == this || !e.isAlive() || ApocServices.get(MedicalApi.KEY).isDowned(e)) return false;
        if (e instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        if (brain != null) return brain.enemy(e, now) || !brain.ours(e) && holdsAgainst(e);
        if (SquadView.get().sameSquad(this, e)) return false;
        return holdsAgainst(e) || e.getType().is(dev.apoc.lib.tag.ApocTags.Entities.INFECTED) && !(e instanceof dev.apoc.mobs.entity.Infected i && i.isDormant());
    }

    /** Whether nothing has threatened her for a while (and her squad knows of no enemy): she may see to others, and to herself. */
    public boolean calm() {
        SquadBrain brain = getOwnerUUID() != null ? SquadBrains.of(this) : null;
        return level().getGameTime() - lastThreat > CALM && (brain == null || !brain.board().anyKnown());
    }

    /**
     * Whoever hurts her she holds it against, and shoots back: not her own squad (her owner, his squad mates, their
     * companions; lib's {@code SquadView}), whose rounds go astray.
     */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        // Waiting to be rescued, or for her fee: past harm (apoc-medical's held one too), but what passes all (/kill, the void).
        if (!level().isClientSide() && awaitingRescue() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        boolean hurt = super.hurt(source, amount);
        // Hit as she lies in a bed awake, she is up (vanilla wakes a sleeper as it is; off a surgery bed too); not while
        // someone treats her there (the lead, 2026-12-19: a hit breaks off no treatment).
        if (hurt && !level().isClientSide() && lyingAwake() && !ApocServices.get(MedicalApi.KEY).tended(this)) getUpFromBed();
        if (hurt && !level().isClientSide() && source.getEntity() instanceof LivingEntity by && by != this && !SquadView.get().sameSquad(this, by)) {
            grudges.put(by.getUUID(), level().getGameTime() + GRUDGE);
            hitBy = by;
            hitAt = level().getGameTime();
            awareness.hitBy(senses(), by, source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE));
        }
        if (!level().isClientSide()) {
            if (hurt) struck(source, amount);
            if (hurt && amount >= dev.apoc.companion.brain.Jams.HIT_HARD) hardHits++;
            // A hit that knocks her out does so here (apoc-medical's damage): her clients hear of both at once.
            entityData.set(OUT_COLD, ApocServices.get(MedicalApi.KEY).isOut(this));
            // And her face with it: pain, then cross with whoever did it.
            if (hurt) {
                mood.hurt(level().getGameTime(), source.getEntity() instanceof LivingEntity by && by != this && !SquadView.get().sameSquad(this, by));
                updateFace();
                // And her voice: a groan, if she is still up (going down, she makes that sound instead).
                dev.apoc.companion.speech.Reactions.hit(this, amount);
            }
        }
        return hurt;
    }

    /**
     * Tells her clients of a hit: the way it pushed her (a projectile's flight, else from where it came to her) as long as
     * its damage; none for damage from nowhere (bleeding, a fall).
     */
    private void struck(DamageSource source, float amount) {
        net.minecraft.world.phys.Vec3 way = net.minecraft.world.phys.Vec3.ZERO;
        Entity direct = source.getDirectEntity();
        if (direct != null && direct != source.getEntity() && direct.getDeltaMovement().lengthSqr() > 1e-6) way = direct.getDeltaMovement();
        else if (source.getSourcePosition() != null) way = position().subtract(source.getSourcePosition());
        way = way.lengthSqr() > 1e-8 ? way.normalize().scale(amount) : net.minecraft.world.phys.Vec3.ZERO;
        entityData.set(LAST_HIT, way.toVector3f());
        entityData.set(HITS, entityData.get(HITS) + 1);
    }

    /** Out cold, as her clients know it. */
    public boolean outCold() {
        return entityData.get(OUT_COLD);
    }

    /**
     * Waiting to be rescued (待救, the design doc's companions: her death called off, she lies where she fell), or for her
     * revival fee in the infirmary: {@code rescue.Rescues} keeps it with her plight. Her clients lay her out as when she is
     * out cold; nothing goes for her and nothing hurts her.
     */
    public boolean awaitingRescue() {
        return entityData.get(AWAITING_RESCUE);
    }

    public void setAwaitingRescue(boolean awaiting) {
        if (entityData.get(AWAITING_RESCUE) == awaiting) return;
        entityData.set(AWAITING_RESCUE, awaiting);
        if (awaiting) getNavigation().stop();
    }

    /** Lying waiting to be rescued, or for her fee, nothing takes her for an enemy: mobs, bandits and the infected leave her be. */
    @Override
    public boolean canBeSeenAsEnemy() {
        return !awaitingRescue() && super.canBeSeenAsEnemy();
    }

    /** A bed she lies in: its head block, and the way from its foot to its head. */
    public record InBed(net.minecraft.core.BlockPos head, net.minecraft.core.Direction toHead) {}

    /**
     * The bed she lies in, laid there (apoc-medical's carrying): a surgery bed's seat (lib {@code MedicalApi#onSurgeryBed};
     * the seat is at its head, turned to it), or an ordinary bed (vanilla's sleeping, while the bed is there: gone, she is
     * out of it even before her server says so); null for none. Her clients draw her on her back along it, and no ragdoll.
     * Either side.
     */
    public @javax.annotation.Nullable InBed bed() {
        net.minecraft.world.entity.Entity seat = getVehicle();
        if (seat != null && ApocServices.get(MedicalApi.KEY).onSurgeryBed(this)) {
            return new InBed(seat.blockPosition(), net.minecraft.core.Direction.fromYRot(seat.getYRot()));
        }
        net.minecraft.core.Direction toHead = isSleeping() ? getBedOrientation() : null;
        return toHead != null && toHead.getAxis().isHorizontal() ? new InBed(getSleepingPos().orElseThrow(), toHead) : null;
    }

    /**
     * In a bed (laid there, or lying down there herself) or carried on someone's shoulder: she takes no job and fires at
     * nothing ({@code hub.Duty#free}), and keeps still. Either side.
     */
    public boolean laidUp() {
        return bed() != null || getVehicle() instanceof Player;
    }

    /**
     * Lying in a bed awake: up, able to act, there (design doc: companions, 躺上去). She stays until her player's next
     * order reaches her (her squad brain gets her up), she is hit, the bed goes or she is picked up, she finishes observation after surgery,
     * or her owner leaves. Server side.
     */
    public boolean lyingAwake() {
        return bed() != null && dev.apoc.companion.hub.Duty.canAct(this);
    }

    /** Up out of the bed she lies in: vanilla's waking from an ordinary bed, off a surgery bed's seat. */
    public void getUpFromBed() {
        if (isSleeping()) stopSleeping();
        if (getVehicle() != null && ApocServices.get(MedicalApi.KEY).onSurgeryBed(this)) stopRiding();
        resetBedWatch(null);
    }

    private InBed watchedBed;
    private long awaySince = -1, mendedAt = -1;
    private boolean neededSurgery;

    private void resetBedWatch(InBed bed) {
        watchedBed = bed;
        awaySince = mendedAt = -1;
        neededSurgery = false;
    }

    /** Distinguish a request to rest from finishing a real operation. A recovering patient is managed by her ward. */
    private void watchBed() {
        InBed here = lyingAwake() ? bed() : null;
        if (!java.util.Objects.equals(watchedBed, here)) resetBedWatch(here);
        if (here == null) return;
        var medical = MedicalApi.get();
        boolean needed = medical.onSurgeryBed(this) && dev.apoc.companion.squad.Beds.need(this) > 0;
        if (needed || medical.tended(this)) {
            neededSurgery |= needed;
            awaySince = mendedAt = -1;
            return;
        }
        long now = level().getGameTime();
        if (neededSurgery) {
            if (mendedAt < 0) mendedAt = now;
            if (now - mendedAt >= 300) {
                getUpFromBed();
                say(Lines.REVIVED_THANKS);
            }
            return;
        }
        if (getOwnerUUID() == null) return;
        var owner = getOwner();
        double distance = owner == null || owner.level() != level() ? Double.MAX_VALUE : distanceToSqr(owner);
        if (distance <= 12 * 12) awaySince = -1;
        else if (distance > 16 * 16 && awaySince < 0) awaySince = now;
        if (awaySince >= 0 && now - awaySince >= 200) getUpFromBed();
    }

    /** Nobody in her (out cold, or waiting to be rescued): her clients draw her as a ragdoll. */
    public boolean limp() {
        return outCold() || awaitingRescue();
    }

    /** The last hit: the way it pushed her, as long as its damage; zero for none, or one from nowhere. */
    public org.joml.Vector3f lastHit() {
        return entityData.get(LAST_HIT);
    }

    /** How many hits she has had, as her clients count them. */
    public int hits() {
        return entityData.get(HITS);
    }

    /**
     * Lying limp, her limbs may be a block or two out of her box: drawn while any of them can be seen. So carried on a
     * shoulder (her box small there, apoc-medical's carrying), draped over it; and in a bed (vanilla's sleeper is a fifth of
     * a block, at its head), lying along it.
     */
    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        return limp() || isPassenger() || isSleeping() ? super.getBoundingBoxForCulling().inflate(1.5) : super.getBoundingBoxForCulling();
    }

    /** On a client: the box of her body where it is drawn, while that is not where she stands; null for her own. */
    private @Nullable net.minecraft.world.phys.AABB drawn;

    /**
     * On a client: her body is drawn in {@code box} (her ragdoll, or lying down), so that is what is looked at and clicked
     * (the lead, 2026-12-27: a ragdoll lies up to a block off, and she could hardly be picked up). As with anything clicked,
     * the server only looks whether she is near enough. Null: she is drawn where she stands.
     */
    public void drawnAt(@Nullable net.minecraft.world.phys.AABB box) {
        if (box == null && drawn == null) return;
        drawn = box;
        setBoundingBox(makeBoundingBox());
    }

    @Override
    protected net.minecraft.world.phys.AABB makeBoundingBox() {
        return drawn != null ? drawn : super.makeBoundingBox();
    }

    /** Who last hurt her (not one of her squad); null for none. */
    public @Nullable LivingEntity hitBy() {
        return hitBy;
    }

    /** When she was last hurt by {@link #hitBy}, in game time. */
    public long hitAt() {
        return hitAt;
    }

    /** How many hits of {@link dev.apoc.companion.brain.Jams#HIT_HARD} or more she has taken (by anyone), on the server. */
    public int hardHits() {
        return hardHits;
    }

    /**
     * Players and she do not push one another (the squad AI plan, 五: 不挤): she steps aside instead ({@code body.Spots}),
     * and companions keep apart by their spots, jostling no more than any two mobs where their ways cross. On either side,
     * whose player is whose is not always known, so no player pushes her. Anyone else pushes and is pushed as ever.
     */
    @Override
    public void push(Entity other) {
        if (other instanceof Player) return;
        super.push(other);
    }

    @Override
    protected void doPush(Entity other) {
        if (other instanceof Player) return;
        super.doPush(other);
    }

    /**
     * Keeping shop, she calls out to who comes to her counter, her gun ready a while after a threat and down when calm. A
     * companion, she holds it against whoever hurts her owner (as she does whoever hurts her), and says when she has no
     * rounds left; her gun is her body's to hold at her job ({@link Body}), or, with no squad about her, as when she kept
     * shop.
     */
    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        boolean owned = getOwnerUUID() != null;
        if (!dev.apoc.companion.hub.Duty.canAct(this) || !keepsShop() && !owned) return;
        if (owned) {
            watchOwner();
            sense();
            // Her two guns: drawing or putting one away, her own worn out, her primary back once the threat eases (副武器).
            body.holster().tick(level().getGameTime());
        }
        if (tickCount % 10 != 0) return;
        if (owned) {
            checkRounds();
            // Shut in a stall (just taken on at it, say), she opens its doors: her ways lead out of it then.
            if (dev.apoc.companion.hub.Duty.free(this)) dev.apoc.companion.shop.Shopfront.get().letOut(this);
            if (SquadBrains.of(this) == null && gun() != Doing.Gun.AIM) setGun(calm() ? Doing.Gun.LOWERED : Doing.Gun.HOLD);
            return;
        }
        if (gun() != Doing.Gun.AIM) setGun(calm() ? Doing.Gun.LOWERED : Doing.Gun.HOLD);
        if (!calm()) return;
        long now = level().getGameTime();
        for (Player p : level().getEntitiesOfClass(Player.class, getBoundingBox().inflate(GREET_NEAR), p -> !p.isSpectator() && hasLineOfSight(p))) {
            Long last = calledOut.get(p.getUUID());
            if (last != null && now - last < GREET_AGAIN) continue;
            calledOut.put(p.getUUID(), now);
            getLookControl().setLookAt(p, 30, 30);
            act("act_greet", 30);
            break;
        }
    }

    /**
     * Her senses: every {@link dev.apoc.mobs.npc.Awareness#UPDATE} ticks, who of her enemies (her squad's, as its brain
     * counts them) she has in sight and how far she has come to noticing them; every tick, their rounds going past her.
     */
    private void sense() {
        SquadBrain brain = SquadBrains.of(this);
        long now = level().getGameTime();
        java.util.function.Predicate<LivingEntity> foe = e -> enemy(e, brain, now);
        if ((tickCount + getId()) % dev.apoc.mobs.npc.Awareness.UPDATE == 0) awareness.update(senses(), foe, 16);
        awareness.suppress(foe);
    }

    /** What she knows of her enemies by her own senses, and how hard their rounds keep her down. */
    public dev.apoc.mobs.npc.Awareness awareness() {
        return awareness;
    }

    /** How she sees and hears: apoc-mobs' senses, in her profile by what she is good at. */
    public dev.apoc.mobs.npc.Senses senses() {
        return dev.apoc.companion.brain.CombatProfile.senses(persona().specialty());
    }

    /** Whoever has just hurt her owner, she holds it against: not one of his squad, nor herself. */
    private void watchOwner() {
        LivingEntity owner = getOwner();
        if (owner == null) return;
        int at = owner.getLastHurtByMobTimestamp();
        if (at == ownerHurtAt) return;
        ownerHurtAt = at;
        LivingEntity by = owner.getLastHurtByMob();
        if (by != null && by != this && by.isAlive() && !SquadView.get().sameSquad(owner, by)) {
            grudges.put(by.getUUID(), level().getGameTime() + GRUDGE);
            mood.ownerHurt(level().getGameTime());
        }
    }

    /** Her gun dry and nothing to load it with among what she carries: she says so, once, until she has rounds again. */
    private void checkRounds() {
        Firearm gun = firearm();
        if (gun == null) return;
        boolean dry = !gun.loaded(this) && !gun.hasRounds(this, Carried.of(this));
        if (dry && !saidDry) say(Lines.OUT_OF_AMMO);
        saidDry = dry;
    }

    /**
     * She speaks to {@code event} ({@link Lines}): one of its lines, as a subtitle to her squad's players near her
     * ({@link Speech}, which keeps to one speaker at a time and each event's wait).
     */
    public void say(String event) {
        Speech.say(this, event, java.util.Map.of());
    }

    /** She was heard to speak to {@code event} (or it waits its turn): for {@link #lastLine}. */
    public void spoke(String event) {
        lastLine = event;
    }

    /** The event she last spoke to ({@link Lines}); "" for none yet. */
    public String lastLine() {
        return lastLine;
    }

    /**
     * Her line of {@code event} (an event of {@link Lines}, or the key of a plain line) shows now, for {@code ticks}: her
     * face goes with it, and her mouth moves while it shows.
     */
    public void saying(String event, int ticks) {
        long now = level().getGameTime();
        if (Persona.AKARI.equals(character)) mood.akariSaid(event, ticks, now);
        else if (Persona.YUI.equals(character)) mood.yuiSaid(event, ticks, now);
        else if (Persona.HARU.equals(character)) mood.haruSaid(event, ticks, now);
        else mood.said(event, ticks, now);
        talkingUntil = now + ticks;
        entityData.set(TALKING, true);
        updateFace();
    }

    /** Whether she is saying a line now, as her clients know it. */
    public boolean talking() {
        return entityData.get(TALKING);
    }

    /** Her face, as her clients know it ({@link dev.apoc.companion.face.Mood} chooses it on the server). */
    public dev.apoc.companion.face.Face face() {
        return dev.apoc.companion.face.Face.of(entityData.get(FACE));
    }

    /** Her face as it should be now, to her clients. */
    private void updateFace() {
        entityData.set(FACE, mood.update(this, level().getGameTime()).ordinal());
    }

    /** For the screenshot scenes and the GameTests: she wears {@code face} whatever happens (null: as her mood has it). */
    public void forceFace(@Nullable dev.apoc.companion.face.Face face) {
        mood.force(face);
        updateFace();
    }

    public Speech.Voice voice() {
        return voice;
    }

    /** Who she is: her character's data, or 千两's for one not in the data. */
    public Persona persona() {
        return Personas.of(character);
    }

    /** Her character's id ({@link Personas}). */
    public net.minecraft.resources.ResourceLocation character() {
        return character;
    }

    /** Fixed by ID on both sides, including when character data is being reloaded. */
    public boolean reserve() {
        return dev.apoc.companion.character.Reserves.is(character);
    }

    public void setCharacter(net.minecraft.resources.ResourceLocation character) {
        this.character = character;
        entityData.set(CHARACTER, character.toString());
        if (!level().isClientSide() && !persona().outfits().contains(outfit())) setOutfit(Outfit.FIELD);
        dev.apoc.companion.character.Aptitudes.endow(this);
    }

    /** Her model in the outfit she wears now ({@link Outfit#model(ResourceLocation)}), on clients as on the server. */
    public net.minecraft.resources.ResourceLocation model() {
        return outfit().model(character);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (CHARACTER.equals(key)) {
            net.minecraft.resources.ResourceLocation who = net.minecraft.resources.ResourceLocation.tryParse(entityData.get(CHARACTER));
            character = who != null ? who : Persona.SENRYOU;
        }
    }

    /** Whether she stands waiting for a captain to ask her along ({@link #candidate}). */
    public boolean candidate() {
        return candidate;
    }

    public void setCandidate(boolean candidate) {
        this.candidate = candidate;
    }

    /** How she walks: she can keep her body turned at what she fires at as she goes. */
    public dev.apoc.companion.body.Footwork footwork() {
        return (dev.apoc.companion.body.Footwork) moveControl;
    }

    /** What her weapon is for ({@link Weapons}), read once a tick. */
    public WeaponClass weapon() {
        if (weaponTick != level().getGameTime()) {
            weaponTick = level().getGameTime();
            weapon = Weapons.of(getMainHandItem());
        }
        return weapon;
    }

    /** For tests' messages: the goals she is about now, with their priorities. */
    public java.util.List<String> goalsRunning() {
        return goalSelector.getAvailableGoals().stream().filter(net.minecraft.world.entity.ai.goal.WrappedGoal::isRunning)
                .map(g -> g.getGoal().getClass().getSimpleName() + g.getPriority()).toList();
    }

    /** Her body at her job. */
    public Body body() {
        return body;
    }

    /** The boat she goes with, even in the tick she gets up from its bench. */
    public @Nullable Entity aboard() {
        return aboard;
    }

    /** Switch before any goal can take a path from shore onto a moving deck or the other way round. */
    private void findBoat() {
        aboard = !isPassenger() && (getOwnerUUID() == null || isInWater()) ? null : Decks.under(this);
        if (aboard != null && deck == null) deck = new DeckNavigation(this, level());
        PathNavigation now = aboard == null ? land : deck;
        if (navigation != now) {
            navigation.stop();
            navigation = now;
        }
        if (aboard != null && isPassenger() && !BoatGoal.canSit(this)) getUpFromBench();
    }

    /** Leave the unsaved seat before her watch or rescue ties her to this chunk. */
    public void getUpFromBench() {
        if (isPassenger() && !laidUp() && Decks.under(this) != null) {
            stopRiding();
            getNavigation().stop();
        }
    }

    /**
     * She dies a companion: she is nobody's any more. Only when she dies for good: with permanent death on, or by
     * {@code /kill}; otherwise apoc-medical holds her instead and she waits to be rescued ({@code rescue.Rescues}).
     */
    @Override
    public void die(DamageSource source) {
        super.die(source);
        dev.apoc.companion.speech.Reactions.hush(this);
        MinecraftServer server = getServer();
        if (dead && server != null && getOwnerUUID() != null) Hires.of(server).forget(getUUID());
    }

    public Outfit outfit() {
        return Outfit.byOrdinal(entityData.get(OUTFIT));
    }

    public void setOutfit(Outfit outfit) {
        if (!level().isClientSide() && !persona().outfits().contains(outfit)) outfit = Outfit.FIELD;
        entityData.set(OUTFIT, outfit.ordinal());
    }

    // --- what she is doing, for her clips (set on the server, read on clients)

    public Doing.Stance stance() {
        return Doing.of(Doing.Stance.class, entityData.get(STANCE));
    }

    public void setStance(Doing.Stance stance) {
        entityData.set(STANCE, stance.ordinal());
        pose();
    }

    public Doing.Gun gun() {
        return Doing.of(Doing.Gun.class, entityData.get(GUN));
    }

    public void setGun(Doing.Gun gun) {
        entityData.set(GUN, gun.ordinal());
    }

    public Doing.Lean lean() {
        return Doing.of(Doing.Lean.class, entityData.get(LEAN));
    }

    public void setLean(Doing.Lean lean) {
        entityData.set(LEAN, lean.ordinal());
        pose();
    }

    /**
     * Her body's size goes with how she stands, so that cover covers her and she sees over it only as she would: crouching
     * ({@link #CROUCHING}), lower, but up to her full height rising over low cover; lying prone, flat. Sitting and lying at
     * rest keep her standing size (where she rests is safe, and getting up must not put her in a block).
     */
    private void pose() {
        // Laid in a bed (vanilla's sleeping), her pose is the bed's.
        if (level().isClientSide() || isSleeping()) return;
        Doing.Stance stance = stance();
        net.minecraft.world.entity.Pose pose = switch (stance) {
            case CROUCH -> lean() == Doing.Lean.OVER ? net.minecraft.world.entity.Pose.STANDING : net.minecraft.world.entity.Pose.CROUCHING;
            case PRONE -> net.minecraft.world.entity.Pose.SWIMMING;
            default -> net.minecraft.world.entity.Pose.STANDING;
        };
        if (getPose() != pose) setPose(pose);
    }

    /** Medical seats are mounts. Use a recumbent hit box and eye line beneath the recovery pod's canopy. */
    @Override
    public boolean startRiding(Entity vehicle, boolean force) {
        if (!super.startRiding(vehicle, force)) return false;
        if (MedicalApi.get().onSurgeryBed(this)) refreshDimensions();
        return true;
    }

    @Override
    public void stopRiding() {
        InBed here = getVehicle() == null ? null : bed();
        boolean seated = aboard != null && isPassenger() && here == null && !(getVehicle() instanceof Player);
        super.stopRiding();
        // Take the deck's support now, before the boat sails on without her next tick.
        if (seated && !isPassenger() && !isRemoved()) move(MoverType.SELF, new Vec3(0, -0.01, 0));
        if (here == null || isPassenger()) return;
        refreshDimensions();
        if (level().isClientSide() || isRemoved() || !dev.apoc.companion.squad.Beds.pod(level().getBlockState(here.head()))) return;
        // Vanilla dismounts on top of the pillow, inside the canopy. Step out through the foot instead.
        var foot = here.head().relative(here.toHead().getOpposite());
        for (int step = 1; step >= 0; step--) {
            var at = foot.relative(here.toHead().getOpposite(), step);
            if (!level().hasChunkAt(at)) continue;
            var floor = step == 0 ? foot : at.below();
            if (step > 0 && !level().getBlockState(floor).isFaceSturdy(level(), floor, net.minecraft.core.Direction.UP)) continue;
            var feet = at.getBottomCenter().add(0, step == 0 ? .5625 : 0, 0);
            var box = getType().getDimensions().makeBoundingBox(feet);
            if (level().noCollision(this, box) && level().getEntitiesOfClass(LivingEntity.class, box, e -> e != this && e.isAlive()).isEmpty()) {
                moveTo(feet);
                break;
            }
        }
    }

    /** Her size crouching, and lying prone (her standing size is her type's). */
    public static final net.minecraft.world.entity.EntityDimensions CROUCHING = net.minecraft.world.entity.EntityDimensions.scalable(0.6F, 1.1F).withEyeHeight(0.85F),
            PRONE = net.minecraft.world.entity.EntityDimensions.scalable(0.6F, 0.6F).withEyeHeight(0.4F);

    @Override
    protected net.minecraft.world.entity.EntityDimensions getDefaultDimensions(net.minecraft.world.entity.Pose pose) {
        if (getVehicle() != null && MedicalApi.get().onSurgeryBed(this)) return PRONE;
        return switch (pose) {
            case CROUCHING -> CROUCHING;
            case SWIMMING -> PRONE;
            default -> super.getDefaultDimensions(pose);
        };
    }

    public boolean keepsShop() {
        return entityData.get(SHOP);
    }

    public void setKeepsShop(boolean shop) {
        entityData.set(SHOP, shop);
        if (shop) addTag(KEEPS_SHOP);
        else removeTag(KEEPS_SHOP);
    }

    @Override
    public void tick() {
        if (this instanceof dev.apoc.companion.rescue.Fallen) {
            super.tick();
            return;
        }
        if (dev.apoc.companion.recruit.Roster.leftover(this)) {
            discard();
            return;
        }
        if (openShopHere && !level().isClientSide()) {
            openShopHere = false;
            openShop(blockPosition());
        }
        if (!level().isClientSide()) findBoat();
        super.tick();
        if (!level().isClientSide()) {
            if (candidate && getOwnerUUID() == null && hasRestriction()
                    && !blockPosition().closerThan(getRestrictCenter(), dev.apoc.companion.recruit.Candidates.REACH + 1)) {
                dev.apoc.companion.recruit.Candidates.returnToPost(this);
                if (isRemoved()) return;
            }
            cargo.reconcile(this);
            if (!reserve()) together.tick(level().getGameTime());
            meals.tick();
            if (!reserve()) rapport.tick();
            entityData.set(OUT_COLD, ApocServices.get(MedicalApi.KEY).isOut(this));
            if (talking() && level().getGameTime() >= talkingUntil) entityData.set(TALKING, false);
            dev.apoc.companion.speech.Reactions.watch(this);
            if ((tickCount + getId()) % 5 == 0) updateFace();
            if ((tickCount + getId()) % 10 == 0) watchBed();
        }
    }

    /** She fired a round: her clients play its kick, from the top. */
    public void fired() {
        entityData.set(SHOTS, entityData.get(SHOTS) + 1);
    }

    /** How many rounds she has fired, as her clients count them. */
    public int shots() {
        return entityData.get(SHOTS);
    }

    /** She begins a reload that takes {@code ticks}, of a gun gone dry or not: her clients play it at that length. */
    public void reloading(int ticks, boolean dry) {
        entityData.set(RELOAD_TICKS, Math.max(1, ticks));
        entityData.set(RELOAD_DRY, dry);
        entityData.set(RELOADS, entityData.get(RELOADS) + 1);
    }

    /** How many reloads she has begun; the last one's length in ticks, and whether the gun was dry. */
    public int reloads() {
        return entityData.get(RELOADS);
    }

    public int reloadTicks() {
        return entityData.get(RELOAD_TICKS);
    }

    public boolean reloadDry() {
        return entityData.get(RELOAD_DRY);
    }

    /** She does {@code clip} (an action of the spec's {@code action} layer), taking {@code ticks}: her clients play it at that length. */
    public void act(String clip, int ticks) {
        entityData.set(ACTION, clip);
        entityData.set(ACTION_TICKS, Math.max(1, ticks));
        entityData.set(ACTIONS, entityData.get(ACTIONS) + 1);
        if (!level().isClientSide()) mood.acted(clip, ticks, level().getGameTime());
    }

    /** How many actions she has begun; the last one, and its length in ticks. */
    public int actions() {
        return entityData.get(ACTIONS);
    }

    public String action() {
        return entityData.get(ACTION);
    }

    public int actionTicks() {
        return entityData.get(ACTION_TICKS);
    }

    /** Whether apoc-medical has her down (never, without it). */
    public boolean downed() {
        return ApocServices.get(MedicalApi.KEY).isDowned(this);
    }

    /**
     * Keeping shop, she shows anyone her screen to take her on ({@link Recruiting}; her shelves come with trade, and her
     * things are not a customer's). Someone's companion, she opens her equipment screen for him and greets anyone else.
     * Nobody's and keeping no shop (put down by hand), anyone may dress her.
     */
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player.isSecondaryUseActive() || downed() || awaitingRescue()) return super.mobInteract(player, hand);
        UUID owner = getOwnerUUID();
        if (owner != null && owner.equals(player.getUUID()) && bedside() != 0 && hand == InteractionHand.MAIN_HAND) {
            if (player instanceof ServerPlayer server) {
                if (server.getMainHandItem().isEmpty()) dev.apoc.companion.rescue.Ward.interact(server, this);
                else dev.apoc.companion.rescue.Ward.offer(server, this);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (owner == null && (keepsShop() || candidate)) {
            if (player instanceof ServerPlayer server) {
                Recruiting.open(server, this);
                getLookControl().setLookAt(player, 30, 30);
                if (Persona.AKARI.equals(character) || Persona.HARU.equals(character) || Persona.YUI.equals(character)) act("act_welcome", 48);
                else if (!reserve()) act("act_greet", 30);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (owner != null && !owner.equals(player.getUUID())) {
            if (player instanceof ServerPlayer server) {
                server.displayClientMessage(Component.translatable("apoc_companion.greet.taken", getDisplayName()), true);
                getLookControl().setLookAt(player, 30, 30);
                if (!reserve()) act("act_greet", 30);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (player instanceof ServerPlayer server) {
            server.openMenu(new SimpleMenuProvider((id, inventory, p) -> new CompanionMenu(id, inventory, this), getDisplayName()),
                    buf -> buf.writeVarInt(getId()));
            if (!reserve()) {
                level().broadcastEntityEvent(this, GREET);
                mood.cue(dev.apoc.companion.face.Face.HAPPY, 60, level().getGameTime());
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    /**
     * Everything she wears and holds drops with her, apoc-gear's slots too: what players gave her, so whatever the mob
     * loot rule (as an allay's held item, which drops here too). Mob's own drop of equipment by chance is set to never,
     * so nothing drops twice; what may not drop (curse of vanishing) goes.
     */
    @Override
    protected void dropEquipment() {
        // Waiting aboard to be asked along, what she holds was handed her to stand there with, and another of her stands in
        // her place with her own a few seconds on ({@link dev.apoc.companion.recruit.Candidates}): it goes with her, or
        // shooting her would hand out guns for ever.
        if (candidate) {
            for (EquipmentSlot slot : EquipmentSlot.values()) setItemSlot(slot, ItemStack.EMPTY);
            return;
        }
        if (reserve() && getOwnerUUID() != null && dev.apoc.companion.rescue.Fallen.leave(this, getOwnerUUID())) return;
        super.dropEquipment();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            setItemSlot(slot, ItemStack.EMPTY);
            if (stack.is(ApocCompanion.SHOP_LINING.get())) continue; // part of her clothes, not something to leave
            if (!EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) spawnAtLocation(stack);
        }
        Gear gear = Gear.of(this);
        gear.flush();
        for (GearSlot slot : GearSlot.values()) {
            ItemStack stack = gear.take(slot);
            if (!stack.isEmpty()) spawnAtLocation(stack);
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("outfit", outfit().serialName());
        tag.putInt("satiety", satiety());
        tag.putInt("satietyTicks", meals.clock());
        tag.putBoolean("shop", keepsShop());
        if (shop != null) tag.putLong("shop_at", shop.asLong());
        if (openShopHere) tag.putBoolean("open_shop", true);
        UUID owner = getOwnerUUID();
        if (owner != null) tag.putUUID("owner", owner);
        tag.putString("character", character.toString());
        if (candidate) {
            tag.putBoolean("candidate", true);
            if (hasRestriction()) tag.putLong("candidate_at", getRestrictCenter().asLong());
        }
        net.minecraft.nbt.ListTag carried = new net.minecraft.nbt.ListTag();
        for (ItemStack s : supplies) if (!s.isEmpty()) carried.add(s.save(registryAccess()));
        tag.put("supplies", carried);
        body.holster().save(tag);
        cargo.save(this, tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setSatiety(tag.contains("satiety") ? tag.getInt("satiety") : 70);
        meals.restore(tag.getInt("satietyTicks"));
        setKeepsShop(tag.getBoolean("shop"));
        if (tag.contains("shop_at")) {
            shop = net.minecraft.core.BlockPos.of(tag.getLong("shop_at"));
            restrictTo(shop, SHOP_REACH);
        }
        setOwnerUUID(tag.hasUUID("owner") ? tag.getUUID("owner") : null);
        net.minecraft.resources.ResourceLocation who = tag.contains("character") ? net.minecraft.resources.ResourceLocation.tryParse(tag.getString("character")) : null;
        setCharacter(who != null ? who : Persona.SENRYOU);
        setOutfit(Outfit.byName(tag.getString("outfit")));
        candidate = tag.getBoolean("candidate");
        if (candidate) {
            net.minecraft.core.BlockPos home = tag.contains("candidate_at") ? net.minecraft.core.BlockPos.of(tag.getLong("candidate_at")) : blockPosition();
            restrictTo(home, dev.apoc.companion.recruit.Candidates.REACH);
        }
        supplies.clear();
        for (net.minecraft.nbt.Tag t : tag.getList("supplies", net.minecraft.nbt.Tag.TAG_COMPOUND)) ItemStack.parse(registryAccess(), t).ifPresent(supplies::add);
        openShopHere = tag.getBoolean("open_shop");
        body.holster().load(tag);
        cargo.load(this, tag);
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == GREET) greeted = tickCount;
        else super.handleEntityEvent(id);
    }

    /** When she last greeted someone (her client side's tick count), or a long time ago. */
    public int greeted = Integer.MIN_VALUE / 2;
}
