package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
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
 *       happens, to whom, before it happens: 1 is a dud (half the cooldown back), 2 hobbles a foe, 3 sends a card,
 *       4 heals, 5 bursts round the gambler, 6 sends a big card and resets the cooldown. Never hurts the gambler.</li>
 *   <li>ultimate 올인: a short spin of the card wheel, then always a win: 대박 (a burst round the gambler) or, by
 *       chance, 잭팟 (a bigger, harder burst). No ground marker, no losing side.</li>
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
        Vfx.sparkle(VfxWorld.active(ctx), VfxWorld.v(me.getLocation()).up(2.2), VfxWorld.v(me.getEyeLocation()).up(-1), LUCKY, 0.5, 5);
    }

    /** 끗발 shows: one gold mote per face struck off, circling the gambler's head. */
    @Override
    public void tick(long now) {
        if (luck > 0 && now % 3 == 0) MindCues.orbit(ctx.player().getLocation().add(0, 2.15, 0), luck, 0.45, now, GOLD, WHITE);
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
        Sink s = VfxWorld.active(ctx);
        Palette pal = ctx.spec().palette();
        Vfx.pulse(s, VfxWorld.v(from), VfxWorld.v(f), pal, 0.6, 3);
        Location start = from.clone();
        start.setYaw(0);
        start.setPitch(0);
        ItemDisplay die = MindCues.model(ctx, start, "ability_fx_die", Material.WHITE_CONCRETE, DIE, roll + 40);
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
            boolean skip = h < 0.08 && i % 2 == 0;
            hop(s, VfxWorld.v(at), pal, skip);
            int shown = 1 + ThreadLocalRandom.current().nextInt(6);
            if (sign.isValid()) sign.text(dev.stsv.core.util.Text.mm("<gray><b>" + shown));
            if (skip) Fx.sound(at, Sound.BLOCK_BONE_BLOCK_HIT, 0.8f, 1.5f + (float) t * 0.4f);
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
        land(VfxWorld.active(ctx), VfxWorld.v(at), VfxWorld.v(ctx.player().getEyeLocation()), ctx.spec().palette(), face);
        if (face == 6) {
            MindCues.sound(at, "gambler.jackpot", 1f, 1f, Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.5f);
            MindCues.chunks(ctx, at.clone().add(0, 0.4, 0), "ability_fx_coin", Material.GOLD_NUGGET, 0.4f, 6, 0.16, 16);
        } else if (face == 1) MindCues.sound(at, "gambler.bust", 0.7f, 1.3f, null, 0, 0);
        ctx.later(6, () -> resolve(face, at));
        ctx.later(18, () -> MindCues.vanish(ctx, die, 6));
    }

    private void resolve(int face, Location at) {
        Player me = ctx.player();
        if (!me.isValid()) return;
        Sink s = VfxWorld.active(ctx);
        Palette pal = ctx.spec().palette();
        switch (face) {
            case 1 -> {
                // a dud: nothing happens, half the wait comes back
                ctx.cooldown((int) (ctx.cooldown() * (1 - p.num("face1_refund") / 100.0)));
                Fx.sound(me.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.8f, 0.8f);
                Fx.particle(me.getLocation().add(0, 1, 0), Particle.SMOKE, 8, 0.25, 0.02);
                ctx.flash("<gray>꽝 · 쿨타임 절반 돌려받음");
            }
            case 2 -> {
                LivingEntity t = target();
                if (t == null) return;
                int slow = p.ticks("face2_slow_seconds");
                ctx.slow(t, slow, p.num("face2_slow") / 100.0);
                hobble(s, VfxWorld.v(at).up(0.4), VfxWorld.v(t.getLocation()), pal);
                Vfx.orbit(s, () -> t.isValid() ? VfxWorld.v(t.getLocation()).up(0.25) : null, pal, 0.55, 3, slow);
                Fx.sound(t.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 0.8f);
                Fx.sound(t.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.35f, 1.6f);
            }
            case 3 -> fling(p.num("face3_damage"), 1f);
            case 4 -> {
                ctx.heal(p.num("face4_heal"));
                Location c = me.getLocation();
                Fx.sound(c, Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.9f);
                Fx.sound(c, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.4f);
                Fx.particle(c.clone().add(0, 1, 0), Particle.HEART, 5, 0.4, 0);
                Vfx.pulse(s, VfxWorld.v(c).up(0.2), V.UP, pal, 1.4, 4);
                Vfx.aura(s, () -> me.isValid() ? VfxWorld.v(me.getLocation()) : null, pal, 1.9, 30);
                Vfx.sparkle(s, VfxWorld.v(c).up(1.2), VfxWorld.v(c).up(1.2).add(VfxWorld.v(c.getDirection()), 3), pal, 0.8, 6);
            }
            case 5 -> {
                double r = p.num("face5_radius");
                Location c = me.getLocation();
                fireworks(s, VfxWorld.v(c), VfxWorld.v(me.getEyeLocation()), pal, r);
                Fx.sound(c, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.2f, 1.2f);
                Fx.sound(c, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1.1f);
                Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.4f, 1.7f);
                MindCues.chunks(ctx, c.clone().add(0, 1.2, 0), "ability_fx_card", Material.PINK_CONCRETE, 0.8f, 6, 0.22, 16);
                Fx.shakeAround(c, r, ctx.others());
                for (LivingEntity t : ctx.enemiesNear(c, r)) {
                    ctx.damage(t, p.num("face5_damage"), Hit.Kind.ACTIVE);
                    Vfx.strike(s, VfxWorld.v(Ctx.middle(t)), VfxWorld.v(c).up(1), pal, 1);
                    ctx.knock(t, c, 0.4, 0.25);
                }
            }
            default -> {
                fling(p.num("face6_damage"), 1.6f);
                ctx.later(1, () -> ctx.cooldown(0));
                ctx.flash("<#ffd54a><b>잭팟!</b> <gray>주사위 다시");
                Vfx.aura(s, () -> me.isValid() ? VfxWorld.v(me.getLocation()) : null, LUCKY, 1.9, 40);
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
        Sink s = VfxWorld.active(ctx);
        Palette pal = gold ? LUCKY : ctx.spec().palette();
        Vfx.pulse(s, VfxWorld.v(eye.clone().add(dir.clone().normalize().multiply(0.8))), VfxWorld.v(dir), pal, 0.8, 3);
        ctx.projectile(eye.clone().add(dir.clone().normalize().multiply(0.6)), dir).speed(1.5).homing(0.35).radius(0.5).range(p.num("target_range") + 6)
                .look(at -> card(at, gold, size * 1.9f)).spin(40)
                .trail(at -> cardTrail(s, VfxWorld.v(at), pal))
                .onHit((x, at) -> {
                    ctx.damageShot(x, damage, Hit.Kind.ACTIVE);
                    Vfx.strike(s, VfxWorld.v(at), VfxWorld.v(eye), pal, gold ? 2 : 1);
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

    // ------------------------------------------------------------------------------------------
    // 올인
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = me.getLocation();
        int spin = p.ticks("allin_spin_seconds");
        boolean jackpot = ThreadLocalRandom.current().nextDouble() * 100 < p.num("jackpot_chance");
        List<ItemDisplay> wheel = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            ItemDisplay b = MindCues.model(ctx, c.clone().add(0, 1, 0), i % 2 == 0 ? "ability_fx_card_gold" : "ability_fx_card",
                    i % 2 == 0 ? Material.GOLD_BLOCK : Material.PINK_CONCRETE, 0.01f, spin + 16);
            wheel.add(b);
            ctx.later(1, () -> Models.pose(b, new Vector3f(), new Quaternionf(), 1.8f, 3));
        }
        TextDisplay sign = MindCues.sign(ctx, me.getLocation().add(0, 2.7, 0), "<#ffd54a><b>대박", 1.6f, spin + 20, null, false);
        MindCues.follow(ctx, sign, me, 0.75, spin + 20);
        MindCues.sound(c, "gambler.wheel", 1.2f, 1.3f, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.2f, 0.8f);
        Vfx.gather(VfxWorld.ult(ctx), VfxWorld.v(c).up(1.1), ctx.spec().palette(), 1.8, spin);
        double[] turn = {0};
        ctx.repeat(spin, 1, (task, i) -> {
            turn[0] += 0.7;
            Location at = me.getLocation();
            for (int k = 0; k < wheel.size(); k++) {
                double a = turn[0] + Math.PI * 2 * k / wheel.size();
                Location w = at.clone().add(Math.cos(a) * 1.5, 1.1, Math.sin(a) * 1.5);
                w.setYaw((float) Math.toDegrees(a) - 90);     // face out from the gambler
                w.setPitch(0);
                if (wheel.get(k).isValid()) wheel.get(k).teleport(w);
            }
            if (i % 2 == 0 && sign.isValid()) {
                sign.text(dev.stsv.core.util.Text.mm((i / 2) % 2 == 0 ? "<#ffd54a><b>잭팟" : "<#e94e77><b>대박"));
                Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.2f + i * 0.05f);
            }
        }).then(() -> {
            if (me.isValid()) allIn(jackpot, sign, wheel);
            else for (ItemDisplay b : wheel) if (b.isValid()) b.remove();
        });
        return Result.ok();
    }

    /** Always a win: 대박, or 잭팟 (wider, harder, more health). */
    private void allIn(boolean jackpot, TextDisplay sign, List<ItemDisplay> wheel) {
        Player me = ctx.player();
        Location c = me.getLocation();
        double r = p.num(jackpot ? "jackpot_radius" : "allin_radius");
        double dmg = p.num(jackpot ? "jackpot_damage" : "allin_damage");
        int col = jackpot ? GOLD : ROSE;
        if (sign.isValid()) MindCues.punch(ctx, sign, jackpot ? "<#ffd54a><b>잭팟!" : "<#e94e77><b>대박!", 2.2f);
        MindCues.scatter(ctx, wheel, c, r * 0.6, 1.5, 6);
        MindCues.sound(c, "gambler.jackpot", 1.4f, jackpot ? 1f : 1.15f, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.3f);
        Fx.sound(c, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1.2f, jackpot ? 0.8f : 1.1f);
        Sink s = VfxWorld.ult(ctx);
        Palette pal = jackpot ? LUCKY : ctx.spec().palette();
        allIn(s, VfxWorld.v(c), VfxWorld.v(me.getEyeLocation()), pal, r, jackpot);
        ctx.heal(p.num(jackpot ? "jackpot_heal" : "allin_heal"));
        Vfx.aura(s, () -> me.isValid() ? VfxWorld.v(me.getLocation()) : null, pal, 1.9, 40);
        for (LivingEntity t : ctx.enemiesNear(c.clone().add(0, 1, 0), r)) {
            ctx.damage(t, dmg, Hit.Kind.ULTIMATE);
            Location h = Ctx.middle(t);
            s.later(2, () -> Vfx.strike(s, VfxWorld.v(h), VfxWorld.v(c).up(1), pal, jackpot ? 2 : 1.4));
            MindCues.chunks(ctx, h, jackpot ? "ability_fx_card_gold" : "ability_fx_card", jackpot ? Material.GOLD_BLOCK : Material.PINK_CONCRETE, 0.6f, 3, 0.18, 12);
            Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.9f);
            ctx.knock(t, c, 0.5, 0.3);
        }
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: drawn through a sink, so a test draws them as the match does)
    // ------------------------------------------------------------------------------------------

    static final Palette LUCKY = Palette.of(GOLD), DUD = Palette.of(GREY);

    /** The die in the air: a rose spark peeling off it; where it skips on the floor, grit and a spray of chips. */
    static void hop(Sink s, V at, Palette p, boolean skip) {
        s.trail(at, at.add(V.random(), 0.3).up(-0.25), p.core(), 5);
        s.dust(at.add(V.random(), 0.1), p.body(), p.edge(), 0.7f);
        if (!skip) return;
        s.crumbs(at.up(-0.15), 4, 0.15, p.edge());
        for (int i = 0; i < 4; i++) s.trail(at, at.add(V.random().flat(), 0.5).up(0.3), p.body(), 4);
    }

    /** The die settles: a ring of the face's colour racing over the floor, glints of luck over it (gold on a 6). */
    static void land(Sink s, V at, V eye, Palette p, int face) {
        Palette c = face == 6 ? LUCKY : bad(face) ? DUD : p;
        Vfx.pulse(s, at.up(-0.1), V.UP, c, 1.5, 4);
        s.spawn(Kind.FLASH, at.up(0.2), 1, 0, 0, c.body());
        s.crumbs(at, 6, 0.25, c.edge());
        if (face == 1) {
            s.spawn(Kind.SMOKE, at.up(0.3), 8, 0.15, 0.02, 0);
            return;
        }
        Vfx.sparkle(s, at.up(0.7), eye, c, 0.4 + 0.1 * face, 2 + face);
        if (face == 6) {
            Vfx.pillar(s, at.up(-0.2), c, 0.45, 2.4, 4);
            s.spawn(Kind.TOTEM, at.up(0.6), 16, 0.3, 0.3, 0);
        }
    }

    /** 2: a chain of rose lashed from the die to the foe's ankles. */
    static void hobble(Sink s, V die, V feet, Palette p) {
        Vfx.beam(s, die, feet.up(0.3), p, 0.3, 4);
        s.later(2, () -> Vfx.strike(s, feet.up(0.3), die, DUD, 1));
    }

    /** 5: fireworks round the gambler: a wave racing out over the floor, a ring at the waist, gold glints bursting over it. */
    static void fireworks(Sink s, V feet, V eye, Palette p, double r) {
        s.spawn(Kind.FLASH, feet.up(1), 1, 0, 0, p.body());
        Vfx.shockwave(s, feet, p, r, 6);
        s.later(1, () -> Vfx.pulse(s, feet.up(1.1), V.UP, p, r * 0.6, 5));
        s.later(2, () -> Vfx.sparkle(s, feet.up(2.2), eye, LUCKY, 1.4, 10));
        for (int i = 0; i < 8; i++) s.fling(Kind.FIREWORK, feet.up(1.2), V.random().mul(0.35), 0);
    }

    /** A thrown card in flight: a hot point, a ribbon of its colour peeling off behind. */
    static void cardTrail(Sink s, V at, Palette p) {
        s.dust(at, p.core(), p.body(), 1.1f);
        s.trail(at.add(V.random(), 0.12), at.add(V.random(), 0.3).up(-0.3), p.body(), 6);
        s.trail(at, at.add(V.random(), 0.15), p.core(), 3);
    }

    /** 올인 pays out: a wave over the floor, a ring at the waist, glints raining; 잭팟 adds a fountain of gold. */
    static void allIn(Sink s, V feet, V eye, Palette p, double r, boolean jackpot) {
        s.spawn(Kind.FLASH, feet.up(1), 1, 0, 0, p.body());
        Vfx.shockwave(s, feet, p, r, 7);
        Vfx.pulse(s, feet.up(1.1), V.UP, p, r * 0.7, 5);
        s.later(2, () -> Vfx.sparkle(s, feet.up(2.2), eye, p, 1.6, 12));
        if (!jackpot) return;
        s.later(1, () -> Vfx.pillar(s, feet, p, 0.9, 4.5, 4));
        s.later(3, () -> s.spawn(Kind.TOTEM, feet.up(1.5), 40, 0.6, 0.6, 0));
    }
}
