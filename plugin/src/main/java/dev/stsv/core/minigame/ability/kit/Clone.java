package dev.stsv.core.minigame.ability.kit;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.Collection;
import java.util.function.BiConsumer;

/**
 * A copy of a player (a Mannequin wearing their skin, name and weapon): a decoy their enemies can hit (the hit goes to
 * {@link Builder#onHit}), a stand-in for illusions ({@link Builder#standIn}: hits go to the real one), an afterimage or
 * a body. It can stand still, follow a path you move it along ({@link #move}), or mirror its owner's movement from where
 * it was made ({@link Builder#mirror}). Gone after its life, with its owner, or with the match.
 *
 * <pre>
 * Clone c = ctx.clone(ctx.player(), spot).mirror().life(120).onHit((by, kind) -> explode(c)).spawn();
 * </pre>
 */
public final class Clone {

    private final Ctx ctx;
    private final Mannequin entity;
    private Location anchor;
    private Location ownerAnchor;
    private final Player source;
    private Scheduler.Task follow;

    private Clone(Ctx ctx, Mannequin entity, Player source) {
        this.ctx = ctx;
        this.entity = entity;
        this.source = source;
    }

    public Mannequin entity() {
        return entity;
    }

    public boolean alive() {
        return entity.isValid();
    }

    public Location location() {
        return entity.getLocation();
    }

    /** Moves it (smoothly: the client eases a living entity between places over a few ticks). */
    public void move(Location to) {
        if (entity.isValid()) entity.teleport(to);
    }

    /** Takes it away now (with a puff of the owner's colour unless quiet). */
    public void remove(boolean quiet) {
        if (follow != null) follow.cancel();
        if (!entity.isValid()) return;
        if (!quiet) {
            Location at = entity.getLocation().add(0, 1, 0);
            Fx.particle(at, org.bukkit.Particle.POOF, 12, 0.3, 0.03);
            Fx.dust(at, ctx.rgb(), 1.4f, 10, 0.4);
        }
        ctx.host().decoys().remove(entity);
        entity.remove();
    }

    /** Re-anchors a mirroring clone here (after a shuffle), keeping it mirroring from now on. */
    public void reanchor(Location at) {
        anchor = at.clone();
        ownerAnchor = source.getLocation();
        move(at);
    }

    private void startMirror() {
        anchor = entity.getLocation();
        ownerAnchor = source.getLocation();
        follow = ctx.every(1, 1, (t, i) -> {
            if (!entity.isValid() || !source.isOnline()) {
                t.cancel();
                return;
            }
            Location now = source.getLocation();
            Vector d = now.toVector().subtract(ownerAnchor.toVector());
            Location to = anchor.clone().add(d);
            to.setYaw(now.getYaw());
            to.setPitch(now.getPitch());
            // never through walls: stays put when the mirrored step would be inside a block
            if (to.getBlock().isPassable() && to.clone().add(0, 1, 0).getBlock().isPassable()) entity.teleport(to);
            entity.setPose(source.isSneaking() ? Pose.SNEAKING : Pose.STANDING, true);
        });
    }

    public static Builder of(Ctx ctx, Player source, Location at) {
        return new Builder(ctx, source, at);
    }

    /** How a clone is made. */
    public static final class Builder {
        private final Ctx ctx;
        private final Player source;
        private final Location at;
        private int life = 100;
        private boolean mirror, glow, body;
        private Color glowColor;
        private BiConsumer<LivingEntity, Hit.Kind> onHit;
        private LivingEntity standIn;
        private Collection<Player> viewers;

        Builder(Ctx ctx, Player source, Location at) {
            this.ctx = ctx;
            this.source = source;
            this.at = at.clone();
        }

        public Builder life(int ticks) {
            life = ticks;
            return this;
        }

        /** Copies its owner's movement from where it was made (walks when they walk, turns when they turn). */
        public Builder mirror() {
            mirror = true;
            return this;
        }

        /** An outline glow in this colour (an afterimage). */
        public Builder glow(int rgb) {
            glow = true;
            glowColor = Color.fromRGB(rgb);
            return this;
        }

        /** Lies down (a body, a fallen copy). */
        public Builder body() {
            body = true;
            return this;
        }

        /** A decoy: its owner's enemies can hit it; a hit calls this (who hit, what kind) and never hurts. */
        public Builder onHit(BiConsumer<LivingEntity, Hit.Kind> onHit) {
            this.onHit = onHit;
            return this;
        }

        /** It shows real to some viewers: a hit on it is a hit on real. */
        public Builder standIn(LivingEntity real) {
            standIn = real;
            return this;
        }

        /** Only these players see it (spawned hidden, shown to them only). */
        public Builder onlyFor(Collection<Player> viewers) {
            this.viewers = viewers;
            return this;
        }

        public Clone spawn() {
            ItemStack hand = source.getInventory().getItemInMainHand();
            Mannequin m = at.getWorld().spawn(at, Mannequin.class, x -> {
                x.setPersistent(false);
                if (viewers != null) x.setVisibleByDefault(false);
                x.setProfile(ResolvableProfile.resolvableProfile(source.getPlayerProfile()));
                x.customName(source.displayName());
                x.setCustomNameVisible(true);
                try {
                    x.setDescription(Component.empty());
                } catch (RuntimeException ignored) {
                    // not every build takes an empty description
                }
                x.setImmovable(true);
                x.setGravity(!mirror && !body);
                x.setSilent(true);
                x.setCollidable(false);
                x.setRemoveWhenFarAway(false);
                x.getEquipment().setItemInMainHand(hand == null ? null : hand.clone());
                if (glow) {
                    x.setGlowing(true);
                }
                if (body) x.setPose(Pose.SLEEPING, true);
                x.setInvulnerable(onHit == null && standIn == null);
            });
            if (viewers != null) for (Player v : viewers) v.showEntity(ctx.host().plugin(), m);
            if (glowColor != null) ctx.glow(m, glowColor);
            ctx.track(m, life);
            Clone c = new Clone(ctx, m, source);
            if (onHit != null) ctx.host().decoys().add(new Decoys.Decoy(ctx.owner(), m, onHit));
            if (standIn != null) ctx.host().decoys().standIn(m, standIn);
            if (mirror) c.startMirror();
            return c;
        }
    }
}
