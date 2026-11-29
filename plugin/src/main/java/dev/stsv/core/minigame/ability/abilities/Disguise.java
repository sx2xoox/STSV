package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Abilities;
import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.AbilitySpec;
import dev.stsv.core.minigame.ability.kit.Clone;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/**
 * 변장술사 (disguise): a wand with a grinning mask; is that hay bale breathing?
 * <ul>
 *   <li>passive 기습 가면: the first hit out of a disguise lands much harder (a burst of grey confetti and a laugh)</li>
 *   <li>active 사물 위장: a puff of smoke and the disguiser is a prop of the arena (짚더미 · 항아리 · 등) to every foe,
 *       for as long as they keep still. Fair tells: the puff is seen, the prop breathes now and then, it can be hit
 *       (a hit on it is a hit on them) and moving, attacking or being hurt ends it</li>
 *   <li>ultimate 능력 복사: the right click of the foe in sight is theirs for a while, with that ability's own numbers;
 *       a sign over the thief's head says what was taken, and the victim is told</li>
 * </ul>
 * Colour language: ash grey, white mask, a black grin.
 */
public final class Disguise extends Ability {

    private static final int ASH = 0xBDBDBD, MASK = 0xFFFFFF, GRIN = 0x212121;
    /** The props (what the arena is full of) and the size each is shown at. */
    private static final Material[] PROPS = {Material.HAY_BLOCK, Material.DECORATED_POT, Material.LANTERN, Material.BARREL};
    private static final float[] PROP_SIZE = {1.0f, 1.15f, 1.9f, 0.95f};

    private BlockDisplay prop;
    private Clone body;
    private Location anchor;
    private long propUntil, ambushUntil = Long.MIN_VALUE;

    private Ability copy;
    private AbilitySpec copied;
    private long copyUntil;
    private TextDisplay copySign;

    /** Has the disguiser moved off their spot (pure): a little sway is allowed, a step is not. */
    static boolean moved(double dx, double dy, double dz, double allowed) {
        return dx * dx + dz * dz > allowed * allowed || Math.abs(dy) > 0.35;
    }

    // ------------------------------------------------------------------------------------------
    // The mask wand
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_WITCH_CELEBRATE, 0.25f, 1.9f);
        if (prop != null) unmask(true);
    }

    @Override
    public void bolt(Projectile shot) {
        shot.look(at -> ctx.sprite(at, "ability_icon_disguise", Material.CARVED_PUMPKIN, 0.4f, Display.Billboard.CENTER, true)).spin(0)
                .trail(at -> {
                    Fx.dust(at, ASH, 0.8f, 1, 0.04);
                    if (ctx.now() % 2 == 0) Fx.dust(at, MASK, 0.5f, 1, 0.08);
                })
                .onEnd(at -> {
                    Fx.particle(at, Particle.POOF, 3, 0.05, 0.02);
                    Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_BIT, 0.35f, 1.8f);
                });
    }

    @Override
    public void beforeDeal(Hit hit) {
        if (ctx.now() > ambushUntil || hit.kind() == Hit.Kind.ZONE) return;
        ambushUntil = Long.MIN_VALUE;
        hit.multiply(1 + p.num("ambush_bonus") / 100.0);
        if (hit.basic()) hit.skill(ctx.spec().passive().name());
        Location at = Ctx.middle(hit.victim());
        Fx.sound(at, Sound.ENTITY_WITCH_CELEBRATE, 1f, 1.4f);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.8f);
        Fx.particle(at, Particle.FLASH, 1, 0, 0, MASK);
        Fx.dust(at, ASH, 1.4f, 14, 0.4);
        Fx.dust(at, GRIN, 1f, 8, 0.3);
        if (hit.victim() instanceof Player tp) ctx.host().flash(tp, "<#bdbdbd><b>깜짝!</b> <gray>· 소품이 아니었다", 1200);
        Fx.hitStop(ctx, hit.victim(), 3, hit.victim().getLocation().toVector().subtract(ctx.player().getLocation().toVector()).setY(0).normalize()
                .multiply(0.5).setY(0.28));
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_BIT, 0.6f, 1.5f);
        Fx.dust(at, ASH, 1f, 5, 0.2);
    }

    @Override
    public void taken(Hit hit) {
        if (prop != null) unmask(false);
    }

    // ------------------------------------------------------------------------------------------
    // 사물 위장
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        if (copy != null && ctx.now() < copyUntil) return copied();
        Player me = ctx.player();
        if (prop != null) return Result.fail("이미 위장 중");
        if (me.getLocation().add(0, -0.2, 0).getBlock().isPassable()) return Result.fail("땅에 서야 함");
        int max = p.ticks("prop_seconds");
        int k = ThreadLocalRandom.current().nextInt(PROPS.length);
        Location at = me.getLocation();
        anchor = at.clone();
        propUntil = ctx.now() + max;
        float s = PROP_SIZE[k];
        // the prop where they stand, turned like the arena's props are (square to the world)
        Location spot = at.clone().add(0, s / 2, 0);
        spot.setYaw(90f * ThreadLocalRandom.current().nextInt(4));
        spot.setPitch(0);
        prop = ctx.block(spot, PROPS[k].createBlockData(), s, false);
        List<Player> foes = new ArrayList<>();
        for (Player o : ctx.audience()) if (!o.equals(me) && ctx.isEnemy(o)) {
            foes.add(o);
            ctx.hideFrom(o, me, max + 4);
        }
        // the body still there: invisible, a hit on it is a hit on them (shown to foes only)
        body = ctx.clone(me, at).standIn(me).onlyFor(foes).life(max + 4).spawn();
        body.entity().setInvisible(true);
        body.entity().setCustomNameVisible(false);
        body.entity().getEquipment().clear();
        Fx.particle(at.clone().add(0, 0.8, 0), Particle.POOF, 24, 0.4, 0.04);
        Fx.particle(at.clone().add(0, 0.8, 0), Particle.LARGE_SMOKE, 8, 0.3, 0.02);
        Fx.sound(at, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1f, 1.5f);
        Fx.sound(at, Sound.BLOCK_WOOL_PLACE, 1f, 0.8f);
        ctx.flash("<#bdbdbd>위장 <gray>· 움직이면 풀림");
        return Result.ok();
    }

    @Override
    public void tick(long now) {
        if (copy != null) {
            if (now >= copyUntil) dropCopy(true);
            else guard("tick", () -> copy.tick(now));
        }
        if (prop == null) return;
        Player me = ctx.player();
        Location l = me.getLocation();
        if (!prop.isValid() || now >= propUntil || moved(l.getX() - anchor.getX(), l.getY() - anchor.getY(), l.getZ() - anchor.getZ(), p.num("prop_sway"))) {
            unmask(false);
            return;
        }
        // the tell: every couple of seconds the prop breathes, a faint grey wisp
        long age = now - (propUntil - p.ticks("prop_seconds"));
        if (age > 0 && age % 40 == 0) {
            Transformation t = prop.getTransformation();
            float s = t.getScale().x;
            breathe(s * 1.05f, 3);
            ctx.later(4, () -> breathe(s, 4));
            Fx.dust(prop.getLocation().add(0, s / 2, 0), ASH, 0.7f, 2, 0.1);
        }
        if (age % 20 == 0) ctx.flash("<#bdbdbd>위장 <white>" + (propUntil - now + 19) / 20 + "초 <gray>· 움직이면 풀림");
    }

    private void breathe(float s, int ticks) {
        if (prop == null || !prop.isValid()) return;
        Transformation t = prop.getTransformation();
        prop.setInterpolationDelay(0);
        prop.setInterpolationDuration(ticks);
        prop.setTransformation(new Transformation(new Vector3f(-s / 2, -s / 2, -s / 2), t.getLeftRotation(), new Vector3f(s), t.getRightRotation()));
    }

    /** Out of the disguise: everyone sees them again, a pop of grey confetti; an attack out of it is the ambush. */
    private void unmask(boolean attacking) {
        Player me = ctx.player();
        Location at = prop != null && prop.isValid() ? prop.getLocation() : me.getLocation();
        if (prop != null && prop.isValid()) prop.remove();
        if (body != null) body.remove(true);
        prop = null;
        body = null;
        ctx.host().illusions().release(ctx.owner());
        Fx.particle(at, Particle.POOF, 16, 0.35, 0.05);
        Fx.dust(at, ASH, 1.2f, 10, 0.4);
        Fx.dust(at, MASK, 0.8f, 6, 0.4);
        Fx.sound(at, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.8f, 1.8f);
        if (attacking) {
            ambushUntil = ctx.now() + p.ticks("ambush_window");
            Fx.sound(at, Sound.ENTITY_WITCH_CELEBRATE, 0.9f, 1.2f);
        }
    }

    // ------------------------------------------------------------------------------------------
    // 능력 복사
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        LivingEntity t = ctx.enemyInSight(p.num("copy_range"), 0.7);
        if (t == null) return Result.fail("보이는 적이 없음");
        Ability theirs = ctx.host().abilityOf(t.getUniqueId());
        AbilitySpec spec = theirs == null ? null : theirs.abilitySpec();
        if (spec == null || !Abilities.has(spec.id())) return Result.fail("따라 할 기술이 없음");
        dropCopy(false);
        Ability a = Abilities.create(spec.id());
        a.bind(new Ctx(ctx.host(), me, spec));
        copy = a;
        copied = spec;
        int ticks = p.ticks("copy_seconds");
        copyUntil = ctx.now() + ticks;
        guard("start", a::start);
        ctx.cooldown(0);
        String col = spec.color();
        // the mask flies from them to the thief; the stolen skill's name rides over the thief's head
        Location from = Ctx.middle(t), to = Ctx.middle(me);
        Fx.line(from, to, 0.3, Integer.parseInt(col.substring(1), 16), 1f);
        Fx.line(from, to, 0.6, MASK, 0.7f);
        Fx.sound(from, Sound.ENTITY_ILLUSIONER_CAST_SPELL, 1f, 1.4f);
        Fx.sound(to, Sound.ENTITY_WITCH_CELEBRATE, 1f, 1.1f);
        Fx.particle(to, Particle.FLASH, 1, 0, 0, MASK);
        copySign = MindCues.sign(ctx, me.getLocation().add(0, 2.6, 0), "<#bdbdbd>복사 <" + col + "><b>" + spec.active().name(), 1.1f, ticks + 2, null, false);
        MindCues.pop(ctx, copySign, 1.1f);
        MindCues.follow(ctx, copySign, me, 0.6, ticks + 2);
        if (t instanceof Player tp) ctx.host().flash(tp, "<#bdbdbd><b>복사당함</b> <gray>· <" + col + ">" + spec.active().name() + "<gray> 을 흉내 낸다", 2000);
        ctx.flash("<#bdbdbd>우클릭 = <" + col + "><b>" + spec.active().name());
        return Result.ok();
    }

    private Result copied() {
        Result[] r = {null};
        guard("active", () -> r[0] = copy.active());
        if (r[0] == null) return Result.fail("따라 하지 못함");
        if (r[0].success()) {
            int cd = copied.cooldownTicks();
            // the match puts my own cooldown on after this; the stolen skill keeps its own (unless it reset itself)
            ctx.later(1, () -> {
                if (ctx.cooldown() > 0) ctx.cooldown(cd);
            });
            Fx.dust(ctx.player().getLocation().add(0, 2.1, 0), MASK, 1f, 6, 0.25);
        }
        return r[0];
    }

    private void dropCopy(boolean tell) {
        if (copy == null) return;
        Ability a = copy;
        copy = null;
        copied = null;
        guard("end", a::end);
        if (copySign != null && copySign.isValid()) copySign.remove();
        copySign = null;
        if (tell) {
            ctx.flash("<gray>베낀 기술이 사라졌다");
            Fx.particle(ctx.player().getLocation().add(0, 2.2, 0), Particle.POOF, 8, 0.2, 0.02);
        }
    }

    /** The stolen ability runs on borrowed code: a mistake in it is logged and ends nothing but that call. */
    private void guard(String what, Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            ctx.host().plugin().getLogger().log(Level.WARNING, "[능력자 대전] 능력 'disguise' 복사(" + (copied == null ? "?" : copied.id()) + ") " + what + " 오류", e);
        }
    }

    @Override
    public void end() {
        if (prop != null) unmask(false);
        dropCopy(false);
    }
}
