package dev.stsv.core.minigame.ability.kit;

import org.bukkit.entity.LivingEntity;

/**
 * An ability's code: one new instance per player per match, so fields are that player's state. Everything it does to
 * the world goes through {@link #ctx} (the only door: targets, damage, crowd control, projectiles, areas, telegraphs,
 * temporary blocks, clones, illusions, effects, scheduling), which ties it all to its owner and takes it all away when
 * the owner is out or the match ends. Its numbers come from {@link #p} (the ability's file).
 *
 * <h2>Lifecycle</h2> {@link #start} once when the fight begins (passives), {@link #tick} every tick while its owner is
 * alive (keep it light; use ctx.every for slower loops), {@link #active} on a right click with the weapon when it is
 * ready, {@link #ultimate} on F when the gauge is full, {@link #end} when its owner is out or the match ends.
 *
 * <h2>Hits</h2> For every hit: the attacker's {@link #beforeDeal} (may change or cancel), the victim's
 * {@link #beforeTake} (may change or cancel: a dodge), then, only if it landed, the attacker's {@link #dealt} and the
 * victim's {@link #taken}. Put on-hit effects in dealt, so they do not fire on dodged hits; a ctx.damage inside dealt is
 * fine (it does not call dealt again for the same kind of hit: the kit guards against loops).
 *
 * <p>Every hook is guarded: an exception is logged with the ability's id and the match goes on.
 */
public abstract class Ability {

    protected Ctx ctx;
    protected Params p;

    /** Called by the match before anything else. */
    public final void bind(Ctx ctx) {
        this.ctx = ctx;
        this.p = ctx.params();
    }

    /** The file this instance was bound to (another ability may ask it: 변장술사's copy reads its target's skill). */
    public final AbilitySpec abilitySpec() {
        return ctx == null ? null : ctx.spec();
    }

    public void start() {}

    public void tick(long tick) {}

    /** The right click. Return {@link Result#ok()} to start the cooldown, or a failure (nothing spent, its reason shown). */
    public abstract Result active();

    /** F with a full gauge. Return ok to spend the gauge (and announce it to everyone). */
    public abstract Result ultimate();

    /**
     * A left click with the weapon (whether or not it hits): the weapon's own swing look and sound (a melee weapon's
     * whoosh and trail). The hit itself comes through {@link #dealt} with {@link Hit#basic()}.
     */
    public void swing() {}

    /**
     * A staff's left click fired a bolt: dress it (look, trail, sound). It already flies and hurts with the weapon's
     * numbers; set its look, trail and an onEnd puff here. Called before it is launched.
     */
    public void bolt(Projectile shot) {}

    public void beforeDeal(Hit hit) {}

    public void beforeTake(Hit hit) {}

    public void dealt(Hit hit) {}

    public void taken(Hit hit) {}

    /** The owner eliminated someone (victim: the player, or a practice dummy). */
    public void killed(LivingEntity victim) {}

    public void end() {}
}
