package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 도박사 (gambler): a fan of glowing cards; every right click is a throw of the die, and everyone can read the die.
 * <ul>
 *   <li>passive 끗발: each kill takes the worst face off the next throw (up to two faces)</li>
 *   <li>active 주사위: a white die tumbles out in front and lands; its pips and a sign over it ("6 · 잭팟") say what
 *       happens, to whom, before it happens: 1 hurts the gambler, 2 hobbles a foe, 3 sends a card, 4 heals, 5 bursts
 *       round the gambler, 6 sends a big card and resets the cooldown</li>
 *   <li>ultimate 올인: a wheel of cards spins round the gambler for a second, a sign flicking 대박 / 쪽박 above, the
 *       whole reach marked on the ground; 대박 hits every foe in it and heals, 쪽박 costs the gambler (never to death)</li>
 * </ul>
 * Colour language: rose pink cards, white, gold for luck; grey for a bad throw.
 */
public final class Gambler extends Ability {

    private static final int ROSE = 0xE94E77, GOLD = 0xFFD54A, WHITE = 0xFFFFFF, GREY = 0x9E9E9E;
    /** The faces' names, as the sign over the die says them. */
    static final String[] FACE = {"", "꽝", "발목", "명중", "회복", "폭죽", "잭팟"};

    private int luck;

    /**
     * A throw (pure): r in 0..1, luck the faces taken off the bottom (0..5). The faces left are equally likely.
     */
    static int face(double r, int luck) {
        int low = 1 + Math.clamp(luck, 0, 5);
        int n = 7 - low;
        return low + (int) Math.min(n - 1, Math.floor(r * n));
    }

    /** A face that is bad for the gambler. */
    static boolean bad(int face) {
        return face <= 2;
    }

    // ------------------------------------------------------------------------------------------
    // The weapon: thrown cards
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Fx.soundVaried(ctx.player().getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.6f, 1.9f);
    }

    @Override
    public void bolt(Projectile shot) {
        shot.look(at -> card(at, ThreadLocalRandom.current().nextBoolean() ? Material.WHITE_CONCRETE : Material.PINK_CONCRETE, 1f)).spin(47)
                .trail(at -> Fx.dust(at, ROSE, 0.7f, 1, 0.02))
                .onEnd(at -> {
                    Fx.particle(at, Particle.CRIT, 4, 0.08, 0.15);
                    Fx.sound(at, Sound.BLOCK_WOOD_HIT, 0.35f, 1.9f);
                });
    }

    /** A card: a thin flat slab spinning flat like a thrown card. */
    private BlockDisplay card(Location at, Material face, float size) {
        BlockDisplay b = ctx.block(at, face.createBlockData(), 1f, true);
        float w = 0.28f * size, l = 0.4f * size;
        b.setTransformation(new Transformation(new Vector3f(-w / 2, -0.01f, -l / 2), new Quaternionf(), new Vector3f(w, 0.02f, l), new Quaternionf()));
        return b;
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.sound(at, Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 0.7f, 1.7f);
        Fx.dust(at, ROSE, 1f, 5, 0.2);
        Fx.particle(at, Particle.CRIT, 5, 0.2, 0.2);
    }

    @Override
    public void killed(LivingEntity victim) {
        if (luck >= p.integer("luck_max")) return;
        luck++;
        Player me = ctx.player();
        ctx.flash("<#ffd54a>끗발 +" + luck + " <gray>· 다음 주사위 " + face(0, luck) + "~6");
        Fx.sound(me.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.6f);
        Fx.dust(me.getLocation().add(0, 2.1, 0), GOLD, 1f, 8, 0.25);
    }

    // ------------------------------------------------------------------------------------------
    // 주사위
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        int face = face(ThreadLocalRandom.current().nextDouble(), luck);
        luck = 0;
        Location eye = me.getEyeLocation();
        Vector f = eye.getDirection().setY(0);
        if (f.lengthSquared() < 1e-6) f = new Vector(0, 0, 1);
        f.normalize();
        Location from = eye.clone().add(f.clone().multiply(0.6)).add(0, -0.3, 0);
        Location land = ctx.standAt(me.getLocation().add(f.clone().multiply(2.4)));
        if (land == null) land = me.getLocation().add(f.clone().multiply(1.2));
        land.add(0, 0.25, 0);
        int roll = p.ticks("die_roll_seconds");
        Fx.sound(eye, Sound.ENTITY_ITEM_FRAME_ROTATE_ITEM, 0.9f, 1.4f);
        BlockDisplay die = ctx.track(ctx.block(from, Material.WHITE_CONCRETE.createBlockData(), 0.5f, true), roll + 34);
        TextDisplay sign = MindCues.sign(ctx, land.clone().add(0, 0.9, 0), "<white><b>?", 1.4f, roll + 34, null, false);
        Location to = land.clone();
        Quaternionf spin = new Quaternionf();
        ctx.repeat(roll, 1, (task, i) -> {
            double t = (i + 1) / (double) roll;
            // a hop that bounces once: high arc, then a short skip
            double h = t < 0.65 ? Math.sin(t / 0.65 * Math.PI) * 0.9 : Math.sin((t - 0.65) / 0.35 * Math.PI) * 0.25;
            Location at = from.clone().add(to.clone().subtract(from).toVector().multiply(t));
            at.setY(from.getY() + (to.getY() - from.getY()) * Math.min(1, t / 0.65) + h);
            die.teleport(at);
            spin.rotateXYZ(0.9f, 0.5f, 0.7f);
            turn(die, i + 1 >= roll ? new Quaternionf() : new Quaternionf(spin), 0.5f);
            int shown = 1 + ThreadLocalRandom.current().nextInt(6);
            if (sign.isValid()) sign.text(dev.stsv.core.util.Text.mm("<gray><b>" + shown));
            if (h < 0.08 && i % 2 == 0) Fx.sound(at, Sound.BLOCK_BONE_BLOCK_HIT, 0.8f, 1.5f + (float) t * 0.4f);
        }).then(() -> landed(face, die, sign, to));
        return Result.ok();
    }

    private static void turn(BlockDisplay d, Quaternionf rot, float s) {
        if (!d.isValid()) return;
        Vector3f shift = new Quaternionf(rot).transform(new Vector3f(-s / 2, -s / 2, -s / 2));
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(1);
        d.setTransformation(new Transformation(shift, rot, new Vector3f(s), new Quaternionf()));
    }

    /** The die has stopped: pips on top, the sign, a beat, then what the face says. */
    private void landed(int face, BlockDisplay die, TextDisplay sign, Location at) {
        if (!die.isValid()) return;
        boolean good = !bad(face);
        int col = face == 6 ? GOLD : good ? ROSE : GREY;
        turn(die, new Quaternionf(), 0.5f);
        pips(face, at, good ? (face == 6 ? Material.GOLD_BLOCK : Material.RED_CONCRETE) : Material.BLACK_CONCRETE, 30);
        if (sign.isValid()) {
            sign.text(dev.stsv.core.util.Text.mm(String.format("<#%06x><b>%d</b> <white>%s", col, face, FACE[face])));
            MindCues.pop(ctx, sign, 1.6f);
        }
        Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_BELL, 1f, good ? 1.4f + face * 0.08f : 0.6f);
        Fx.dust(at.clone().add(0, 0.4, 0), col, 1.2f, 10, 0.25);
        if (face == 6) {
            Fx.sound(at, Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.5f);
            Fx.particle(at.clone().add(0, 0.6, 0), Particle.TOTEM_OF_UNDYING, 20, 0.3, 0.3);
        }
        ctx.later(6, () -> resolve(face, at));
    }

    /** Pips: small dots in the face's pattern on the die's top. */
    private void pips(int face, Location top, Material m, int ticks) {
        int[][] layout = {{}, {4}, {0, 8}, {0, 4, 8}, {0, 2, 6, 8}, {0, 2, 4, 6, 8}, {0, 2, 3, 5, 6, 8}};
        for (int k : layout[face]) {
            double dx = (k % 3 - 1) * 0.14, dz = (k / 3 - 1) * 0.14;
            BlockDisplay pip = ctx.track(ctx.block(top.clone().add(dx, 0.255, dz), m.createBlockData(), 1f, true), ticks);
            pip.setTransformation(new Transformation(new Vector3f(-0.045f, 0, -0.045f), new Quaternionf(), new Vector3f(0.09f, 0.01f, 0.09f), new Quaternionf()));
        }
    }

    private void resolve(int face, Location at) {
        Player me = ctx.player();
        if (!me.isValid()) return;
        switch (face) {
            case 1 -> {
                hurtSelf(p.num("face1_self_damage"));
                Fx.sound(me.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1f, 0.6f);
                Fx.particle(me.getLocation().add(0, 1, 0), Particle.SMOKE, 12, 0.3, 0.02);
            }
            case 2 -> {
                LivingEntity t = target();
                if (t == null) return;
                ctx.slow(t, p.ticks("face2_slow_seconds"), p.num("face2_slow") / 100.0);
                Fx.line(at.clone().add(0, 0.5, 0), t.getLocation().add(0, 0.3, 0), 0.3, GREY, 0.8f);
                Fx.sound(t.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 0.8f);
                Fx.dust(t.getLocation().add(0, 0.2, 0), ROSE, 1.2f, 10, 0.3);
            }
            case 3 -> fling(p.num("face3_damage"), 1f);
            case 4 -> {
                ctx.heal(p.num("face4_heal"));
                Fx.sound(me.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.9f);
                Fx.particle(me.getLocation().add(0, 1, 0), Particle.HEART, 5, 0.4, 0);
            }
            case 5 -> {
                double r = p.num("face5_radius");
                Location c = me.getLocation();
                Fx.shockwave(c.clone().add(0, 0.1, 0), r, ROSE);
                Fx.particle(c.clone().add(0, 1.2, 0), Particle.FIREWORK, 30, 0.4, 0.25);
                Fx.sound(c, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.2f, 1.2f);
                Fx.sound(c, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1.1f);
                for (LivingEntity t : ctx.enemiesNear(c, r)) {
                    ctx.damage(t, p.num("face5_damage"), Hit.Kind.ACTIVE);
                    Fx.dust(Ctx.middle(t), ROSE, 1.4f, 8, 0.3);
                    ctx.knock(t, c, 0.4, 0.25);
                }
            }
            default -> {
                fling(p.num("face6_damage"), 1.6f);
                ctx.later(1, () -> ctx.cooldown(0));
                ctx.flash("<#ffd54a><b>잭팟!</b> <gray>주사위 다시");
            }
        }
    }

    private LivingEntity target() {
        double range = p.num("target_range");
        LivingEntity t = ctx.enemyInSight(range, 0.8);
        return t != null ? t : ctx.nearestEnemy(ctx.player().getLocation(), range);
    }

    /** A big card thrown at the target (homing, readable in flight). */
    private void fling(double damage, float size) {
        Player me = ctx.player();
        LivingEntity t = target();
        if (t == null) {
            ctx.flash("<gray>받을 사람이 없음");
            return;
        }
        Location eye = me.getEyeLocation();
        Vector dir = Ctx.middle(t).toVector().subtract(eye.toVector());
        Fx.sound(eye, Sound.ITEM_BOOK_PAGE_TURN, 1f, 1.3f);
        Fx.sound(eye, Sound.ENTITY_ARROW_SHOOT, 0.6f, 1.6f);
        ctx.projectile(eye.clone().add(dir.clone().normalize().multiply(0.6)), dir).speed(1.5).homing(0.35).radius(0.5).range(p.num("target_range") + 6)
                .look(at -> card(at, size > 1.2f ? Material.GOLD_BLOCK : Material.PINK_CONCRETE, size * 1.5f)).spin(40)
                .trail(at -> {
                    Fx.dust(at, size > 1.2f ? GOLD : ROSE, 1.2f, 2, 0.05);
                    Fx.particle(at, Particle.END_ROD, 1, 0.02, 0);
                })
                .onHit((x, at) -> {
                    ctx.damageShot(x, damage, Hit.Kind.ACTIVE);
                    Fx.particle(at, Particle.FLASH, 1, 0, 0, size > 1.2f ? GOLD : ROSE);
                    Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 1.2f);
                    Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.6f);
                    Fx.hitStop(ctx, x, size > 1.2f ? 3 : 2, x.getLocation().toVector().subtract(me.getLocation().toVector()).setY(0).normalize().multiply(0.45).setY(0.25));
                })
                .launch();
    }

    /** The gambler pays: never below 1 health (a throw of the die never kills its thrower). */
    private void hurtSelf(double amount) {
        Player me = ctx.player();
        me.setHealth(Math.max(1, me.getHealth() - amount));
        me.playHurtAnimation(0);
        Fx.sound(me.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.8f, 1f);
    }

    // ------------------------------------------------------------------------------------------
    // 올인
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = me.getLocation();
        double r = p.num("allin_radius");
        int spin = p.ticks("allin_spin_seconds");
        boolean jackpot = ThreadLocalRandom.current().nextDouble() * 100 < p.num("allin_chance");
        ctx.telegraph(Shape.circle(r), c, spin).color(ROSE).quiet().then(() -> { });
        List<BlockDisplay> wheel = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            BlockDisplay b = ctx.track(ctx.block(c, (i % 2 == 0 ? Material.GOLD_BLOCK : Material.GRAY_CONCRETE).createBlockData(), 1f, true), spin + 24);
            b.setTransformation(new Transformation(new Vector3f(-0.22f, 0, -0.02f), new Quaternionf(), new Vector3f(0.44f, 0.62f, 0.04f), new Quaternionf()));
            wheel.add(b);
        }
        TextDisplay sign = MindCues.sign(ctx, me.getLocation().add(0, 2.7, 0), "<#ffd54a><b>대박", 1.8f, spin + 30, null, false);
        MindCues.follow(ctx, sign, me, 0.75, spin + 30);
        Fx.sound(c, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.2f, 0.8f);
        double[] turn = {0};
        ctx.repeat(spin, 1, (task, i) -> {
            double t = i / (double) spin;
            turn[0] += 0.55 * (1 - t) + 0.04;
            Location at = me.getLocation();
            for (int k = 0; k < wheel.size(); k++) {
                double a = turn[0] + Math.PI * 2 * k / wheel.size();
                Location w = at.clone().add(Math.cos(a) * 1.7, 1.0, Math.sin(a) * 1.7);
                w.setYaw((float) Math.toDegrees(-a));
                if (wheel.get(k).isValid()) wheel.get(k).teleport(w);
            }
            // the sign flicks slower and slower: tick, tick ... tick
            int gap = 1 + (int) (t * t * 6);
            if (i % gap == 0 && sign.isValid()) {
                boolean up = (i / gap) % 2 == 0;
                sign.text(dev.stsv.core.util.Text.mm(up ? "<#ffd54a><b>대박" : "<gray><b>쪽박"));
                Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.2f + (float) t);
            }
        }).then(() -> {
            for (BlockDisplay b : wheel) if (b.isValid()) b.remove();
            if (me.isValid()) allIn(jackpot, sign, r);
        });
        return Result.ok();
    }

    private void allIn(boolean jackpot, TextDisplay sign, double r) {
        Player me = ctx.player();
        Location c = me.getLocation();
        if (sign.isValid()) {
            sign.text(dev.stsv.core.util.Text.mm(jackpot ? "<#ffd54a><b>대박!" : "<gray><b>쪽박..."));
            MindCues.pop(ctx, sign, 2.2f);
        }
        if (jackpot) {
            Fx.sound(c, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.2f, 1.3f);
            Fx.sound(c, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1.2f, 1f);
            Fx.burst(c.clone().add(0, 1.4, 0), GOLD, 30, 0.25);
            Fx.particle(c.clone().add(0, 1.2, 0), Particle.TOTEM_OF_UNDYING, 60, 0.6, 0.6);
            ctx.heal(p.num("allin_heal"));
            for (LivingEntity t : ctx.enemiesNear(c, r)) {
                Location m = Ctx.middle(t);
                // a gold card falls on each of them from above: who was hit is plain to see
                ctx.repeat(5, 1, (task, i) -> Fx.dust(m.clone().add(0, 2.5 - i * 0.5, 0), i % 2 == 0 ? GOLD : WHITE, 1.4f, 3, 0.1)).then(() -> {
                    if (!t.isValid() || !ctx.isEnemy(t)) return;
                    ctx.damage(t, p.num("allin_damage"), Hit.Kind.ULTIMATE);
                    Fx.particle(Ctx.middle(t), Particle.FLASH, 1, 0, 0, GOLD);
                    Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.9f);
                    Fx.hitStop(ctx, t, 3, new Vector(0, 0.3, 0));
                });
            }
        } else {
            Fx.sound(c, Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.2f, 0.7f);
            ctx.later(5, () -> Fx.sound(c, Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.2f, 0.6f));
            ctx.later(10, () -> Fx.sound(c, Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.2f, 0.5f));
            Fx.particle(c.clone().add(0, 1.2, 0), Particle.LARGE_SMOKE, 30, 0.4, 0.02);
            Fx.dust(c.clone().add(0, 1, 0), GREY, 1.6f, 20, 0.5);
            hurtSelf(p.num("allin_loss"));
        }
    }
}
