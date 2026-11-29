package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Params;
import dev.stsv.core.minigame.ability.kit.Result;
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
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 저주술사 (curse): a doll's needle; the curse's rules are written over the victim's head, and breaking them hurts.
 * <ul>
 *   <li>passive 낙인: whoever bears one of my curses glows to me through walls (a curse mark only I see)</li>
 *   <li>active 저주: the foe in sight is cursed for a while: turning their back on me hurts every half second. They
 *       see an eye over their own head, a sign ("마주 봐"), and a purple thread pointing at me, so they always know
 *       which way to face</li>
 *   <li>ultimate 금제: every foe near me gets one ban for a while (점프 · 달리기 · 스킬, by lot), written over their
 *       head for all to see; after a short grace (time to read it) every breach hurts</li>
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
        final long from, until;
        int jumps, cooldown;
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
        Fx.slash(me, VIOLET, 1.5, false);
        // the thrust: a thin violet line straight out from the hand, fading to the whisper's green
        Location eye = me.getEyeLocation().add(0, -0.35, 0);
        Vector f = eye.getDirection();
        MindCues.fadeLine(eye.clone().add(f.clone().multiply(0.6)), eye.clone().add(f.clone().multiply(2.6)), 0.22, VIOLET, WHISPER, 0.6f);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_WEAK, 0.5f, 1.6f);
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
            if (now % 6 == 0) MindCues.fade(t.getLocation().add(0, 0.2 + ThreadLocalRandom.current().nextDouble(1.4), 0), VIOLET, WHISPER, 0.8f, 1, 0.25);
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
        // the needle's thread runs out to them over a few ticks; it pricks; a curse circle opens under them and an
        // eye over their head (everyone sees both)
        Location a = me.getEyeLocation().add(0, -0.3, 0), b = Ctx.middle(t);
        MindCues.sound(me.getLocation(), "curse.hex", 1f, 1f, Sound.ENTITY_EVOKER_PREPARE_ATTACK, 0.9f, 1.3f);
        MindCues.fade(a, VIOLET, WHISPER, 1f, 8, 0.15);
        int run = 4;
        ctx.repeat(run, 1, (task, i) -> {
            Location p0 = a.clone().add(b.toVector().subtract(a.toVector()).multiply(i / (double) run));
            Location p1 = a.clone().add(b.toVector().subtract(a.toVector()).multiply((i + 1) / (double) run));
            MindCues.fadeLine(p0, p1, 0.2, VIOLET, WHISPER, 1f);
            Fx.particle(p1, Particle.ENCHANT, 3, 0.1, 0.3);
        }).then(() -> {
            if (!t.isValid()) return;
            Location h = Ctx.middle(t);
            MindCues.sound(h, "curse.pierce", 1.1f, 0.85f, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 0.35f, 1.6f);
            MindCues.impact(ctx, h, VIOLET, WHISPER, 1);
            Fx.particle(h, Particle.WITCH, 20, 0.3, 0.05);
            Fx.hitStop(ctx, t, 2, null);
        });
        ItemDisplay circle = MindCues.decal(ctx, t.getLocation(), "ability_fx_sigil", Material.PURPLE_CARPET, 1.1f, ticks);
        if (circle != null) ctx.repeat(ticks / 2, 2, (task, i) -> {
            if (!circle.isValid() || !t.isValid()) {
                task.cancel();
                return;
            }
            Location g = Models.ground(ctx, t.getLocation(), 4);
            if (g != null) {
                g.add(0, 0.04, 0);
                g.setYaw(circle.getLocation().getYaw() + 4f);
                circle.teleport(g);
            }
        });
        ItemDisplay eye = ctx.sprite(t.getLocation().add(0, t.getHeight() + 0.6, 0), "ability_icon_curse", Material.ENDER_EYE, 0.5f, Display.Billboard.CENTER, true);
        ctx.track(eye, ticks);
        me.hideEntity(ctx.host().plugin(), eye);     // I have my own mark (낙인), seen through walls
        MindCues.pop(ctx, eye, 0.5f);
        MindCues.follow(ctx, eye, t, 0.6, ticks);
        if (t instanceof Player tp) ctx.host().flash(tp, "<#8e24aa><b>저주</b> <white>그를 마주 봐라 <gray>· 등을 보이면 아프다", 2200);
        double each = p.num("curse_dps") / 2;
        double cone = p.num("curse_cone");
        ctx.repeat(ticks / 10, 10, (task, i) -> {
            if (!t.isValid() || !ctx.isEnemy(t) || !me.isValid()) {
                task.cancel();
                return;
            }
            Location tl = t.getLocation();
            Vector look = tl.getDirection();
            Vector to = me.getLocation().toVector().subtract(tl.toVector());
            // the thread from their chest towards me: they can always see where to turn
            if (t instanceof Player tp) {
                Location chest = Ctx.middle(t);
                Vector d = to.clone().setY(0);
                if (d.lengthSquared() > 1e-6) d.normalize();
                for (int k = 1; k <= 6; k++)
                    tp.spawnParticle(Particle.DUST, chest.clone().add(d.clone().multiply(0.4 + k * 0.35)), 1, 0, 0, 0, 0, Fx.dust(VIOLET, 0.9f));
            }
            if (i == 0 || !turnedAway(look.getX(), look.getZ(), to.getX(), to.getZ(), cone)) return;   // a beat to turn round first
            ctx.damage(t, each, Hit.Kind.ACTIVE);
            // the needle into the back: a short stab of violet coming in from behind, the whisper rising off it
            Vector backDir = look.clone().setY(0);
            if (backDir.lengthSquared() > 1e-6) backDir.normalize();
            Location back = tl.clone().add(backDir.clone().multiply(-0.4)).add(0, 1.2, 0);
            MindCues.fadeLine(back.clone().add(backDir.clone().multiply(-1.2)), back, 0.15, BONE, VIOLET, 0.8f);
            MindCues.fade(back, VIOLET, WHISPER, 1.3f, 8, 0.2);
            Fx.dust(back.clone().add(0, 0.3, 0), WHISPER, 0.8f, 4, 0.15);
            Fx.particle(back, Particle.SOUL, 2, 0.1, 0.03);
            MindCues.sound(tl, "curse.pierce", 0.8f, 0.7f, Sound.ENTITY_VEX_HURT, 0.6f, 0.5f);
            if (t instanceof Player tp) ctx.host().flash(tp, "<#8e24aa>등이 저리다 <gray>· 마주 봐라", 900);
        }).then(() -> {
            if (!t.isValid()) return;
            Fx.particle(Ctx.middle(t), Particle.SMOKE, 8, 0.2, 0.02);
            MindCues.fade(Ctx.middle(t), VIOLET, 0x303030, 0.9f, 8, 0.3);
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
        // the seal: a great curse circle stamped under the curser, a violet dome, everyone near frozen a beat and
        // shown the curser's card; then a chain to each foe and their rule written over them
        MindCues.sound(c, "curse.ban", 1.4f, 1f, Sound.ENTITY_EVOKER_CAST_SPELL, 1.1f, 0.6f);
        Fx.sound(c, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 0.6f, 0.8f);
        Fx.sound(c, Sound.BLOCK_ANVIL_LAND, 0.6f, 0.5f);
        ItemDisplay seal = MindCues.decal(ctx, c, "ability_fx_sigil", Material.PURPLE_CARPET, 4.5f, grace + 30);
        if (seal != null) ctx.repeat((grace + 30) / 2, 2, (task, i) -> {
            if (!seal.isValid()) return;
            Location l = seal.getLocation();
            l.setYaw(l.getYaw() + 3f);
            seal.teleport(l);
        });
        MindCues.wave(ctx, c.clone().add(0, 0.15, 0), 0.5, 6, 6, VIOLET, WHISPER, 1.5f);
        MindCues.debris(c, 16, 1.0);
        Fx.particle(c.clone().add(0, 1.5, 0), Particle.WITCH, 40, 0.8, 0.1);
        Fx.shakeAround(c, 8, ctx.audience());
        MindCues.signature(ctx, c, p.num("ban_radius"), VIOLET, 3);
        for (LivingEntity t : foes) {
            Ban ban = Ban.pick(ThreadLocalRandom.current().nextDouble());
            Banned b = new Banned(t, ban, ctx.now() + grace, ctx.now() + grace + ticks);
            if (t instanceof Player tp) {
                b.jumps = tp.getStatistic(Statistic.JUMP);
                b.cooldown = ctx.host().cooldown(tp.getUniqueId());
            }
            banned.put(t.getUniqueId(), b);
            brand(t, grace + ticks);
            MindCues.fadeLine(Ctx.middle(me), Ctx.middle(t), 0.3, VIOLET, BONE, 0.9f);
            MindCues.decal(ctx, t.getLocation(), "ability_fx_sigil", Material.PURPLE_CARPET, 1.2f, grace + 12);
            MindCues.fade(Ctx.middle(t), VIOLET, BONE, 1.2f, 10, 0.3);
            // the rule, over their head, for everyone: a red slash through the banned move
            TextDisplay sign = MindCues.sign(ctx, t.getLocation().add(0, t.getHeight() + 0.8, 0), "<white><b><st>" + ban.word + "</st></b> <#ff5252><b>금지", 1.3f,
                    grace + ticks, null, false);
            MindCues.pop(ctx, sign, 1.3f);
            MindCues.follow(ctx, sign, t, 0.8, grace + ticks);
            Fx.sound(t.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 0.6f);
        }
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
                    if (b.sprintSince < 0) b.sprintSince = now;
                    yield (now - b.sprintSince) % sprintEvery == 0;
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
            ctx.damage(t, dmg, Hit.Kind.ULTIMATE);
            Location at = Ctx.middle(t);
            // a breach: the circle snaps shut under them, a bone-white flash, chains breaking
            MindCues.impact(ctx, at, VIOLET, BONE, 2);
            Fx.dust(at, BONE, 1f, 6, 0.4);
            ItemDisplay snap = MindCues.decal(ctx, t.getLocation(), "ability_fx_sigil", Material.PURPLE_CARPET, 1.8f, 6);
            if (snap != null) ctx.later(5, () -> Models.pose(snap, new Vector3f(), new Quaternionf(), 0.4f, 3));
            MindCues.debris(t.getLocation(), 8, 0.35);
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
}
