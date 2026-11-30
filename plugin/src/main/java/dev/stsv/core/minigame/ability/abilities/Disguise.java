package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Abilities;
import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.AbilitySpec;
import dev.stsv.core.minigame.ability.kit.Clone;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Host;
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
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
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
 *   <li>ultimate 능력 복사: the right click of the foe in sight, ready at once, for one use (with that ability's own
 *       numbers). The stolen skill runs on a host that never lets it hurt the thief.</li>
 * </ul>
 * Colour language: ash grey, white mask, a black grin. Pack: ability_fx_mask; sounds disguise.poof / ambush / steal.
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
    private boolean used;
    private TextDisplay copySign;
    private ItemDisplay ambushMask;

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
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.2f, 1.8f);
        if (prop != null) unmask(true);
    }

    @Override
    public void bolt(Projectile shot) {
        Location eye = ctx.player().getEyeLocation();
        MindCues.fade(eye.clone().add(eye.getDirection().multiply(0.7)), MASK, ASH, 0.9f, 4, 0.08);
        shot.look(at -> MindCues.facing(ctx, at, "ability_fx_mask", Material.CARVED_PUMPKIN, 0.75f, 0)).spin(0)
                .trail(at -> {
                    MindCues.fade(at, MASK, ASH, 0.8f, 1, 0.04);
                    if (ctx.now() % 2 == 0) Fx.dust(at, GRIN, 0.5f, 1, 0.08);
                    if (ctx.now() % 4 == 0) Fx.particle(at, Particle.POOF, 1, 0.02, 0.0);
                })
                .onEnd(at -> {
                    Fx.particle(at, Particle.POOF, 4, 0.08, 0.03);
                    MindCues.fade(at, MASK, GRIN, 0.8f, 4, 0.15);
                    Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_BIT, 0.35f, 1.8f);
                });
    }

    @Override
    public void beforeDeal(Hit hit) {
        if (ctx.now() > ambushUntil || hit.kind() == Hit.Kind.ZONE) return;
        ambushUntil = Long.MIN_VALUE;
        dropAmbushMask(true);
        hit.multiply(1 + p.num("ambush_bonus") / 100.0);
        if (hit.basic()) hit.skill(ctx.spec().passive().name());
        Location at = Ctx.middle(hit.victim());
        MindCues.sound(at, "disguise.ambush", 1.2f, 1f, Sound.ENTITY_WITCH_CELEBRATE, 0.8f, 1.4f);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.8f);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.9f, 0.9f);
        // the blow out of nowhere, and the grin itself bursting out of it
        ambush(VfxWorld.active(ctx), VfxWorld.v(at), VfxWorld.v(Ctx.middle(ctx.player())), ctx.spec().palette());
        ItemDisplay grin = MindCues.facing(ctx, at.clone().add(0, 0.9, 0), "ability_fx_mask", Material.CARVED_PUMPKIN, 0.01f, 16);
        ctx.later(1, () -> Models.pose(grin, new Vector3f(), new Quaternionf(), 1.6f, 3));
        ctx.later(9, () -> MindCues.vanish(ctx, grin, 6));
        if (hit.victim() instanceof Player tp) ctx.host().flash(tp, "<#bdbdbd><b>깜짝!</b>", 1200);
        Fx.hitStop(ctx, hit.victim(), 4, hit.victim().getLocation().toVector().subtract(ctx.player().getLocation().toVector()).setY(0).normalize()
                .multiply(0.5).setY(0.28));
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_BIT, 0.6f, 1.5f);
        Fx.sound(at, Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 0.4f, 1.6f);
        MindCues.fade(at, MASK, ASH, 1f, 6, 0.2);
        Fx.dust(at, GRIN, 0.8f, 3, 0.2);
        Fx.particle(at, Particle.POOF, 2, 0.1, 0.02);
    }

    /** The ambush is primed (1 s out of a disguise): a grinning mask over the head, for everyone to read. */
    private void primeAmbush() {
        Player me = ctx.player();
        dropAmbushMask(false);
        int ticks = p.ticks("ambush_window");
        ambushMask = MindCues.facing(ctx, me.getLocation().add(0, me.getHeight() + 0.55, 0), "ability_fx_mask", Material.CARVED_PUMPKIN, 0.01f, ticks + 2);
        ItemDisplay m = ambushMask;
        ctx.later(1, () -> Models.pose(m, new Vector3f(), new Quaternionf(), 0.8f, 3));
        MindCues.follow(ctx, m, me, 0.55, ticks + 2);
    }

    private void dropAmbushMask(boolean used) {
        if (ambushMask != null && ambushMask.isValid()) {
            if (used) ambushMask.remove();
            else MindCues.vanish(ctx, ambushMask, 3);
        }
        ambushMask = null;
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
        if (copy != null && !used && ctx.now() < copyUntil) return copied();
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
        // the puff (the one fair tell of where they went): a burst of smoke rolling out, a twist of ash going up
        smokeBomb(VfxWorld.active(ctx), VfxWorld.v(at), ctx.spec().palette());
        MindCues.sound(at, "disguise.poof", 1f, 1f, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.8f, 1.5f);
        Fx.sound(at, Sound.BLOCK_WOOL_PLACE, 1f, 0.8f);
        ctx.flash("<#bdbdbd>위장 <gray>· 움직이면 풀림");
        return Result.ok();
    }

    @Override
    public void tick(long now) {
        if (copy != null) {
            if (now >= copyUntil) dropCopy(true);
            else {
                guard("tick", () -> copy.tick(now));
                if (now % 4 == 0 && copied != null) {
                    // the borrowed colour circling the thief's hand: they are holding someone else's trick
                    Player me = ctx.player();
                    int rgb = Integer.parseInt(copied.color().substring(1), 16);
                    double a = now * 0.3;
                    MindCues.fade(me.getLocation().add(Math.cos(a) * 0.6, 1.1 + Math.sin(now * 0.15) * 0.3, Math.sin(a) * 0.6), rgb, MASK, 0.8f, 1, 0);
                }
            }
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
        pop(VfxWorld.active(ctx), VfxWorld.v(me.getLocation()), VfxWorld.v(me.getEyeLocation().add(me.getLocation().getDirection().multiply(3))),
                ctx.spec().palette());
        MindCues.sound(at, "disguise.poof", 0.9f, 1.25f, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.8f, 1.8f);
        ambushUntil = ctx.now() + p.ticks("ambush_window");
        if (attacking) Fx.sound(at, Sound.ENTITY_WITCH_CELEBRATE, 0.9f, 1.2f);
        primeAmbush();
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
        a.bind(new Ctx(safeHost(), me, spec));
        copy = a;
        copied = spec;
        used = false;
        int ticks = p.ticks("copy_seconds");
        copyUntil = ctx.now() + ticks;
        guard("start", a::start);
        ctx.cooldown(0);
        String col = spec.color();
        int rgb = Integer.parseInt(col.substring(1), 16);
        // the theft: the victim freezes a beat and sees their own card flash; a mask peels off their face, flies to
        // the thief trailing the stolen colour and lands with a flash; the stolen skill's name rides over the thief
        Location from = Ctx.middle(t);
        Sink s = VfxWorld.ult(ctx);
        Palette theirs2 = Palette.of(rgb);
        Fx.hitStop(ctx, t, 3, null);
        if (t instanceof Player tp) tp.showTitle(dev.stsv.core.minigame.ability.BattleArt.title(dev.stsv.core.minigame.ability.BattleArt.badge(spec),
                net.kyori.adventure.text.Component.empty(), 0, 5, 8));
        MindCues.sound(from, "disguise.steal", 1.2f, 1f, Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.8f, 1.4f);
        Vfx.strike(s, VfxWorld.v(from), VfxWorld.v(Ctx.middle(me)), theirs2, 1.5);
        Vfx.aura(s, () -> t.isValid() ? VfxWorld.v(t.getLocation()) : null, theirs2, 1.9, 30);
        Location mFrom = from.clone().add(0, 0.5, 0);
        ItemDisplay stolen = MindCues.facing(ctx, mFrom, "ability_fx_mask", Material.CARVED_PUMPKIN, 1.1f, 16);
        int fly = 8;
        ctx.repeat(fly, 1, (task, i) -> {
            if (!me.isValid()) return;
            double k = (i + 1) / (double) fly;
            Location target = Ctx.middle(me).add(0, 0.5, 0);
            Location at = mFrom.clone().add(target.toVector().subtract(mFrom.toVector()).multiply(k)).add(0, Math.sin(k * Math.PI) * 1.2, 0);
            if (stolen.isValid()) stolen.teleport(at);
            streak(s, VfxWorld.v(at), theirs2);
        }).then(() -> {
            MindCues.vanish(ctx, stolen, 3);
            if (!me.isValid()) return;
            Location here = Ctx.middle(me);
            Fx.sound(here, Sound.ENTITY_WITCH_CELEBRATE, 1f, 1.1f);
            worn(s, VfxWorld.v(me.getLocation()), VfxWorld.v(me.getEyeLocation().add(me.getLocation().getDirection().multiply(3))), theirs2);
            Vfx.aura(s, () -> me.isValid() ? VfxWorld.v(me.getLocation()) : null, theirs2, 1.9, 24);
        });
        copySign = MindCues.sign(ctx, me.getLocation().add(0, 2.6, 0), "<#bdbdbd>복사 <" + col + "><b>" + spec.active().name(), 1.1f, ticks + 2, null, false);
        MindCues.pop(ctx, copySign, 1.1f);
        MindCues.follow(ctx, copySign, me, 0.6, ticks + 2);
        if (t instanceof Player tp) ctx.host().flash(tp, "<#bdbdbd><b>복사당함</b> <gray>· <" + col + ">" + spec.active().name() + "<gray> 을 흉내 낸다", 2000);
        ctx.flash("<#bdbdbd>다음 우클릭 한 번 = <" + col + "><b>" + spec.active().name());
        return Result.ok();
    }

    /** The stolen skill, once: my own right click comes back after it (the copy lives on a few seconds for its effects). */
    private Result copied() {
        Result[] r = {null};
        guard("active", () -> r[0] = copy.active());
        if (r[0] == null) return Result.fail("따라 하지 못함");
        if (r[0].success()) {
            used = true;
            copyUntil = ctx.now() + 120;
            if (copySign != null && copySign.isValid()) copySign.remove();
            Location c = ctx.player().getLocation();
            Vfx.pulse(VfxWorld.active(ctx), VfxWorld.v(c).up(1), V.UP, Palette.of(Integer.parseInt(copied.color().substring(1), 16)), 1.4, 4);
            Fx.sound(c, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.5f, 1.7f);
        }
        return r[0];
    }

    /** The match, seen by a stolen skill: everything passes through, but nothing it does can hurt the thief. */
    private Host safeHost() {
        Host real = ctx.host();
        java.util.UUID me = ctx.owner();
        return (Host) java.lang.reflect.Proxy.newProxyInstance(Host.class.getClassLoader(), new Class<?>[]{Host.class}, (proxy, m, args) -> {
            if (m.getName().equals("damage") && args != null && args[1] instanceof LivingEntity v && v.getUniqueId().equals(me)) return null;
            if (m.getName().equals("audience")) return ctx.others();
            try {
                return m.invoke(real, args);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause();
            }
        });
    }

    private void dropCopy(boolean tell) {
        if (copy == null) return;
        boolean wasted = !used;
        Ability a = copy;
        copy = null;
        copied = null;
        guard("end", a::end);
        if (copySign != null && copySign.isValid()) copySign.remove();
        copySign = null;
        if (tell && wasted) {
            ctx.flash("<gray>베낀 기술이 사라졌다");
            Fx.particle(ctx.player().getLocation().add(0, 2.2, 0), Particle.POOF, 8, 0.2, 0.02);
            MindCues.fade(ctx.player().getLocation().add(0, 2.2, 0), MASK, GRIN, 1f, 6, 0.25);
            MindCues.sound(ctx.player().getLocation(), "disguise.poof", 0.6f, 0.8f, null, 0, 0);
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
        dropAmbushMask(true);
        if (prop != null) unmask(false);
        dropCopy(false);
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: drawn through a sink, so a test draws them as the match does)
    // ------------------------------------------------------------------------------------------

    /** Into a prop: a stage magician's smoke bomb (a flash, a grey ball of smoke swelling and rolling up, a wave of dust). */
    static void smokeBomb(Sink s, V feet, Palette p) {
        Vfx.explosion(s, feet.up(0.8), p, 1.3);
        s.later(1, () -> Vfx.shockwave(s, feet, p, 2, 4));
        for (int i = 0; i < 10; i++) s.fling(Kind.POOF, feet.up(0.9), V.random().flat().mul(0.25).up(0.05), 0);
    }

    /** Out of a prop: a pop of smoke, a ring of air off the floor, a few glints. */
    static void pop(Sink s, V feet, V eye, Palette p) {
        s.spawn(Kind.POOF, feet.up(0.8), 14, 0.3, 0.05, 0);
        Vfx.pulse(s, feet.up(0.15), V.UP, p, 1.6, 4);
        Vfx.sparkle(s, feet.up(1.1), eye, p, 0.6, 5);
    }

    /** The ambush lands: a heavy strike and a puff of smoke out of the back of it. */
    static void ambush(Sink s, V mid, V from, Palette p) {
        Vfx.strike(s, mid, from, p, 2);
        s.later(1, () -> s.spawn(Kind.POOF, mid, 8, 0.3, 0.06, 0));
    }

    /** The stolen mask in flight: the victim's colour streaming off it. */
    static void streak(Sink s, V at, Palette theirs) {
        s.dust(at, theirs.core(), theirs.body(), 1.3f);
        for (int i = 0; i < 3; i++) s.trail(at.add(V.random(), 0.15), at.add(V.random(), 0.5).up(-0.2), i == 0 ? theirs.core() : theirs.body(), 6);
    }

    /** The mask reaches the thief: their colour bursts round the thief in a ring and glints. */
    static void worn(Sink s, V feet, V eye, Palette theirs) {
        s.spawn(Kind.FLASH, feet.up(1), 1, 0, 0, theirs.body());
        Vfx.pulse(s, feet.up(0.2), V.UP, theirs, 2.5, 5);
        Vfx.sparkle(s, feet.up(1.3), eye, theirs, 0.8, 7);
    }
}
