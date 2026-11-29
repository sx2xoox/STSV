package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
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
 * Colour language: rose pink cards, white, gold for luck; grey for a bad throw. Pack models: ability_fx_card (_gold),
 * ability_fx_die (its faces on the model: DIE_UP), ability_fx_coin; pack sounds gambler.roll / land / jackpot / bust / wheel.
 */
public final class Gambler extends Ability {

    private static final int ROSE = 0xE94E77, GOLD = 0xFFD54A, WHITE = 0xFFFFFF, GREY = 0x9E9E9E;
    /** The faces' names, as the sign over the die says them. */
    static final String[] FACE = {"", "꽝", "발목", "명중", "회복", "폭죽", "잭팟"};

    /** Where each face of ability_fx_die points in display space (models/ability_weapons_d.py): 1 up, 6 down, ... */
    private static final Vector3f[] DIE_UP = {null, new Vector3f(0, 1, 0), new Vector3f(0, 0, 1), new Vector3f(-1, 0, 0),
            new Vector3f(1, 0, 0), new Vector3f(0, 0, -1), new Vector3f(0, -1, 0)};
    private static final float DIE = 0.9f;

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
        Location at = ctx.player().getLocation();
        Fx.soundVaried(at, Sound.ITEM_BOOK_PAGE_TURN, 0.6f, 1.9f);
        Fx.soundVaried(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.2f, 2f);
    }

    @Override
    public void bolt(Projectile shot) {
        boolean gold = luck > 0 && ThreadLocalRandom.current().nextInt(3) == 0;
        Location eye = ctx.player().getEyeLocation().add(ctx.player().getEyeLocation().getDirection().multiply(0.7));
        Fx.dust(eye, ROSE, 0.8f, 3, 0.08);
        shot.look(at -> card(at, gold, 1f)).spin(47)
                .trail(at -> {
                    MindCues.fade(at, gold ? GOLD : ROSE, WHITE, 0.8f, 1, 0.03);
                    if (ctx.now() % 3 == 0) Fx.particle(at, Particle.WAX_OFF, 1, 0.05, 0);
                })
                .onEnd(at -> {
                    Fx.particle(at, Particle.CRIT, 5, 0.1, 0.2);
                    MindCues.fade(at, ROSE, GREY, 0.7f, 3, 0.12);
                    Fx.sound(at, Sound.BLOCK_WOOD_HIT, 0.35f, 1.9f);
                });
    }

    /** A playing card (the pack's model, a pink or white slab without it), standing up, spun flat by the shot. */
    private Display card(Location at, boolean gold, float size) {
        Location l = at.clone();
        l.setPitch(0);
        ItemDisplay d = ctx.sprite(l, "model/" + (gold ? "ability_fx_card_gold" : "ability_fx_card"), gold ? Material.GOLD_BLOCK : Material.PINK_CONCRETE,
                size, Display.Billboard.FIXED, true);
        d.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotateX((float) Math.toRadians(-90)), new Vector3f(size), new Quaternionf()));
        return d;
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.sound(at, Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 0.7f, 1.7f);
        Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 1.8f);
        MindCues.fade(at, WHITE, ROSE, 1.1f, 6, 0.2);
        Fx.particle(at, Particle.ENCHANTED_HIT, 6, 0.2, 0.2);
        Fx.particle(at, Particle.CRIT, 4, 0.2, 0.2);
    }

    @Override
    public void killed(LivingEntity victim) {
        if (luck >= p.integer("luck_max")) return;
        luck++;
        Player me = ctx.player();
        ctx.flash("<#ffd54a>끗발 +" + luck + " <gray>· 다음 주사위 " + face(0, luck) + "~6");
        Fx.sound(me.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.6f);
        Fx.sound(me.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.4f);
        MindCues.chunks(ctx, Ctx.middle(victim), "ability_fx_coin", Material.GOLD_NUGGET, 0.45f, 3, 0.18, 14);
        MindCues.helix(me.getLocation(), 0.6, 2.2, 1.5, 18, GOLD, 0.9f, 0);
    }

    /** 끗발 shows: one gold mote per face struck off, circling the gambler's head. */
    @Override
    public void tick(long now) {
        if (luck <= 0 || now % 3 != 0) return;
        Player me = ctx.player();
        Location c = me.getLocation().add(0, 2.15, 0);
        for (int k = 0; k < luck; k++) {
            double a = now * 0.18 + Math.PI * 2 * k / luck;
            MindCues.fade(c.clone().add(Math.cos(a) * 0.45, Math.sin(now * 0.1 + k) * 0.06, Math.sin(a) * 0.45), GOLD, WHITE, 0.8f, 1, 0);
        }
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
        Location floor = land.clone();
        land.add(0, DIE / 2 * 0.375 + 0.02, 0);
        int roll = p.ticks("die_roll_seconds");
        // the wind-up: the flick of the wrist, the rattle, a rose glint where it leaves the hand
        MindCues.sound(eye, "gambler.roll", 1f, 1f, Sound.ENTITY_ITEM_FRAME_ROTATE_ITEM, 0.9f, 1.4f);
        MindCues.fade(from, WHITE, ROSE, 1f, 6, 0.1);
        Location start = from.clone();
        start.setYaw(0);
        start.setPitch(0);
        ItemDisplay die = MindCues.model(ctx, start, "ability_fx_die", Material.WHITE_CONCRETE, DIE, roll + 40);
        // where it will come down: a faint rose ring on the floor
        Fx.ring(floor.clone().add(0, 0.08, 0), 0.45, 14, ROSE, 0.7f);
        TextDisplay sign = MindCues.sign(ctx, land.clone().add(0, 1.0, 0), "<white><b>?", 1.4f, roll + 40, null, false);
        Location to = land.clone();
        Quaternionf spin = new Quaternionf();
        ctx.repeat(roll, 1, (task, i) -> {
            double t = (i + 1) / (double) roll;
            // a hop that bounces once: high arc, then a short skip
            double h = t < 0.65 ? Math.sin(t / 0.65 * Math.PI) * 0.9 : Math.sin((t - 0.65) / 0.35 * Math.PI) * 0.25;
            Location at = from.clone().add(to.clone().subtract(from).toVector().multiply(t));
            at.setY(from.getY() + (to.getY() - from.getY()) * Math.min(1, t / 0.65) + h);
            at.setYaw(0);
            at.setPitch(0);
            if (die.isValid()) die.teleport(at);
            spin.rotateXYZ(0.9f, 0.5f, 0.7f);
            if (i + 1 < roll) Models.pose(die, new Vector3f(), new Quaternionf(spin), DIE, 1);
            MindCues.fade(at, ROSE, WHITE, 0.6f, 1, 0.05);
            int shown = 1 + ThreadLocalRandom.current().nextInt(6);
            if (sign.isValid()) sign.text(dev.stsv.core.util.Text.mm("<gray><b>" + shown));
            if (h < 0.08 && i % 2 == 0) {
                Fx.sound(at, Sound.BLOCK_BONE_BLOCK_HIT, 0.8f, 1.5f + (float) t * 0.4f);
                MindCues.debris(at, 4, 0.15);
            }
        }).then(() -> landed(face, die, sign, to));
        return Result.ok();
    }

    /** The die has stopped: the face up, the sign, a beat, then what the face says. */
    private void landed(int face, ItemDisplay die, TextDisplay sign, Location at) {
        if (!die.isValid()) return;
        boolean good = !bad(face);
        int col = face == 6 ? GOLD : good ? ROSE : GREY;
        // the rolled face turned up (with a last quarter-turn of yaw: it settles, it does not snap)
        Quaternionf up = new Quaternionf().rotationTo(DIE_UP[face], new Vector3f(0, 1, 0));
        float yaw = (float) ThreadLocalRandom.current().nextDouble(Math.PI * 2);
        Models.pose(die, new Vector3f(), new Quaternionf().rotateY(yaw + 0.6f).mul(up), DIE * 1.12f, 2);
        ctx.later(2, () -> Models.pose(die, new Vector3f(), new Quaternionf().rotateY(yaw).mul(up), DIE, 3));
        if (sign.isValid()) MindCues.punch(ctx, sign, String.format("<#%06x><b>%d</b> <white>%s", col, face, FACE[face]), 1.6f);
        MindCues.sound(at, "gambler.land", 1f, good ? 1f + face * 0.03f : 0.85f, Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, good ? 1.4f + face * 0.08f : 0.6f);
        Fx.particle(at.clone().add(0, 0.2, 0), Particle.FLASH, 1, 0, 0, col);
        MindCues.wave(ctx, at.clone().add(0, -0.15, 0), 0.2, 1.3, 4, col, WHITE, 1f);
        MindCues.debris(at, 8, 0.25);
        MindCues.fade(at.clone().add(0, 0.4, 0), WHITE, col, 1.2f, 10, 0.25);
        if (face == 6) {
            MindCues.sound(at, "gambler.jackpot", 1f, 1f, Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.5f);
            Fx.particle(at.clone().add(0, 0.6, 0), Particle.TOTEM_OF_UNDYING, 20, 0.3, 0.3);
            MindCues.chunks(ctx, at.clone().add(0, 0.4, 0), "ability_fx_coin", Material.GOLD_NUGGET, 0.4f, 6, 0.16, 16);
        } else if (face == 1) {
            MindCues.sound(at, "gambler.bust", 0.7f, 1.3f, null, 0, 0);
            Fx.particle(at.clone().add(0, 0.3, 0), Particle.SMOKE, 8, 0.15, 0.02);
        }
        ctx.later(6, () -> resolve(face, at));
        ctx.later(18, () -> MindCues.vanish(ctx, die, 6));
    }

    private void resolve(int face, Location at) {
        Player me = ctx.player();
        if (!me.isValid()) return;
        switch (face) {
            case 1 -> {
                hurtSelf(p.num("face1_self_damage"));
                Location c = me.getLocation().add(0, 1, 0);
                Fx.sound(me.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1f, 0.6f);
                Fx.particle(c, Particle.SMOKE, 12, 0.3, 0.02);
                MindCues.fade(c, GREY, 0x303030, 1.3f, 12, 0.35);
                // a grey card falls on the gambler and crumples
                ItemDisplay bad = MindCues.model(ctx, me.getLocation().add(0, 3, 0), "ability_fx_card", Material.GRAY_CONCRETE, 1.4f, 14);
                Models.glide(bad, me.getLocation().add(0, 1.2, 0), 5);
                ctx.later(6, () -> MindCues.vanish(ctx, bad, 5));
                MindCues.aura(ctx, me, GREY, 0x303030, 30);
            }
            case 2 -> {
                LivingEntity t = target();
                if (t == null) return;
                int slow = p.ticks("face2_slow_seconds");
                ctx.slow(t, slow, p.num("face2_slow") / 100.0);
                MindCues.fadeLine(at.clone().add(0, 0.5, 0), t.getLocation().add(0, 0.3, 0), 0.25, ROSE, GREY, 0.9f);
                Fx.sound(t.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 0.8f);
                Fx.sound(t.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.35f, 1.6f);
                MindCues.impact(ctx, t.getLocation().add(0, 0.3, 0), ROSE, GREY, 0);
                // a shackle of rose at their ankles for as long as it holds
                ctx.repeat(slow / 4, 4, (task, i) -> {
                    if (!t.isValid()) {
                        task.cancel();
                        return;
                    }
                    Fx.ring(t.getLocation().add(0, 0.2, 0), 0.5, 10, i % 2 == 0 ? ROSE : GREY, 0.8f);
                });
            }
            case 3 -> fling(p.num("face3_damage"), 1f);
            case 4 -> {
                ctx.heal(p.num("face4_heal"));
                Location c = me.getLocation();
                Fx.sound(c, Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.9f);
                Fx.sound(c, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.4f);
                Fx.particle(c.clone().add(0, 1, 0), Particle.HEART, 5, 0.4, 0);
                MindCues.helix(c, 0.7, 2.2, 2, 28, ROSE, 1f, 0);
                ctx.later(3, () -> MindCues.helix(me.getLocation(), 0.55, 2.2, 2, 20, WHITE, 0.7f, Math.PI / 2));
                MindCues.aura(ctx, me, ROSE, WHITE, 30);
            }
            case 5 -> {
                double r = p.num("face5_radius");
                Location c = me.getLocation();
                Fx.particle(c.clone().add(0, 1, 0), Particle.FLASH, 1, 0, 0, ROSE);
                MindCues.wave(ctx, c.clone().add(0, 0.15, 0), 0.5, r, 6, ROSE, WHITE, 1.4f);
                MindCues.debris(c, 16, 0.8);
                Fx.particle(c.clone().add(0, 1.2, 0), Particle.FIREWORK, 30, 0.4, 0.25);
                Fx.sound(c, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.2f, 1.2f);
                Fx.sound(c, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1.1f);
                Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.4f, 1.7f);
                MindCues.chunks(ctx, c.clone().add(0, 1.2, 0), "ability_fx_card", Material.PINK_CONCRETE, 0.8f, 6, 0.22, 16);
                Fx.shakeAround(c, r, ctx.audience());
                for (LivingEntity t : ctx.enemiesNear(c, r)) {
                    ctx.damage(t, p.num("face5_damage"), Hit.Kind.ACTIVE);
                    MindCues.impact(ctx, Ctx.middle(t), ROSE, WHITE, 1);
                    ctx.knock(t, c, 0.4, 0.25);
                }
            }
            default -> {
                fling(p.num("face6_damage"), 1.6f);
                ctx.later(1, () -> ctx.cooldown(0));
                ctx.flash("<#ffd54a><b>잭팟!</b> <gray>주사위 다시");
                MindCues.aura(ctx, me, GOLD, WHITE, 40);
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
        boolean gold = size > 1.2f;
        int col = gold ? GOLD : ROSE;
        Location eye = me.getEyeLocation();
        Vector dir = Ctx.middle(t).toVector().subtract(eye.toVector());
        Fx.sound(eye, Sound.ITEM_BOOK_PAGE_TURN, 1f, 1.3f);
        Fx.sound(eye, Sound.ENTITY_ARROW_SHOOT, 0.6f, 1.6f);
        Fx.sound(eye, Sound.ITEM_TRIDENT_THROW, 0.6f, gold ? 1.2f : 1.6f);
        MindCues.fade(eye.clone().add(dir.clone().normalize().multiply(0.8)), WHITE, col, 1.2f, 8, 0.15);
        ctx.projectile(eye.clone().add(dir.clone().normalize().multiply(0.6)), dir).speed(1.5).homing(0.35).radius(0.5).range(p.num("target_range") + 6)
                .look(at -> card(at, gold, size * 1.9f)).spin(40)
                .trail(at -> {
                    MindCues.fade(at, col, WHITE, 1.3f, 2, 0.06);
                    Fx.particle(at, Particle.END_ROD, 1, 0.02, 0);
                    if (gold) Fx.particle(at, Particle.WAX_OFF, 1, 0.1, 0);
                })
                .onHit((x, at) -> {
                    ctx.damageShot(x, damage, Hit.Kind.ACTIVE);
                    MindCues.impact(ctx, at, col, WHITE, gold ? 2 : 1);
                    Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 1.2f);
                    Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.6f);
                    Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.8f, gold ? 0.8f : 1.1f);
                    MindCues.chunks(ctx, at, gold ? "ability_fx_card_gold" : "ability_fx_card", gold ? Material.GOLD_BLOCK : Material.PINK_CONCRETE,
                            0.6f, gold ? 5 : 3, 0.18, 12);
                    if (gold) MindCues.chunks(ctx, at, "ability_fx_coin", Material.GOLD_NUGGET, 0.4f, 4, 0.2, 14);
                    Fx.hitStop(ctx, x, gold ? 4 : 2, x.getLocation().toVector().subtract(me.getLocation().toVector()).setY(0).normalize().multiply(0.45).setY(0.25));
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
        List<ItemDisplay> wheel = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            ItemDisplay b = MindCues.model(ctx, c.clone().add(0, 1, 0), i % 2 == 0 ? "ability_fx_card_gold" : "ability_fx_card",
                    i % 2 == 0 ? Material.GOLD_BLOCK : Material.GRAY_CONCRETE, 0.01f, spin + 24);
            wheel.add(b);
            ctx.later(1 + i / 2, () -> Models.pose(b, new Vector3f(), new Quaternionf(), 2.2f, 4));
        }
        TextDisplay sign = MindCues.sign(ctx, me.getLocation().add(0, 2.7, 0), "<#ffd54a><b>대박", 1.8f, spin + 30, null, false);
        MindCues.follow(ctx, sign, me, 0.75, spin + 30);
        MindCues.sound(c, "gambler.wheel", 1.2f, 1f, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.2f, 0.8f);
        MindCues.signature(ctx, c, Math.min(r, 10), ROSE, 0);
        double[] turn = {0};
        ctx.repeat(spin, 1, (task, i) -> {
            double t = i / (double) spin;
            turn[0] += 0.55 * (1 - t) + 0.04;
            Location at = me.getLocation();
            for (int k = 0; k < wheel.size(); k++) {
                double a = turn[0] + Math.PI * 2 * k / wheel.size();
                Location w = at.clone().add(Math.cos(a) * 1.8, 1.1, Math.sin(a) * 1.8);
                w.setYaw((float) Math.toDegrees(a) - 90);     // face out from the gambler
                w.setPitch(0);
                if (wheel.get(k).isValid()) wheel.get(k).teleport(w);
            }
            // a rose and gold rim of light under the wheel, turning with it
            if (i % 2 == 0) for (int k = 0; k < 8; k++) {
                double a = -turn[0] + Math.PI * 2 * k / 8;
                Fx.dust(at.clone().add(Math.cos(a) * 1.8, 0.15, Math.sin(a) * 1.8), k % 2 == 0 ? GOLD : ROSE, 1f, 1, 0);
            }
            // the sign flicks slower and slower: tick, tick ... tick
            int gap = 1 + (int) (t * t * 6);
            if (i % gap == 0 && sign.isValid()) {
                boolean up = (i / gap) % 2 == 0;
                sign.text(dev.stsv.core.util.Text.mm(up ? "<#ffd54a><b>대박" : "<gray><b>쪽박"));
                Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.2f + (float) t);
            }
        }).then(() -> {
            if (me.isValid()) allIn(jackpot, sign, r, wheel);
            else for (ItemDisplay b : wheel) if (b.isValid()) b.remove();
        });
        return Result.ok();
    }

    private void allIn(boolean jackpot, TextDisplay sign, double r, List<ItemDisplay> wheel) {
        Player me = ctx.player();
        Location c = me.getLocation();
        if (sign.isValid()) MindCues.punch(ctx, sign, jackpot ? "<#ffd54a><b>대박!" : "<gray><b>쪽박...", 2.2f);
        if (jackpot) {
            // the wheel's cards fly out like a burst fan
            for (int k = 0; k < wheel.size(); k++) {
                ItemDisplay b = wheel.get(k);
                if (!b.isValid()) continue;
                double a = Math.PI * 2 * k / wheel.size();
                Models.glide(b, c.clone().add(Math.cos(a) * 4.5, 2.6, Math.sin(a) * 4.5), 6);
                ctx.later(5, () -> MindCues.vanish(ctx, b, 5));
            }
            MindCues.sound(c, "gambler.jackpot", 1.4f, 1f, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.3f);
            Fx.sound(c, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1.2f, 1f);
            Fx.burst(c.clone().add(0, 1.4, 0), GOLD, 30, 0.25);
            Fx.particle(c.clone().add(0, 1.2, 0), Particle.TOTEM_OF_UNDYING, 60, 0.6, 0.6);
            MindCues.wave(ctx, c.clone().add(0, 0.15, 0), 0.5, 6, 7, GOLD, ROSE, 1.5f);
            MindCues.chunks(ctx, c.clone().add(0, 1.6, 0), "ability_fx_coin", Material.GOLD_NUGGET, 0.45f, 8, 0.24, 18);
            MindCues.helix(c, 1.0, 3, 2, 36, GOLD, 1.1f, 0);
            MindCues.aura(ctx, me, GOLD, WHITE, 60);
            ctx.heal(p.num("allin_heal"));
            List<LivingEntity> foes = ctx.enemiesNear(c, r);
            for (LivingEntity t : foes) Fx.hitStop(ctx, t, 3, null);
            for (LivingEntity t : foes) {
                // a gold card falls on each of them from above: who was hit is plain to see
                Location m = Ctx.middle(t);
                ItemDisplay gold = foes.size() <= 8 ? MindCues.model(ctx, m.clone().add(0, 3.2, 0), "ability_fx_card_gold", Material.GOLD_BLOCK, 2.2f, 12) : null;
                if (gold != null) Models.glide(gold, m.clone().add(0, 0.6, 0), 5);
                ctx.repeat(5, 1, (task, i) -> MindCues.fade(m.clone().add(0, 2.5 - i * 0.5, 0), GOLD, WHITE, 1.4f, 3, 0.1)).then(() -> {
                    if (gold != null) MindCues.vanish(ctx, gold, 4);
                    if (!t.isValid() || !ctx.isEnemy(t)) return;
                    ctx.damage(t, p.num("allin_damage"), Hit.Kind.ULTIMATE);
                    Location h = Ctx.middle(t);
                    MindCues.impact(ctx, h, GOLD, ROSE, 2);
                    MindCues.debris(t.getLocation(), 10, 0.4);
                    Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.9f);
                    Fx.sound(t.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.4f, 1.8f);
                    Fx.hitStop(ctx, t, 3, new Vector(0, 0.3, 0));
                });
            }
        } else {
            // the cards go dull and drop where they were
            for (ItemDisplay b : wheel) {
                if (!b.isValid()) continue;
                Models.glide(b, b.getLocation().add(0, -1.0, 0), 8);
                ctx.later(6, () -> MindCues.vanish(ctx, b, 6));
            }
            MindCues.sound(c, "gambler.bust", 1.2f, 1f, Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.2f, 0.7f);
            ctx.later(5, () -> Fx.sound(c, Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.2f, 0.6f));
            ctx.later(10, () -> Fx.sound(c, Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.2f, 0.5f));
            Fx.particle(c.clone().add(0, 1.2, 0), Particle.LARGE_SMOKE, 30, 0.4, 0.02);
            MindCues.fade(c.clone().add(0, 1, 0), GREY, 0x303030, 1.6f, 20, 0.5);
            MindCues.wave(ctx, c.clone().add(0, 0.12, 0), 2, 0.3, 6, GREY, 0x303030, 1.2f);
            MindCues.aura(ctx, me, GREY, 0x303030, 50);
            hurtSelf(p.num("allin_loss"));
        }
    }
}
