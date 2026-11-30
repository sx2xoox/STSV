package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Params;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Statistic;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 저주술사 (curse): a doll's needle; the curse's rules are written over the victim's head, and breaking them hurts.
 * <ul>
 *   <li>passive 낙인: whoever bears one of my curses glows to me through walls (a curse mark only I see)</li>
 *   <li>active 저주: the foe in sight is cursed at once: a slow bleed, and my hits on them land harder. An eye over
 *       their head says so.</li>
 *   <li>ultimate 금제: one ban by lot (점프 · 달리기 · 스킬) on every foe near me, written over their heads; after a
 *       short grace every breach hurts, a few times at most. Sprinting is a breach only after a second of it.</li>
 * </ul>
 * Colour language: violet thread, bone white, a sickly green whisper. Pack: ability_fx_sigil (the curse circle under
 * a cursed foe and under the 금제); sounds curse.hex / pierce / ban / breach.
 */
public final class Curse extends Ability {

    private static final int VIOLET = 0x8E24AA, BONE = 0xEDE3D2, WHISPER = 0x9CCC65;

    /** The three bans of 금제. */
    enum Ban {
        JUMP("점프"), SPRINT("달리기"), SKILL("스킬");

        final String word;

        Ban(String word) {
            this.word = word;
        }

        /** By lot (pure): r in 0..1. */
        static Ban pick(double r) {
            Ban[] all = values();
            return all[(int) Math.min(all.length - 1, Math.floor(r * all.length))];
        }
    }

    /**
     * Is someone looking at (lookX, lookZ) turned away from the curser, who is (toX, toZ) from them? (pure) Facing
     * means the curser is within half of cone degrees either side of where they look; anything else is a back.
     */
    static boolean turnedAway(double lookX, double lookZ, double toX, double toZ, double cone) {
        double a = Math.hypot(lookX, lookZ), b = Math.hypot(toX, toZ);
        if (a < 1e-6 || b < 1e-6) return false;
        double cos = (lookX * toX + lookZ * toZ) / (a * b);
        return cos < Math.cos(Math.toRadians(cone / 2));
    }

    /** One banned foe: what they may not do, until when, and what they did last tick. */
    private static final class Banned {
        final LivingEntity who;
        final Ban ban;
        final long from;
        long until;
        int jumps, cooldown, punished;
        TextDisplay sign;
        long sprintSince = -1, lastPunish;

        Banned(LivingEntity who, Ban ban, long from, long until) {
            this.who = who;
            this.ban = ban;
            this.from = from;
            this.until = until;
        }
    }

    private final Map<UUID, Long> cursedUntil = new HashMap<>();
    private final Map<UUID, ItemDisplay> marks = new HashMap<>();
    private final Map<UUID, Banned> banned = new HashMap<>();

    // ------------------------------------------------------------------------------------------
    // The needle
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_WEAK, 0.5f, 1.6f);
    }

    /** 저주: a cursed foe takes more from my needle. */
    @Override
    public void beforeDeal(Hit hit) {
        Long until = cursedUntil.get(hit.victim().getUniqueId());
        if (until != null && until > ctx.now() && ctx.marked(hit.victim(), "curse") && hit.basic())
            hit.multiply(1 + p.num("curse_amp") / 100.0);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        MindCues.sound(at, "curse.pierce", 0.8f, 1f + (float) ThreadLocalRandom.current().nextDouble(-0.05, 0.05), Sound.ENTITY_VEX_CHARGE, 0.4f, 0.55f);
        Fx.sound(at, Sound.BLOCK_WOOL_HIT, 0.6f, 1.4f);
        MindCues.fade(at, VIOLET, WHISPER, 1f, 6, 0.2);
        Fx.particle(at, Particle.ENCHANTED_HIT, 5, 0.15, 0.15);
        Fx.particle(at, Particle.SOUL, 2, 0.15, 0.02);
        // a branded foe pricked again: the brand flares
        if (cursedUntil.containsKey(hit.victim().getUniqueId())) Fx.particle(at, Particle.WITCH, 6, 0.2, 0.05);
    }

    // ------------------------------------------------------------------------------------------
    // 낙인: my curse marks, seen through walls by me only
    // ------------------------------------------------------------------------------------------

    private void brand(LivingEntity t, int ticks) {
        Player me = ctx.player();
        ItemDisplay m = marks.get(t.getUniqueId());
        if (m == null || !m.isValid()) {
            m = ctx.sprite(t.getLocation().add(0, t.getHeight() + 0.9, 0), "ability_icon_curse", Material.ENDER_EYE, 0.55f, Display.Billboard.CENTER, true);
            m.setVisibleByDefault(false);
            me.showEntity(ctx.host().plugin(), m);
            m.setGlowing(true);
            m.setGlowColorOverride(Color.fromRGB(VIOLET));
            marks.put(t.getUniqueId(), m);
        }
        cursedUntil.merge(t.getUniqueId(), ctx.now() + ticks, Math::max);
    }

    @Override
    public void tick(long now) {
        if (now % 2 == 0) for (var it = marks.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ItemDisplay m = e.getValue();
            LivingEntity t = whoIs(e.getKey());
            Long until = cursedUntil.get(e.getKey());
            if (t == null || !t.isValid() || until == null || until <= now || !m.isValid()) {
                if (m.isValid()) m.remove();
                it.remove();
                cursedUntil.remove(e.getKey());
                continue;
            }
            m.teleport(t.getLocation().add(0, t.getHeight() + 0.9, 0));
            // whoever bears a curse sheds a slow violet wisp (everyone sees it: the brand itself only I do)
            if (now % 6 == 0) wisp(VfxWorld.active(ctx), VfxWorld.v(t.getLocation()), ctx.spec().palette());
        }
        // my needle glows while any brand is out
        if (!marks.isEmpty() && now % 5 == 0) {
            Player me = ctx.player();
            Location hand = me.getLocation().add(me.getLocation().getDirection().setY(0).normalize().multiply(0.35)).add(0, 1.0, 0);
            MindCues.fade(hand, VIOLET, BONE, 0.6f, 1, 0.06);
        }
        if (!banned.isEmpty()) watchBans(now);
    }

    private LivingEntity whoIs(UUID id) {
        for (LivingEntity t : ctx.enemies()) if (t.getUniqueId().equals(id)) return t;
        return null;
    }

    // ------------------------------------------------------------------------------------------
    // 저주
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        LivingEntity t = ctx.enemyInSight(p.num("curse_range"), 0.7);
        if (t == null) return Result.fail("보이는 적이 없음");
        int ticks = p.ticks("curse_seconds");
        brand(t, ticks);
        ctx.mark(t, "curse", ticks);
        // the prick lands at once: a violet line, a burst on them, an eye over their head
        Location a = me.getEyeLocation().add(0, -0.3, 0), h = Ctx.middle(t);
        MindCues.sound(me.getLocation(), "curse.hex", 1f, 1f, Sound.ENTITY_EVOKER_PREPARE_ATTACK, 0.9f, 1.3f);
        Sink s = VfxWorld.active(ctx);
        Palette pal = ctx.spec().palette();
        hex(s, VfxWorld.v(a.clone().add(a.getDirection().multiply(0.6))), VfxWorld.v(h), pal);
        MindCues.sound(h, "curse.pierce", 1.1f, 0.85f, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 0.35f, 1.6f);
        ItemDisplay eye = ctx.sprite(t.getLocation().add(0, t.getHeight() + 0.6, 0), "ability_icon_curse", Material.ENDER_EYE, 0.5f, Display.Billboard.CENTER, true);
        ctx.track(eye, ticks);
        me.hideEntity(ctx.host().plugin(), eye);     // I have my own mark (낙인), seen through walls
        MindCues.pop(ctx, eye, 0.5f);
        MindCues.follow(ctx, eye, t, 0.6, ticks);
        if (t instanceof Player tp) ctx.host().flash(tp, "<#8e24aa><b>저주</b> <gray>· 서서히 아프고, 그의 공격이 더 아프다", 2200);
        double each = p.num("curse_dps") / 2;
        ctx.repeat(ticks / 10, 10, (task, i) -> {
            if (!t.isValid() || !ctx.isEnemy(t) || !me.isValid()) {
                task.cancel();
                return;
            }
            if (i == 0) return;
            ctx.damage(t, each, Hit.Kind.ACTIVE);
            bite(s, VfxWorld.v(Ctx.middle(t)), pal);
        }).then(() -> {
            if (!t.isValid()) return;
            Fx.particle(Ctx.middle(t), Particle.SMOKE, 8, 0.2, 0.02);
            Fx.sound(t.getLocation(), Sound.BLOCK_SOUL_SAND_BREAK, 0.6f, 0.7f);
        });
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // 금제
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = me.getLocation();
        List<LivingEntity> foes = ctx.enemiesNear(c, p.num("ban_radius"));
        if (foes.isEmpty()) return Result.fail("가까이 적이 없음");
        int grace = p.ticks("ban_grace"), ticks = p.ticks("ban_seconds");
        // one ban for everyone, by lot: a violet wave out from me, and the rule over each foe's head
        Ban ban = Ban.pick(ThreadLocalRandom.current().nextDouble());
        MindCues.sound(c, "curse.ban", 1.4f, 1f, Sound.ENTITY_EVOKER_CAST_SPELL, 1.1f, 0.6f);
        Fx.sound(c, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 0.6f, 0.8f);
        Sink s = VfxWorld.ult(ctx);
        Palette pal = ctx.spec().palette();
        seal(s, VfxWorld.v(c), pal, p.num("ban_radius"));
        int k = 0;
        for (LivingEntity t : foes) {
            Banned b = new Banned(t, ban, ctx.now() + grace, ctx.now() + grace + ticks);
            if (t instanceof Player tp) {
                b.jumps = tp.getStatistic(Statistic.JUMP);
                b.cooldown = ctx.host().cooldown(tp.getUniqueId());
            }
            banned.put(t.getUniqueId(), b);
            brand(t, grace + ticks);
            Location tm = Ctx.middle(t);
            s.later(4 + 2 * k++, () -> bind(s, VfxWorld.v(tm), pal));
            TextDisplay sign = MindCues.sign(ctx, t.getLocation().add(0, t.getHeight() + 0.8, 0), "<white><b><st>" + ban.word + "</st></b> <#ff5252><b>금지", 1.3f,
                    grace + ticks, null, false);
            MindCues.pop(ctx, sign, 1.3f);
            MindCues.follow(ctx, sign, t, 0.8, grace + ticks);
            b.sign = sign;
            Fx.sound(t.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 0.6f);
        }
        ctx.flash("<#8e24aa><b>금제</b> <white>" + ban.word + " 금지 <gray>· 적 " + foes.size() + "명");
        return Result.ok();
    }

    private void watchBans(long now) {
        double dmg = p.num("ban_damage");
        int sprintEvery = p.ticks("ban_sprint_every");
        for (var it = banned.values().iterator(); it.hasNext(); ) {
            Banned b = it.next();
            LivingEntity t = b.who;
            if (now >= b.until || !t.isValid() || !ctx.isEnemy(t)) {
                it.remove();
                if (b.sign != null && b.sign.isValid()) b.sign.remove();
                if (t instanceof Player tp && tp.isValid()) ctx.host().flash(tp, "<gray>금제가 풀렸다", 900);
                continue;
            }
            if (!(t instanceof Player tp)) continue;
            int jumps = tp.getStatistic(Statistic.JUMP), cd = ctx.host().cooldown(tp.getUniqueId());
            boolean broke = switch (b.ban) {
                case JUMP -> jumps > b.jumps;
                case SKILL -> cd > b.cooldown + 2;
                case SPRINT -> {
                    if (!tp.isSprinting()) {
                        b.sprintSince = -1;
                        yield false;
                    }
                    if (b.sprintSince < 0 || now < b.from) b.sprintSince = now;
                    if (now - b.sprintSince < sprintEvery) yield false;
                    b.sprintSince = now;     // a breach a second of running, never on the first step
                    yield true;
                }
            };
            b.jumps = jumps;
            b.cooldown = cd;
            if (now < b.from) {
                if ((b.from - now) % 10 == 0)
                    ctx.host().flash(tp, "<#8e24aa><b>금제</b> <#ff5252>" + b.ban.word + " 금지 <gray>· 곧 시작", 1000);
                continue;
            }
            if (now % 20 == 0) ctx.host().flash(tp, "<#8e24aa><b>금제</b> <#ff5252>" + b.ban.word + " 금지 <gray>· " + (b.until - now + 19) / 20 + "초", 1100);
            if (!broke || now - b.lastPunish < 6) continue;
            b.lastPunish = now;
            if (++b.punished >= p.integer("ban_max_hits")) b.until = now + 1;
            ctx.damage(t, dmg, Hit.Kind.ULTIMATE);
            Location at = Ctx.middle(t);
            // a breach: the circle snaps shut under them, a bone-white flash, chains breaking
            breach(VfxWorld.ult(ctx), VfxWorld.v(at), VfxWorld.v(t.getLocation()), ctx.spec().palette());
            MindCues.sound(at, "curse.breach", 1.1f, 1f, Sound.ENTITY_EVOKER_FANGS_ATTACK, 0.9f, 1.2f);
            Fx.sound(at, Sound.BLOCK_CHAIN_BREAK, 1f, 0.7f);
            Fx.hitStop(ctx, t, 2, null);
            ctx.host().flash(tp, "<#ff5252><b>" + b.ban.word + " 금지!</b> <gray>-" + Params.format(dmg), 1000);
        }
    }

    @Override
    public void end() {
        for (ItemDisplay m : marks.values()) if (m.isValid()) m.remove();
        marks.clear();
        banned.clear();
        cursedUntil.clear();
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: drawn through a sink, so a test draws them as the match does)
    // ------------------------------------------------------------------------------------------

    /** A cursed body sheds a slow violet wisp. */
    static void wisp(Sink s, V feet, Palette p) {
        V at = feet.add(V.random().flat(), 0.3).up(0.2 + Math.random() * 1.4);
        s.trail(at, at.up(0.9), p.body(), 12);
    }

    /** 저주: a violet needle-thread shot into them, the hex flaring on the body with a soul torn loose. */
    static void hex(Sink s, V hand, V mid, Palette p) {
        Vfx.beam(s, hand, mid, p, 0.3, 4);
        s.later(2, () -> {
            Vfx.strike(s, mid, hand, p, 1.2);
            s.fling(Kind.SOUL, mid, new V(0, 0.06, 0), 0);
        });
    }

    /** A tick of the curse: the hex gnawing (a dark flare, motes pulled off upward). */
    static void bite(Sink s, V mid, Palette p) {
        for (int i = 0; i < 4; i++) s.dust(mid.add(V.random(), 0.25), p.body(), p.edge(), 1.1f);
        for (int i = 0; i < 5; i++) {
            V o = mid.add(V.random(), 0.3);
            s.trail(o, o.up(0.8).add(V.random(), 0.2), i == 0 ? p.core() : p.body(), 8);
        }
        s.fling(Kind.SOUL, mid, new V(0, 0.04, 0), 0);
    }

    /** 금제: a seal of violet racing out over the floor, a ring at chest height closing the circle. */
    static void seal(Sink s, V feet, Palette p, double r) {
        s.spawn(Kind.FLASH, feet.up(1), 1, 0, 0, p.body());
        Vfx.shockwave(s, feet, p, r, 8);
        s.later(1, () -> Vfx.pulse(s, feet.up(1.1), V.UP, p, r * 0.6, 6));
    }

    /** A banned foe: caught for a moment in a cage of violet lattice. */
    static void bind(Sink s, V mid, Palette p) {
        Vfx.dome(s, mid, p, 1.0, 12, true);
    }

    /** A ban broken: the hex snaps shut on them (a heavy strike from above, a ring off their feet). */
    static void breach(Sink s, V mid, V feet, Palette p) {
        Vfx.strike(s, mid, mid.up(2), p, 2);
        Vfx.pulse(s, feet.up(0.15), V.UP, p, 1.6, 4);
    }
}
