package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * 폭탄마 (bomber): a hammer with a powder keg for a head, a lit fuse on top; everything ends in a bang.
 * <ul>
 *   <li>passive 점화: a hammer blow sticks a lit charge on the enemy (a little keg on them, fizzing); more blows, more
 *       charges; a moment later, or when it is full, it goes off, hurting them and everyone close to them</li>
 *   <li>active 튀는 폭탄: a keg thrown on an arc that bounces twice, fuse beeping faster, and blows up on the first
 *       enemy it touches or when the fuse is out</li>
 *   <li>ultimate 융단 폭격: at once, a line of kegs drops along where you look and they go off one after another
 *       away from you, throwing everyone up; the bomber is never hurt, slowed or moved by it</li>
 * </ul>
 * Colour language: gunpowder orange, flame yellow, soot black. The layers: the hammer's fuse always spitting sparks; every
 * stuck charge the pack's own keg, fizzing, blinking and beeping faster as it nears; every blast in steps (a flash of
 * fire, a ring of it racing over the floor, chunks, a column of smoke), a scorch left behind smoking; the bombing a
 * row of kegs falling out of the air and big blasts marching away.
 */
public final class Bomber extends Ability {

    private static final int POWDER = 0xFF9F1C, FLAME = 0xFFE066, SOOT = 0x2A2420;
    /** The pack's keg is this tall at scale 1, in blocks. */
    private static final float KEG = 0.63f;

    /** The charges stuck on one enemy. */
    private static final class Charge {
        final LivingEntity t;
        final ItemDisplay keg;
        int n;
        long boom;

        Charge(LivingEntity t, ItemDisplay keg) {
            this.t = t;
            this.keg = keg;
        }
    }

    private final Map<UUID, Charge> charges = new HashMap<>();
    private boolean gone;

    @Override
    public void end() {
        gone = true;
        for (Charge c : charges.values()) if (c.keg.isValid()) c.keg.remove();
        charges.clear();
    }

    // ------------------------------------------------------------------------------------------
    // The keg hammer; 점화: charges that go off
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Fx.sound(ctx.player().getLocation(), "bomber.fuse", 0.2f, 1.4f);
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, 0.65f);
        Fx.particle(me.getEyeLocation().add(0, 0.6, 0), Particle.SMALL_FLAME, 2, 0.1, 0.01);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        LivingEntity t = hit.victim();
        Location at = Ctx.middle(t);
        // the little bang of every blow
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.6f, 1.3f);
        Fx.sound(at, Sound.ENTITY_IRON_GOLEM_ATTACK, 0.4f, 0.9f);
        Fx.particle(at, Particle.POOF, 6, 0.2, 0.05);
        Fx.particle(at, Particle.FLAME, 5, 0.2, 0.04);
        Fx.dust(at, SOOT, 1.2f, 5, 0.25);
        ToolsA.fade(at, FLAME, SOOT, 1f, 5, 0.25);
        Vector away = t.getLocation().toVector().subtract(ctx.player().getLocation().toVector()).setY(0);
        if (away.lengthSquared() > 1e-6) away.normalize();
        Fx.hitStop(ctx, t, 2, away.multiply(0.4).setY(0.25));
        Charge c = charges.get(t.getUniqueId());
        if (c == null || !c.keg.isValid()) {
            c = new Charge(t, Models.show(ctx, t.getLocation(), "ability_fx_keg", Material.TNT, 0.3f / KEG));
            charges.put(t.getUniqueId(), c);
        }
        c.n = Math.min(p.integer("fuse_max"), c.n + 1);
        c.boom = ctx.now() + p.ticks("fuse_seconds");
        Models.pose(c.keg, new Vector3f(), new Quaternionf(), (0.3f + 0.1f * c.n) / KEG, 3);
        Fx.sound(t.getLocation(), Sound.ENTITY_TNT_PRIMED, 0.5f, 1.4f + c.n * 0.15f);
        Fx.sound(t.getLocation(), "bomber.fuse", 0.5f, 1f + c.n * 0.1f);
    }

    @Override
    public void tick(long now) {
        // the hammer's own fuse, always spitting
        if (now % 3 == 0) {
            Location fuse = ToolsA.held(ctx.player(), 2.15, 0.5, 0.3);
            Fx.particle(fuse, Particle.SMALL_FLAME, 1, 0.02, 0.01);
            if (now % 9 == 0) ToolsA.fade(fuse, FLAME, SOOT, 0.6f, 1, 0.04);
        }
        if (charges.isEmpty()) return;
        for (Iterator<Charge> it = charges.values().iterator(); it.hasNext(); ) {
            Charge c = it.next();
            if (!c.t.isValid() || !ctx.isEnemy(c.t)) {
                if (c.keg.isValid()) c.keg.remove();
                it.remove();
                continue;
            }
            // on the hip, fizzing
            float yaw = c.t.getLocation().getYaw();
            Vector side = new Vector(-Math.cos(Math.toRadians(yaw)), 0, -Math.sin(Math.toRadians(yaw))).multiply(0.38);
            Location hip = c.t.getLocation().add(side).add(0, c.t.getHeight() * 0.45, 0);
            if (c.keg.isValid()) c.keg.teleport(hip);
            if (now % 2 == 0) Fx.particle(hip.clone().add(0, 0.3, 0), Particle.SMALL_FLAME, 1, 0.02, 0.01);
            if (now % 4 == 0) Fx.particle(hip.clone().add(0, 0.35, 0), Particle.SMOKE, 1, 0.02, 0.01);
            // nearing the bang: it blinks and beeps faster
            long left = c.boom - now;
            int every = left > 20 ? 10 : left > 10 ? 5 : 2;
            if (c.keg.isValid() && now % every == 0) {
                boolean on = !c.keg.isGlowing();
                c.keg.setGlowing(on);
                c.keg.setGlowColorOverride(org.bukkit.Color.fromRGB(on ? 0xFF3B30 : POWDER));
                if (on) Fx.sound(hip, Sound.BLOCK_NOTE_BLOCK_BIT, 0.5f, 1.2f + 0.6f * (1 - Math.max(0, left) / (float) p.ticks("fuse_seconds")));
            }
            if (now >= c.boom || c.n >= p.integer("fuse_max") && now >= c.boom - p.ticks("fuse_seconds") + 6) {
                it.remove();
                if (c.keg.isValid()) c.keg.remove();
                blast(VfxWorld.active(ctx), hip, p.num("fuse_radius"), c.n * p.num("fuse_damage"), Hit.Kind.PASSIVE, 0.45, 0.25, false);
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Explosions (all of the bomber's: never the vanilla kind, which hurts everyone)
    // ------------------------------------------------------------------------------------------

    private void blast(Sink s, Location at, double r, double damage, Hit.Kind kind, double push, double up, boolean big) {
        blast(s, at, r, damage, kind, push, up, big, null, false);
    }

    /** taken: the bombing's damage so far per target (each capped at bombing_max, thrown up only the first time), or null. */
    private void blast(Sink s, Location at, double r, double damage, Hit.Kind kind, double push, double up, boolean big, Map<UUID, Double> taken,
            boolean wave) {
        Location floor = ToolsA.floor(ctx, at.clone().add(0, 0.3, 0));
        boolean low = at.getY() - floor.getY() < r;
        Fx.sound(at, big ? "bomber.big" : "bomber.boom", big ? 2.2f : r >= 2.5 ? 1.4f : 0.9f, r >= 2.5 ? 1f : 1.25f);
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, big ? 1.6f : 0.9f, big ? 0.8f : 1.3f);
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, big ? 1.4f : 0.8f, big ? 0.6f : 1f);
        if (big) Fx.sound(at, Sound.ENTITY_DRAGON_FIREBALL_EXPLODE, 1f, 0.8f);
        boom(s, VfxWorld.v(at), low && (wave || !big && r >= 2.5) ? VfxWorld.v(floor) : null, r, ctx.spec().palette(), big);
        Fx.shakeAround(at, r + (big ? 8 : 3), ctx.others());
        for (LivingEntity t : ctx.enemiesNear(at, r + 0.5)) {
            if (taken != null) {
                double got = taken.getOrDefault(t.getUniqueId(), 0.0), dmg = Math.min(damage, p.num("bombing_max") - got);
                if (dmg <= 0) continue;
                taken.put(t.getUniqueId(), got + dmg);
                ctx.damage(t, dmg, kind);
                if (got == 0) ctx.knockUp(t, up, p.ticks("bombing_airborne"));
                continue;
            }
            ctx.damage(t, damage, kind);
            Vector away = t.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (away.lengthSquared() < 1e-6) away = new Vector(0, 0, 1);
            Fx.hitStop(ctx, t, 2, away.normalize().multiply(push).setY(up));
        }
    }

    // ------------------------------------------------------------------------------------------
    // 튀는 폭탄: a bouncing keg
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection().add(new Vector(0, 0.12, 0));
        Fx.sound(eye, Sound.ENTITY_TNT_PRIMED, 1f, 1.2f);
        Fx.sound(eye, Sound.ENTITY_WITCH_THROW, 0.8f, 0.7f);
        Fx.sound(eye, "bomber.fuse", 1f, 1f);
        Palette pal = ctx.spec().palette();
        Sink s = VfxWorld.active(ctx);
        Vfx.muzzle(s, VfxWorld.v(eye.clone().add(eye.getDirection().multiply(0.8))), VfxWorld.v(eye.getDirection()), pal);
        int fuse = p.ticks("bomb_fuse");
        long lit = ctx.now();
        var shot = ctx.projectile(eye.clone().add(eye.getDirection().multiply(0.8)), dir).speed(p.num("bomb_speed")).gravity(p.num("bomb_gravity"))
                .radius(0.45).range(60).bounce(p.integer("bomb_bounces"), 0.6)
                .look(at -> Models.show(ctx, at, "ability_fx_keg", Material.TNT, 0.6f / KEG)).spin(20)
                .trail(at -> {
                    fuse(s, VfxWorld.v(at.clone().add(0, 0.35, 0)), pal);
                    long left = fuse - (ctx.now() - lit);
                    int every = left > fuse / 2 ? 6 : left > fuse / 4 ? 3 : 2;
                    if ((ctx.now() - lit) % every == 0) Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_BIT, 0.7f, 1.2f + 0.8f * (1 - (float) left / fuse));
                })
                .onBlock(at -> {
                    Fx.sound(at, Sound.BLOCK_WOOD_HIT, 1f, 0.7f);
                    bounce(s, VfxWorld.v(at), pal);
                })
                .onEnd(at -> {
                    if (!gone) blast(s, at.clone().add(0, 0.3, 0), p.num("bomb_radius"), p.num("bomb_damage"), Hit.Kind.ACTIVE, 0.8, 0.45, false);
                })
                .launch();
        ctx.later(fuse, shot::end);
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // 융단 폭격: a line of kegs dropped where you look, going off one after another away from you
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) dir = new Vector(0, 0, 1);
        dir.normalize();
        double len = p.num("bombing_range"), r = p.num("bombing_radius");
        RayTraceResult wall = ctx.world().rayTraceBlocks(eye, dir, len, FluidCollisionMode.NEVER, true);
        if (wall != null) len = Math.max(3, wall.getHitPosition().distance(eye.toVector()) - 0.5);
        int n = p.integer("bombing_bombs"), gap = p.ticks("bombing_gap");
        double first = Math.min(3, len);
        Fx.sound(me.getLocation(), Sound.ENTITY_TNT_PRIMED, 1.4f, 0.7f);
        Fx.sound(me.getLocation(), "bomber.primed", 1.6f, 1f);
        Fx.sound(me.getLocation(), Sound.ITEM_FIRECHARGE_USE, 1.2f, 0.6f);
        Map<UUID, Double> taken = new HashMap<>();
        Sink s = VfxWorld.ult(ctx);
        Palette pal = ctx.spec().palette();
        for (int i = 0; i < n; i++) {
            double d = first + (len - first) * i / Math.max(1, n - 1);
            Location at = ToolsA.floor(ctx, me.getLocation().add(dir.clone().multiply(d)).add(0, 1.5, 0));
            // each keg drops out of the air in three ticks and goes off where it lands
            boolean last = i == n - 1;
            ctx.later(i * gap, () -> {
                if (gone) return;
                drop(s, VfxWorld.v(at), pal);
                ItemDisplay keg = ctx.track(Models.show(ctx, at.clone().add(0, 4, 0), "ability_fx_keg", Material.TNT, 0.7f / KEG), 4);
                Models.pose(keg, new Vector3f(0, -4, 0), new Quaternionf(), 0.7f / KEG, 3);
                Fx.sound(at, Sound.ENTITY_TNT_PRIMED, 0.8f, 1.6f);
                ctx.later(3, () -> {
                    if (keg.isValid()) keg.remove();
                    if (!gone) blast(s, at.clone().add(0, 0.5, 0), r, p.num("bombing_damage"), Hit.Kind.ULTIMATE, 0, p.num("bombing_lift"), true, taken, last);
                });
            });
        }
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: previewed by SkillLooks1Test)
    // ------------------------------------------------------------------------------------------

    /** A blast: a real explosion (fireball, debris, smoke rolling up), a wave over the floor after when it is a big one. */
    static void boom(Sink s, V at, V floor, double r, Palette p, boolean big) {
        Vfx.explosion(s, at, p, big ? 2.4 : r >= 2.5 ? 2.0 : 1.3);
        if (floor != null) s.later(3, () -> Vfx.shockwave(s, floor, p, r + (big ? 2.5 : 0.6), big ? 7 : 5));
    }

    /** The lit fuse on a flying keg: sparks spitting off it, a wisp of smoke. */
    static void fuse(Sink s, V top, Palette p) {
        s.fling(Kind.SMALL_FLAME, top, new V(0, 0.03, 0), 0);
        s.trail(top, top.add(V.random(), 0.45).up(0.15), p.core(), 3);
        s.fling(Kind.SMOKE, top.up(0.1), new V(0, 0.02, 0), 0);
    }

    /** The keg striking the floor: a thud of dust and a little ring of air. */
    static void bounce(Sink s, V at, Palette p) {
        s.crumbs(at.up(0.05), 8, 0.2, p.edge());
        s.spawn(Kind.POOF, at, 3, 0.1, 0.02, 0);
        Vfx.pulse(s, at.up(0.05), V.UP, p, 0.9, 3);
    }

    /** A keg of the bombing dropping out of the air: streaks of fuse sparks falling with it. */
    static void drop(Sink s, V at, Palette p) {
        for (int i = 0; i < 4; i++) s.trail(at.up(4.6).add(V.random(), 0.15), at.up(0.4).add(V.random(), 0.2), i == 0 ? p.core() : p.body(), 3);
        s.fling(Kind.SMALL_FLAME, at.up(4.2), new V(0, -0.5, 0), 0);
    }
}
