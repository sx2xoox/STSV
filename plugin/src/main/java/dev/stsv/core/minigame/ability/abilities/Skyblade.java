package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * 천검 (skyblade): a long sword of white light, and more swords waiting in the air behind its holder.
 * <ul>
 *   <li>passive 떠도는 검: every few sword hits a light sword appears floating behind their back (a fan of up to three)</li>
 *   <li>active 검 날리기: the floating swords turn on the enemy and fly at them one after another, homing</li>
 *   <li>ultimate 일섬: at once, the holder flashes forward along their aim, cutting everyone on the way and throwing
 *       them up; a streak of white light hangs on the path for a moment</li>
 * </ul>
 * Colour language: sky blue, white light, a pale gold for the guard. Its own sounds: skyblade.summon, .launch, .hit,
 * .descend (the great sword forming), .slam.
 */
public final class Skyblade extends Ability {

    private static final int SKY = 0x90CAF9, WHITE = 0xFFFFFF, GILT = 0xFFE9A8, DEEP = 0x3D7CC9;
    /** The floating swords' places behind the back: (to the side, up, back) in blocks, and their lean (radians). */
    private static final double[][] FAN = {{0, 2.05, 0.55, 0}, {-0.75, 1.75, 0.6, 0.38}, {0.75, 1.75, 0.6, -0.38}};

    private final List<ItemDisplay> floating = new ArrayList<>();
    private int hits;
    private ToolsE fx;

    private ToolsE fx() {
        if (fx == null) fx = new ToolsE(ctx);
        return fx;
    }

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.slash(me, SKY, 2.2, false);
        // the blade's afterimage: the same arc a beat later, paler and a little longer
        ctx.later(1, () -> {
            if (me.isValid()) Fx.slash(me, WHITE, 2.5, false);
        });
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.45f, 1.45f);
        Fx.sound(me.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.3f, 1.9f);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.6f, 1.7f);
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.7f, 2f);
        Fx.sound(at, "skyblade.hit", 0.5f, 1.25f);
        Fx.particle(at, Particle.FLASH, 1, 0, 0, SKY);
        Fx.dust(at, SKY, 1.1f, 5, 0.25);
        ToolsE.fade(at, WHITE, SKY, 1f, 4, 0.3);
        Fx.particle(at, Particle.END_ROD, 4, 0.15, 0.08);
        Fx.particle(at, Particle.CRIT, 6, 0.2, 0.25);
        if (++hits % p.integer("hits_per_sword") == 0 && floating.size() < p.integer("max_swords")) summon();
    }

    /** One more light sword behind the back: it rises out of a glint into its place in the fan. */
    private void summon() {
        Player me = ctx.player();
        Location at = place(me, floating.size(), ctx.now());
        ItemDisplay d = Models.show(ctx, at, "ability_fx_skysword", Material.END_ROD, 0.01f);
        floating.add(d);
        float lean = (float) FAN[floating.size() - 1][3];
        ctx.later(1, () -> Models.pose(d, new Vector3f(), new Quaternionf().rotateZ(lean), 1f, 6));
        Fx.particle(at, Particle.FLASH, 1, 0, 0, SKY);
        Fx.dust(at, WHITE, 1f, 8, 0.3);
        // it is drawn out of a ring of light, motes streaming in to it
        Fx.ring(at, 0.6, 14, SKY, 0.9f);
        Fx.particle(at, Particle.END_ROD, 6, 0.4, 0.05);
        ctx.repeat(3, 2, (task, i) -> Fx.ring(at.clone().add(0, 0.25 * i, 0), 0.6 - 0.18 * i, 10, i == 2 ? WHITE : SKY, 0.8f));
        Fx.sound(at, "skyblade.summon", 0.9f, 1f + 0.08f * floating.size());
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 1.6f);
        Fx.sound(at, Sound.ITEM_TRIDENT_RETURN, 0.6f, 1.6f);
    }

    /** Where floating sword i hangs: behind the back, bobbing, turned with its holder. */
    private static Location place(Player me, int i, long now) {
        Location l = me.getLocation();
        double yaw = Math.toRadians(l.getYaw());
        Vector fwd = new Vector(-Math.sin(yaw), 0, Math.cos(yaw)), right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        double[] f = FAN[Math.min(i, FAN.length - 1)];
        Location at = l.clone().add(right.multiply(f[0])).add(fwd.multiply(-f[2])).add(0, f[1] + 0.07 * Math.sin(now * 0.12 + i * 2.1), 0);
        at.setYaw(l.getYaw());
        at.setPitch(0);
        return at;
    }

    @Override
    public void tick(long now) {
        Player me = ctx.player();
        // the next sword gathering: a glint in its place behind the back, brighter with each hit towards it
        int per = p.integer("hits_per_sword"), toward = hits % per;
        if (toward > 0 && floating.size() < p.integer("max_swords") && now % 4 == 0) {
            Location next = place(me, floating.size(), now);
            Fx.dust(next, toward * 2 >= per ? WHITE : SKY, 0.4f + 0.25f * toward, toward, 0.12);
        }
        if (floating.isEmpty()) return;
        for (int i = 0; i < floating.size(); i++) {
            ItemDisplay d = floating.get(i);
            Location at = place(me, i, now);
            Models.glide(d, at, 2);
            if ((now + i * 5) % 12 == 0) Fx.dust(at.clone().add(0, 0.6, 0), i % 2 == 0 ? SKY : WHITE, 0.7f, 1, 0.1);
            if ((now + i * 7) % 20 == 0) Fx.particle(at.clone().add(0, -0.4, 0), Particle.END_ROD, 1, 0.05, 0.01);
        }
        // a full fan: a faint halo of light behind the shoulders
        if (floating.size() >= p.integer("max_swords") && now % 6 == 0) {
            Location c = place(me, 0, now).add(0, -0.35, 0);
            double a = now * 0.08;
            for (int k = 0; k < 3; k++) {
                double b = a + k * Math.PI * 2 / 3;
                Fx.dust(c.clone().add(Math.cos(b) * 0.55 * Math.cos(Math.toRadians(c.getYaw())), Math.sin(b) * 0.55,
                        Math.cos(b) * 0.55 * Math.sin(Math.toRadians(c.getYaw()))), GILT, 0.6f, 1, 0);
            }
        }
    }

    @Override
    public Result active() {
        floating.removeIf(d -> !d.isValid());
        if (floating.isEmpty()) return Result.fail("떠도는 검이 없음");
        Player me = ctx.player();
        LivingEntity aim = ctx.enemyInSight(p.num("blade_range"), 1.2);
        List<ItemDisplay> go = new ArrayList<>(floating);
        floating.clear();
        Fx.sound(me.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, 0.9f, 1.5f);
        Fx.sound(me.getLocation(), "skyblade.summon", 1f, 0.85f);
        // the sword hand thrown forward: a line of light out of it towards the mark
        Location eye = me.getEyeLocation();
        Location mark = aim != null && aim.isValid() ? Ctx.middle(aim) : eye.clone().add(eye.getDirection().multiply(8));
        Fx.line(eye.clone().add(eye.getDirection().multiply(1)).add(0, -0.3, 0), mark, 0.8, WHITE, 0.5f);
        if (aim != null) {
            Fx.ring(aim.getLocation().add(0, 0.15, 0), 0.9, 16, SKY, 1f);
            Fx.particle(Ctx.middle(aim), Particle.END_ROD, 4, 0.4, 0.02);
        }
        for (int i = 0; i < go.size(); i++) {
            ItemDisplay d = go.get(i);
            // each one turns to point the way it flies, flashes, then leaves a beat after the one before
            Models.pose(d, new Vector3f(), new Quaternionf().rotateX((float) Math.PI / 2), 1.1f, 3);
            Location at = d.getLocation();
            Fx.particle(at, Particle.FLASH, 1, 0, 0, SKY);
            Fx.dust(at, WHITE, 0.9f, 4, 0.15);
            ctx.later(2 + i * 4, () -> launch(d, aim));
        }
        return Result.ok();
    }

    private void launch(ItemDisplay d, LivingEntity aim) {
        if (!d.isValid()) return;
        Player me = ctx.player();
        Location from = d.getLocation();
        Vector dir = aim != null && aim.isValid() ? Ctx.middle(aim).toVector().subtract(from.toVector()) : me.getEyeLocation().getDirection();
        Fx.sound(from, Sound.ITEM_TRIDENT_THROW, 1f, 1.3f);
        Fx.sound(from, "skyblade.launch", 1f, 1f);
        Fx.dust(from, WHITE, 1f, 6, 0.2);
        Fx.ring(from, 0.5, 10, SKY, 0.8f);
        Location[] last = {from.clone()};
        ctx.projectile(from, dir).speed(p.num("blade_speed")).homing(p.num("blade_homing")).radius(0.5).range(p.num("blade_range"))
                .look(at -> d)
                .trail(at -> {
                    // a streak of light behind it, the afterimages fading white to sky
                    Fx.line(last[0], at, 0.35, SKY, 0.6f);
                    ToolsE.fade(at, WHITE, DEEP, 0.9f, 2, 0.08);
                    Fx.particle(at, Particle.END_ROD, 1, 0.02, 0.003);
                    last[0] = at.clone();
                })
                .onHit((t, at) -> {
                    ctx.damageShot(t, p.num("blade_damage"), Hit.Kind.ACTIVE);
                    Fx.particle(at, Particle.FLASH, 1, 0, 0, SKY);
                    Fx.dust(at, SKY, 1.3f, 10, 0.3);
                    Fx.particle(at, Particle.END_ROD, 10, 0.1, 0.16);
                    Fx.particle(at, Particle.CRIT, 10, 0.2, 0.35);
                    Fx.sound(at, "skyblade.hit", 1.1f, 1f);
                    Fx.sound(at, Sound.ITEM_TRIDENT_HIT, 1f, 1.3f);
                    Fx.sound(at, Sound.BLOCK_GLASS_BREAK, 0.6f, 1.6f);
                    fx().light(at, 12, 4);
                    // a ring of light round them where it struck, then its shards of light falling
                    Location feet = t.getLocation();
                    fx().wave(feet, "ability_fx_ring_sky", 1.6, 5, SKY);
                    ctx.later(2, () -> ToolsE.fade(at, WHITE, DEEP, 1.1f, 8, 0.35));
                    Fx.hitStop(ctx, t, 2, null);
                })
                .onEnd(at -> {
                    Fx.dust(at, WHITE, 0.9f, 6, 0.2);
                    Fx.particle(at, Particle.END_ROD, 4, 0.15, 0.06);
                    Fx.sound(at, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 0.6f, 1.6f);
                })
                .launch();
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location from = me.getLocation();
        Vector dir = from.getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) return Result.fail("갈 곳이 없음");
        dir.normalize();
        Location to = ctx.blinkSpot(from, dir, p.num("slash_length"), false);
        if (to == null) return Result.fail("앞이 막힘");
        double len = Math.max(1, to.toVector().subtract(from.toVector()).setY(0).length()), half = p.num("slash_width") / 2;
        // the cut is resolved before the step: everyone on the path, struck once
        Shape path = Shape.line(dir, len + 1, half);
        for (LivingEntity t : ctx.enemiesIn(path, from)) {
            ctx.damage(t, p.num("slash_damage"), Hit.Kind.ULTIMATE);
            ctx.knockUp(t, 0.8, p.ticks("slash_lift"));
            Location m = Ctx.middle(t);
            Fx.particle(m, Particle.FLASH, 1, 0, 0, WHITE);
            Fx.particle(m, Particle.CRIT, 14, 0.3, 0.4);
        }
        ctx.teleport(me, to);
        me.setFallDistance(0);
        // one streak of light along the path, a flash at each end
        Location a = from.clone().add(0, 1.1, 0), b = to.clone().add(0, 1.1, 0);
        Fx.line(a, b, 0.25, WHITE, 1.6f);
        ToolsE.fade(a.clone().add(b.toVector().subtract(a.toVector()).multiply(0.5)), WHITE, SKY, 1.4f, 16, len * 0.3);
        ctx.later(2, () -> Fx.line(a, b, 0.4, SKY, 1.1f));
        Fx.particle(b, Particle.FLASH, 1, 0, 0, SKY);
        if (me.isValid()) Fx.slash(me, WHITE, 3, true);
        Fx.sound(from, "skyblade.slam", 1.6f, 1.2f);
        Fx.sound(to, Sound.ITEM_TRIDENT_RIPTIDE_1, 1.2f, 1.4f);
        Fx.sound(to, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.4f, 0.7f);
        Fx.shakeAround(b, 6, ctx.others());
        return Result.ok();
    }

    @Override
    public void end() {
        for (ItemDisplay d : floating) if (d.isValid()) d.remove();
        floating.clear();
        if (fx != null) fx.restore();
    }
}
