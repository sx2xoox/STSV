package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Clone;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 환영술사 (illusion): a wand of trembling violet crystal; nobody is sure where its holder is. Every trick here is seen
 * by one viewer only (an enemy) and never moves a hit box: the real body is always where it is, spectators see the truth,
 * and every trick is short.
 * <ul>
 *   <li>passive 흔들림: now and then, the enemy who just hit them sees them stagger back from the blow, while the real
 *       one has slipped a step aside, unseen by that enemy for a blink</li>
 *   <li>active 환영 분산: every enemy sees a different copy of them run off a different way, and none of them sees the
 *       real one for a moment (attacking ends it)</li>
 *   <li>ultimate 분신 돌격: copies of them spring out at once, each running at a foe near and shattering on contact
 *       (seen by everyone: the caster is never fooled by their own trick)</li>
 * </ul>
 * Colour language: lilac, white, a deep violet haze; sounds come twice (an echo). The tricks' own sparkle is drawn
 * for the fooled viewer only (their copy's afterimages, its vanishing). While 흔들림 is ready, two lilac motes circle
 * the caster. Its own sounds: illusion.shimmer, .split, .mirage, .vanish.
 */
public final class Illusion extends Ability {

    private static final int LILAC = 0xCE93D8, WHITE = 0xFFFFFF, HAZE = 0x6A4C93;

    private final List<Clone> fakes = new ArrayList<>();
    private long shakeReady, blurUntil = Long.MIN_VALUE;
    private ToolsE fx;

    private ToolsE fx() {
        if (fx == null) fx = new ToolsE(ctx);
        return fx;
    }

    /** What only one viewer sees (an illusion's sparkle: the others, and spectators, never see it), capped as an active. */
    private Sink seen(Player v) {
        return Vfx.capped(new Sink() {
            private Location at(V p) {
                return new Location(v.getWorld(), p.x(), p.y(), p.z());
            }

            public void dust(V p, int from, int to, float size) {
                if (from == to) v.spawnParticle(Particle.DUST, at(p), 1, 0, 0, 0, 0, Fx.dust(from, size));
                else v.spawnParticle(Particle.DUST_COLOR_TRANSITION, at(p), 1, 0, 0, 0, 0,
                        new Particle.DustTransition(org.bukkit.Color.fromRGB(from), org.bukkit.Color.fromRGB(to), size));
            }

            public void spawn(Kind kind, V p, int count, double spread, double speed, int rgb) {
                if (kind == Kind.WITCH || kind == Kind.END_ROD || kind == Kind.CRIT)
                    v.spawnParticle(kind == Kind.WITCH ? Particle.WITCH : kind == Kind.CRIT ? Particle.CRIT : Particle.END_ROD, at(p), count, spread, spread, spread, speed);
            }

            public void trail(V p, V to, int rgb, int ticks) {
                v.spawnParticle(Particle.TRAIL, at(p), 1, 0, 0, 0, 0, new Particle.Trail(at(to), org.bukkit.Color.fromRGB(rgb), Math.max(1, ticks)));
            }

            public void crumbs(V p, int count, double spread, int rgb) {
            }

            public void sound(V p, String key, float volume, float pitch) {
                v.playSound(at(p), key, org.bukkit.SoundCategory.PLAYERS, volume, pitch);
            }

            public void later(int ticks, Runnable r) {
                if (ticks <= 0) r.run();
                else ctx.later(ticks, r);
            }

            public long now() {
                return ctx.now();
            }
        }, Vfx.ACTIVE_BUDGET);
    }

    /** A sound and its echo a moment later, softer and a little lower. */
    private void echo(Location at, Sound s, float volume, float pitch) {
        Fx.sound(at, s, volume, pitch);
        ctx.later(4, () -> Fx.sound(at, s, volume * 0.45f, pitch * 0.92f));
    }

    @Override
    public void swing() {
        echo(ctx.player().getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.3f, 1.8f);
        unblur();
    }

    @Override
    public void bolt(Projectile shot) {
        // a crystal shard standing up, twirling as it flies
        shot.look(at -> Models.show(ctx, at, "ability_fx_shard", Material.PURPLE_STAINED_GLASS, 0.32f)).spin(35)
                .trail(at -> {
                    Fx.dust(at, LILAC, 0.9f, 1, 0.03);
                    // its afterimages, a beat and two behind
                    ctx.later(3, () -> Fx.dust(at, WHITE, 0.6f, 1, 0.08));
                    ctx.later(6, () -> ToolsE.fade(at, LILAC, HAZE, 0.6f, 1, 0.1));
                })
                .onEnd(at -> {
                    Fx.dust(at, LILAC, 1f, 6, 0.2);
                    Fx.particle(at, Particle.WITCH, 3, 0.1, 0.02);
                    Fx.particle(at, Particle.END_ROD, 2, 0.08, 0.03);
                });
    }

    @Override
    public void dealt(Hit hit) {
        unblur();
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.particle(at, Particle.FLASH, 1, 0, 0, LILAC);
        Fx.dust(at, LILAC, 1.1f, 6, 0.25);
        Fx.particle(at, Particle.WITCH, 3, 0.15, 0.02);
        // the hit seen twice: a second, fainter burst a little off, a moment later
        ctx.later(3, () -> ToolsE.fade(at.clone().add(0.25, 0.15, 0.25), WHITE, HAZE, 0.9f, 4, 0.2));
        echo(at, Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.6f, 1.5f);
        Fx.sound(at, "illusion.shimmer", 0.3f, 1.4f);
    }

    /** Every enemy player in the match (who can be fooled); none in practice (the owner is never fooled). */
    private List<Player> viewers() {
        List<Player> out = new ArrayList<>();
        for (Player o : ctx.audience()) if (!o.equals(ctx.player()) && ctx.isEnemy(o)) out.add(o);
        return out;
    }

    /** Where a fake can stand a step on from at going dir, or null. */
    private Location step(Location at, Vector dir) {
        Location to = ctx.standAt(at.clone().add(dir));
        if (to == null || Math.abs(to.getY() - at.getY()) > 1.1 || !ctx.host().inArena(to)) return null;
        return to;
    }

    // ------------------------------------------------------------------------------------------
    // 흔들림
    // ------------------------------------------------------------------------------------------

    @Override
    public void taken(Hit hit) {
        if (!(hit.by() instanceof Player by) || !ctx.isEnemy(by) || ctx.now() < shakeReady) return;
        if (ThreadLocalRandom.current().nextDouble(100) >= p.num("shake_chance")) return;
        shakeReady = ctx.now() + p.ticks("shake_cooldown");
        Player me = ctx.player();
        Location at = me.getLocation();
        Vector away = at.toVector().subtract(by.getLocation().toVector()).setY(0);
        if (away.lengthSquared() < 1e-4) away = at.getDirection().setY(0);
        if (away.lengthSquared() < 1e-4) away = new Vector(0, 0, 1);
        away.normalize();
        Vector side = new Vector(-away.getZ(), 0, away.getX()).multiply(ThreadLocalRandom.current().nextBoolean() ? 1 : -1);
        int life = p.ticks("shake_seconds");
        // the one who hit sees "me" reel back from the blow...
        Clone fake = ctx.clone(me, at).onlyFor(List.of(by)).life(life + 6).spawn();
        ctx.hideFrom(by, me, life);
        Vector back = away.clone();
        ctx.repeat(life, 1, (task, i) -> {
            if (!fake.alive()) return;
            Location now = fake.location();
            Location next = step(now, back.clone().multiply(0.16 - i * 0.008).add(side.clone().multiply(0.04 * Math.sin(i * 0.9))));
            if (next == null) return;
            next.setYaw(at.getYaw() + (float) (12 * Math.sin(i * 0.8)));
            next.setPitch(18);
            fake.move(next);
        }).then(() -> fake.remove(false));
        // ...while the real one has slipped a step aside
        Location aside = ctx.blinkSpot(at, side, p.num("shake_step"), false);
        if (aside == null) aside = ctx.blinkSpot(at, side.clone().multiply(-1), p.num("shake_step"), false);
        if (aside != null) {
            aside.setYaw(at.getYaw());
            aside.setPitch(at.getPitch());
            ctx.teleport(me, aside);
        }
        echo(at, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.8f, 1.2f);
        Fx.sound(at, "illusion.shimmer", 0.9f, 1f);
        Vfx.pulse(VfxWorld.active(ctx), VfxWorld.v(at).up(0.15), V.UP, ctx.spec().palette(), 1.2, 3);
        // the blow lands on glass: for the one who hit, shards of light fly off the reeling copy
        Vfx.strike(seen(by), VfxWorld.v(at).up(1.1), VfxWorld.v(Ctx.middle(by)), ctx.spec().palette(), 1);
    }

    // ------------------------------------------------------------------------------------------
    // 환영 분산
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location at = me.getLocation();
        int ticks = p.ticks("scatter_seconds");
        double speed = p.num("scatter_speed") / 20.0;
        List<Player> viewers = viewers();
        List<Player> shownTo = viewers;
        if (viewers.isEmpty()) ctx.flash("<#ce93d8>환영 분산 <gray>· 적 플레이어에게만 보입니다");
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int k = 0; k < shownTo.size(); k++) {
            Player v = shownTo.get(k);
            Vector dir = v.equals(me) ? at.getDirection().setY(0) : at.toVector().subtract(v.getLocation().toVector()).setY(0);
            if (dir.lengthSquared() < 1e-4) dir = new Vector(1, 0, 0);
            double angle = Math.toRadians((k - (shownTo.size() - 1) / 2.0) * 55 + rnd.nextDouble(-25, 25));
            Vector run = turn(dir.normalize(), angle);
            Clone c = ctx.clone(me, at).onlyFor(List.of(v)).life(ticks + 10).spawn();
            fakes.add(c);
            run(c, run, speed, ticks, v);
        }
        for (Player v : viewers) ctx.hideFrom(v, me, ticks);
        if (!viewers.isEmpty()) blurUntil = ctx.now() + ticks;
        echo(at, Sound.ENTITY_ILLUSIONER_CAST_SPELL, 1f, 1.3f);
        Fx.sound(at, "illusion.split", 1.3f, 1f);
        Fx.sound(at, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1f, 0.9f);
        mirage(VfxWorld.active(ctx), VfxWorld.v(at), VfxWorld.v(me.getEyeLocation().add(at.getDirection().multiply(4))), ctx.spec().palette(), 3);
        // the real one is only a shimmer in the air while it lasts
        ctx.repeat(ticks / 4, 4, (task, i) -> {
            if (ctx.now() >= blurUntil) return;
            Fx.dust(me.getLocation().add(0, 1, 0), i % 2 == 0 ? LILAC : WHITE, 0.6f, 2, 0.35);
        });
        return Result.ok();
    }

    private static Vector turn(Vector v, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new Vector(v.getX() * c - v.getZ() * s, 0, v.getX() * s + v.getZ() * c);
    }

    /** A fake running off along dir (turning aside at walls), its afterimages and its end seen by viewer only. */
    private void run(Clone c, Vector dir, double speed, int ticks, Player viewer) {
        Vector[] way = {dir.clone()};
        Sink s = seen(viewer);
        Location[] last = {c.location()};
        ctx.repeat(ticks, 1, (task, i) -> {
            if (!c.alive()) return;
            Location now = c.location();
            // a sharp afterimage streak behind it every few steps, for its viewer
            if (i % 6 == 5) {
                Vfx.dash(s, VfxWorld.v(last[0]), VfxWorld.v(now), ctx.spec().palette(), 1.8);
                last[0] = now.clone();
            }
            Location next = step(now, way[0].clone().multiply(speed));
            if (next == null) {
                way[0] = turn(way[0], ThreadLocalRandom.current().nextBoolean() ? 1.1 : -1.1);
                return;
            }
            next.setDirection(way[0]);
            next.setPitch(0);
            c.move(next);
        }).then(() -> {
            if (c.alive()) vanish(viewer, c.location());
            c.remove(false);
            fakes.remove(c);
        });
    }

    /** A copy gone, for its viewer: a pop of violet glass and its echo. */
    private void vanish(Player viewer, Location at) {
        if (!viewer.isOnline() || !viewer.getWorld().equals(at.getWorld())) return;
        gone(seen(viewer), VfxWorld.v(at), VfxWorld.v(viewer.getEyeLocation()), ctx.spec().palette());
        viewer.playSound(at, "stsv:ability.illusion.vanish", org.bukkit.SoundCategory.PLAYERS, 0.9f, 1f);
        viewer.playSound(at, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, org.bukkit.SoundCategory.PLAYERS, 0.5f, 1.6f);
    }

    private void unblur() {
        if (ctx.now() >= blurUntil) return;
        blurUntil = Long.MIN_VALUE;
        ctx.host().illusions().release(ctx.owner());
        for (Clone c : new ArrayList<>(fakes)) c.remove(false);
        fakes.clear();
        Location l = ctx.player().getLocation();
        gone(VfxWorld.active(ctx), VfxWorld.v(l), VfxWorld.v(l).up(1.6).add(VfxWorld.v(l.getDirection()), 3), ctx.spec().palette());
        Fx.sound(ctx.player().getLocation(), "illusion.vanish", 0.9f, 0.8f);
        echo(ctx.player().getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.6f, 1.6f);
    }

    // ------------------------------------------------------------------------------------------
    // 모두가 나
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location at = me.getLocation();
        List<LivingEntity> foes = ctx.enemiesNear(Ctx.middle(me), p.num("all_range"));
        foes.removeIf(t -> ctx.host().decoys().decoy(t) != null);
        if (foes.isEmpty()) return Result.fail("가까이 적이 없음");
        foes.sort(java.util.Comparator.comparingDouble(t -> t.getLocation().distanceSquared(at)));
        int n = p.integer("all_copies"), life = p.ticks("all_seconds");
        double speed = p.num("all_speed") / 20.0;
        Sink s = VfxWorld.ult(ctx);
        Palette pal = ctx.spec().palette();
        for (int k = 0; k < n; k++) {
            LivingEntity t = foes.get(k % foes.size());
            Vector side = turn(at.getDirection().setY(0).normalize(), Math.PI * 2 * k / n).multiply(1.2);
            Location from = ctx.standAt(at.clone().add(side));
            if (from == null) from = at.clone();
            boolean[] done = {false};
            Clone c = ctx.clone(me, from).glow(LILAC).life(life + 2).onHit((by, kind) -> done[0] = true).spawn();
            fakes.add(c);
            ctx.repeat(life, 1, (task, i) -> {
                if (!c.alive() || done[0]) {
                    task.cancel();
                    return;
                }
                Location now = c.location();
                Vector to = t.getLocation().toVector().subtract(now.toVector()).setY(0);
                if (!t.isValid() || !ctx.isEnemy(t) || to.lengthSquared() < 1.6 * 1.6) {
                    done[0] = true;
                    task.cancel();
                    return;
                }
                Location next = step(now, to.normalize().multiply(speed));
                if (next == null) return;
                next.setDirection(to);
                next.setPitch(0);
                c.move(next);
                chase(s, VfxWorld.v(now), VfxWorld.v(next), pal);
            }).then(() -> shatter(s, c, done[0]));
        }
        echo(at, Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, 1.5f, 1f);
        Fx.sound(at, "illusion.mirage", 1.6f, 1f);
        mirage(s, VfxWorld.v(at), VfxWorld.v(me.getEyeLocation().add(at.getDirection().multiply(4))), pal, 4);
        return Result.ok();
    }

    /** A copy breaks: on a foe (or struck) it bursts in violet glass and hurts whoever is close; run out, it just fades. */
    private void shatter(Sink s, Clone c, boolean burst) {
        if (!c.alive()) return;
        Location at = c.location(), mid = at.clone().add(0, 1, 0);
        c.remove(true);
        fakes.remove(c);
        if (!burst) {
            gone(s, VfxWorld.v(at), VfxWorld.v(ctx.player().getEyeLocation()), ctx.spec().palette());
            return;
        }
        double r = p.num("all_radius");
        burst(s, VfxWorld.v(mid), VfxWorld.v(ctx.player().getEyeLocation()), ctx.spec().palette(), r);
        fx().scatter(mid, "ability_fx_shard", Material.PURPLE_STAINED_GLASS, 5, 1.6, 0.5f, 0.6, 7);
        echo(at, Sound.BLOCK_GLASS_BREAK, 1f, 1.3f);
        Fx.sound(at, "illusion.vanish", 1f, 1f);
        for (LivingEntity t : ctx.enemiesNear(mid, r)) {
            ctx.damage(t, p.num("all_damage"), Hit.Kind.ULTIMATE);
            ctx.knock(t, at, 0.4, 0.25);
        }
    }

    @Override
    public void tick(long now) {
        // 흔들림 ready: two lilac motes circling the waist, one a beat behind the other (an echo of it)
        if (now < shakeReady || now % 3 != 0 || ctx.now() < blurUntil) return;
        Location c = ctx.player().getLocation().add(0, 0.9, 0);
        double a = now * 0.21;
        Fx.dust(c.clone().add(Math.cos(a) * 0.7, 0.15 * Math.sin(a * 1.5), Math.sin(a) * 0.7), LILAC, 0.6f, 1, 0);
        Fx.dust(c.clone().add(Math.cos(a - 0.6) * 0.7, 0.15 * Math.sin((a - 0.6) * 1.5), Math.sin(a - 0.6) * 0.7), WHITE, 0.4f, 1, 0);
    }

    @Override
    public void end() {
        for (Clone c : fakes) c.remove(true);
        fakes.clear();
        if (fx != null) fx.restore();
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: drawn through a sink, so a test draws them as the match does)
    // ------------------------------------------------------------------------------------------

    /** The split (and 모두가 나): a ring of lilac air off the floor, the body breaking into glints for a blink. */
    static void mirage(Sink s, V feet, V eye, Palette p, double r) {
        s.spawn(Kind.FLASH, feet.up(1), 1, 0, 0, p.body());
        Vfx.pulse(s, feet.up(0.15), V.UP, p, r, 5);
        s.later(1, () -> Vfx.pulse(s, feet.up(1.1), V.UP, p, r * 0.6, 4));
        Vfx.sparkle(s, feet.up(1), eye, p, 0.8, 8);
    }

    /** A copy gone: a pop of glints, a few motes floating off. */
    static void gone(Sink s, V feet, V eye, Palette p) {
        Vfx.sparkle(s, feet.up(1), eye, p, 0.6, 6);
        s.spawn(Kind.WITCH, feet.up(1), 6, 0.3, 0.02, 0);
        for (int i = 0; i < 6; i++) {
            V o = feet.up(0.4 + Math.random() * 1.4).add(V.random().flat(), 0.3);
            s.trail(o, o.up(0.8).add(V.random(), 0.3), i % 2 == 0 ? p.body() : p.edge(), 10);
        }
    }

    /** A copy running at a foe (from at to next this tick): a smear of lilac left behind its body. */
    static void chase(Sink s, V at, V next, Palette p) {
        V back = at.sub(next);
        for (int i = 0; i < 4; i++) {
            V o = at.up(0.3 + 0.45 * i).add(V.random(), 0.1);
            s.trail(o, o.add(back, 2.5), i == 2 ? p.core() : p.body(), 5);
        }
    }

    /** A copy bursts on a foe: violet glass and light flying out, glints, a ring off the floor. */
    static void burst(Sink s, V mid, V eye, Palette p, double r) {
        Vfx.strike(s, mid, eye, p, 1.6);
        s.later(1, () -> Vfx.pulse(s, mid.up(-0.85), V.UP, p, r, 4));
        s.later(1, () -> Vfx.sparkle(s, mid, eye, p, r * 0.4, 8));
    }
}
