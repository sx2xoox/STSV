package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Limits.Tier;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.StageScene;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The skills of gambler, disguise, curse, mirror, vampire, meteor, phoenix, dragon and illusion drawn with the stage,
 * played as their abilities play them into a recorder: each stays inside its tier's display budget, leaves nothing
 * behind, and is written to build/stagefx/&lt;id&gt;_active.json / _ult.json for tools/abilityfx/stage_preview.py.
 * (The abilities' own displays, the die, the wings, the dragon, are shown here as sprites of the same models.)
 */
class StageLooksCTest {

    static final V EYE = StageScene.EYE, LOOK = StageScene.LOOK, O = new V(0, 0, 0);
    static final V[] DUMMY = {new V(0, 0, 8), new V(2.6, 0, 9.6), new V(-2.4, 0, 6.4)};

    private static V body(int i) {
        return DUMMY[i].up(0.99);
    }

    private static StageScene scene(String name, int ticks) {
        StageScene sc = new StageScene(name).ticks(ticks);
        for (V d : DUMMY) sc.dummy(d);
        return sc.camera(-6.2, 4.4, -2.6, 0.2, 1.0, 5.6);
    }

    /** Dummies close round the caster (the skills that burst round their caster). */
    private static StageScene near(String name, int ticks, V... dummies) {
        StageScene sc = new StageScene(name).ticks(ticks);
        for (V d : dummies) sc.dummy(d);
        return sc.camera(-7.5, 6.2, -5.5, 0, 0.8, 1.2);
    }

    private static void check(StageScene sc, Tier tier, int casts) throws Exception {
        sc.record().write();
        Limits lim = Limits.DEFAULT;
        assertTrue(sc.rec.spawned() >= 6, "draws too little: " + sc.rec.spawned());
        assertTrue(sc.rec.spawned() <= lim.of(tier) * casts, sc.rec.spawned() + " displays (budget " + lim.of(tier) + " x " + casts + ")");
        assertTrue(sc.rec.peak() <= lim.perPlayer(), sc.rec.peak() + " displays at once");
        assertEquals(0, sc.rec.live(), "displays left behind");
        assertTrue(sc.rec.worstTick() <= 60, sc.rec.worstTick() + " packets in one tick");
    }

    /** One cast of a tier playing sprites at a place: every sprite must fit the tier's budget. */
    private static Cast cast(StagePlayer st, Tier tier) {
        return st.cast(StageScene.OWNER, tier);
    }

    private static void fits(Tier tier, List<Sprite> sprites, String what) {
        assertTrue(sprites.size() <= Limits.DEFAULT.of(tier), what + ": " + sprites.size() + " sprites in one cast (budget " + Limits.DEFAULT.of(tier) + ")");
    }

    /** A prop of the ability's own (a model moved by its code), as a sprite: from a to b over ticks, then held. */
    private static List<Sprite> prop(String model, Pose a, Pose b, int ticks, int hold) {
        return List.of(Sprite.model(model).from(a).to(b, ticks).hold(hold));
    }

    @Test
    void gambler() throws Exception {
        Palette p = StageScene.spec("gambler").palette();
        V hand = EYE.add(LOOK, 0.6).up(-0.3), land = new V(0, 0, 2.4), die = land.up(0.19);
        // 주사위: the throw, two skips, a 6 (the gold card flung at the first dummy), then a 5 beside it for the fireworks
        StageScene a = scene("gambler_active", 72).sheet(3, 9, 13, 15, 18, 22, 25, 28);
        Cast[] c = new Cast[2];
        V[] at = {hand};
        boolean[] over = new boolean[2];
        a.at(2, st -> {
            c[0] = cast(st, Tier.ACTIVE);
            c[0].play(Place.look(hand, LOOK), GamblerLooks.flick(p));
            c[0].follow(() -> over[0] ? null : Place.at(at[0]), GamblerLooks.rolling(p, 14));
            // the die itself (the ability's display)
            c[0].follow(() -> Place.at(at[0]), List.of(Sprite.model("ability_fx_die").from(Pose.of(0, 0, 0, Turn.none(), 0.9))
                    .to(Pose.of(0, 0, 0, Turn.x(170), 0.9), 4).to(Pose.of(0, 0, 0, Turn.of(Turn.x(340), Turn.z(120)), 0.9), 4).to(Pose.of(0, 0, 0, Turn.x(180), 0.9), 4).hold(22).gone(4)));
        });
        for (int i = 0; i < 12; i++) {
            double t = (i + 1) / 12.0, h = t < 0.65 ? Math.sin(t / 0.65 * Math.PI) * 0.9 : Math.sin((t - 0.65) / 0.35 * Math.PI) * 0.25;
            V pos = hand.lerp(die, t).up(h + (hand.y() - die.y()) * (Math.min(1, t / 0.65) - t) * -1);
            a.at(3 + i, st -> at[0] = pos);
            if (i == 7 || i == 11) a.at(3 + i, st -> c[0].play(Place.at(land), GamblerLooks.skip(p)));
        }
        a.at(15, st -> {
            over[0] = true;
            c[0].play(Place.at(land), GamblerLooks.land(p, 6));
        });
        V[] card = {EYE.add(LOOK, 0.6)};
        a.at(21, st -> {
            c[1] = cast(st, Tier.ACTIVE);
            c[1].follow(() -> over[1] ? null : Place.look(card[0], body(0).sub(card[0])), true, StageKitC.comet(GamblerLooks.LUCKY, 16, 1.9, 4.2));
            c[1].follow(() -> over[1] ? null : Place.look(card[0], body(0).sub(card[0])), true, List.of(Sprite.model(GamblerLooks.GOLD_CARD)
                    .from(Pose.of(0, 0, 0, Turn.x(-90), 3)).to(Pose.of(0, 0, 0, Turn.of(Turn.y(160), Turn.x(-90)), 3), 3).to(Pose.of(0, 0, 0, Turn.of(Turn.y(320), Turn.x(-90)), 3), 3).hold(9)));
            c[1].follow(() -> Place.at(O), Looks.aura(GamblerLooks.LUCKY, 0.9, 40));
        });
        for (int t = 22; t < 27; t++) a.at(t, st -> card[0] = card[0].add(body(0).sub(card[0]).norm(), 1.5));
        a.at(27, st -> {
            over[1] = true;
            c[1].play(Place.at(body(0)), GamblerLooks.cardHit(GamblerLooks.LUCKY, true));
        });
        check(a, Tier.ACTIVE, 2);
        fits(Tier.ACTIVE, Looks.all(GamblerLooks.flick(p), GamblerLooks.rolling(p, 14), GamblerLooks.skip(p), GamblerLooks.skip(p), GamblerLooks.land(p, 6)), "gambler roll");
        // the other faces, side by side: 2 (the chain and the shackle), 4 (health), 5 (fireworks)
        StageScene f = near("gambler_faces", 64, new V(2.5, 0, 3), new V(-3, 0, 2.5)).sheet(2, 4, 6, 9, 12, 16, 20, 26);
        f.at(2, st -> {
            Cast k = cast(st, Tier.ACTIVE);
            k.play(Place.at(O), GamblerLooks.fireworks(p, 6));
            for (V d : new V[]{new V(2.5, 0, 3), new V(-3, 0, 2.5)}) cast(st, Tier.BASIC).play(Place.at(d.up(0.99)), StageKitC.hit(p, 1));
        });
        f.at(20, st -> {
            Cast k = cast(st, Tier.ACTIVE);
            k.play(Place.at(new V(0, 0.19, 2.4)), GamblerLooks.hobble(new V(2.5, 0, 3).sub(new V(0, 0.19, 2.4))));
            k.follow(() -> Place.at(new V(2.5, 0, 3)), Sprite.delayed(GamblerLooks.shackle(22), 2));
            cast(st, Tier.ACTIVE).follow(() -> Place.at(O), GamblerLooks.heal(p));
        });
        check(f, Tier.ACTIVE, 3);
        fits(Tier.ACTIVE, GamblerLooks.fireworks(p, 6), "gambler fireworks");
        // 올인: the wheel for 0.6 s, then 잭팟
        V[] foes = {new V(3.5, 0, 4), new V(-4, 0, 2), new V(1, 0, -5)};
        StageScene u = near("gambler_ult", 72, foes).camera(-9.5, 8.0, -7.5, 0, 1.4, 1.0).sheet(2, 5, 9, 12, 14, 16, 19, 24);
        u.at(2, st -> cast(st, Tier.ULTIMATE).follow(() -> Place.at(O), GamblerLooks.wheel(p, 12, 6)));
        u.at(14, st -> {
            Cast k = cast(st, Tier.ULTIMATE);
            k.play(Place.at(O), GamblerLooks.payout(GamblerLooks.LUCKY, 10, true));
            k.follow(() -> Place.at(O), Looks.aura(GamblerLooks.LUCKY, 0.9, 40));
            for (V d : foes) cast(st, Tier.BASIC).play(Place.at(d.up(0.99)), Sprite.delayed(StageKitC.hit(GamblerLooks.LUCKY, 1.6), 2));
        });
        check(u, Tier.ULTIMATE, 3);
        fits(Tier.ULTIMATE, Looks.all(GamblerLooks.payout(GamblerLooks.LUCKY, 10, true), Looks.aura(GamblerLooks.LUCKY, 0.9, 40)), "gambler jackpot");
        fits(Tier.BASIC, GamblerLooks.luck(2, 20), "gambler luck");
    }

    /** A point moving from a to b between two ticks of a scene (a dash, a projectile): the holder is updated every tick. */
    private static V[] moving(StageScene sc, int t0, int t1, V a, V b) {
        V[] at = {a};
        for (int t = t0 + 1; t <= t1; t++) {
            V pos = a.lerp(b, (t - t0) / (double) (t1 - t0));
            sc.at(t, st -> at[0] = pos);
        }
        return at;
    }

    @Test
    void disguise() throws Exception {
        Palette p = StageScene.spec("disguise").palette(), theirs = StageScene.spec("pyro").palette();
        V foe = new V(1.8, 0, 2.6);
        // 사물 위장: the smoke bomb, the prop standing there, the pop out of it, the ambush on a foe beside it
        StageScene a = near("disguise_active", 60, foe).camera(-5.2, 4.2, -4.4, 0.4, 1.0, 1.0).sheet(1, 3, 5, 8, 12, 27, 30, 33);
        a.at(2, st -> {
            Cast c = cast(st, Tier.ACTIVE);
            c.play(Place.at(O), DisguiseLooks.smokeBomb(p));
            c.play(Place.at(O), List.of(Sprite.block(Material.HAY_BLOCK).at(3).from(Pose.of(0, 0.5, 0, Turn.none(), 0.3)).to(Pose.of(0, 0.5, 0, Turn.none(), 1), 2).hold(20)));
        });
        a.at(27, st -> cast(st, Tier.ACTIVE).play(Place.at(O), DisguiseLooks.pop(p)));
        a.at(31, st -> cast(st, Tier.ACTIVE).play(Place.at(foe.up(0.99)), DisguiseLooks.ambush(p)));
        check(a, Tier.ACTIVE, 3);
        fits(Tier.ACTIVE, DisguiseLooks.smokeBomb(p), "disguise smoke bomb");
        fits(Tier.ACTIVE, DisguiseLooks.ambush(p), "disguise ambush");
        // 능력 복사: a pyro's mask torn off and flown to the thief
        StageScene u = scene("disguise_ult", 60).sheet(1, 3, 5, 7, 9, 11, 13, 17);
        V face = body(0).up(0.5);
        u.at(2, st -> {
            Cast c = cast(st, Tier.ULTIMATE);
            c.follow(() -> Place.at(DUMMY[0]), Looks.aura(theirs, 0.9, 30));
            c.play(Place.at(face), DisguiseLooks.steal(theirs, new V(0, 1.49, 0).sub(face), 8));
        });
        u.at(10, st -> {
            Cast c = cast(st, Tier.ULTIMATE);
            c.play(Place.at(O), DisguiseLooks.worn(theirs));
            c.follow(() -> Place.at(O), Looks.aura(theirs, 0.9, 24));
        });
        u.at(20, st -> cast(st, Tier.BASIC).follow(() -> Place.at(O), DisguiseLooks.held(theirs, 20)));
        check(u, Tier.ULTIMATE, 1);
    }

    @Test
    void curse() throws Exception {
        Palette p = StageScene.spec("curse").palette();
        V hand = EYE.up(-0.3).add(LOOK, 1.1);
        // 저주: the needle's thread, the circle opening under the foe, two bites of it
        StageScene a = scene("curse_active", 60).camera(-5.0, 4.0, 1.0, 0.2, 1.0, 6.4).sheet(1, 3, 5, 7, 10, 14, 22, 24);
        a.at(2, st -> {
            Cast c = cast(st, Tier.ACTIVE);
            c.play(Place.at(hand), CurseLooks.needle(p, body(0).sub(hand)));
            c.follow(() -> Place.at(DUMMY[0]), Sprite.delayed(CurseLooks.hex(p, 0.99), 2));
        });
        for (int t = 22; t <= 42; t += 10) a.at(t, st -> cast(st, Tier.BASIC).play(Place.at(DUMMY[0]), CurseLooks.bite(p, 0.99)));
        check(a, Tier.ACTIVE, 2);
        fits(Tier.ACTIVE, Looks.all(CurseLooks.needle(p, body(0).sub(hand)), CurseLooks.hex(p, 0.99)), "curse hex");
        fits(Tier.BASIC, CurseLooks.bite(p, 0.99), "curse bite");
        // 금제: the great circle, three foes bound, one of them breaking the ban
        V[] foes = {new V(3.5, 0, 4), new V(-4.5, 0, 2), new V(1, 0, -5)};
        StageScene u = near("curse_ult", 64, foes).camera(-10.5, 9.5, -8.5, 0, 0.6, 0.6).sheet(1, 3, 5, 8, 11, 15, 33, 36);
        u.at(2, st -> {
            Cast c = cast(st, Tier.ULTIMATE);
            c.play(Place.at(O), CurseLooks.seal(p, 10, 40));
            for (int k = 0; k < 3; k++) {
                V f = foes[k];
                c.follow(() -> Place.at(f), Sprite.delayed(CurseLooks.bind(p, 0.99), 4 + 2 * k));
            }
        });
        u.at(34, st -> cast(st, Tier.ACTIVE).play(Place.at(foes[0]), CurseLooks.breach(p, 0.99)));
        check(u, Tier.ULTIMATE, 1);
    }

    @Test
    void mirror() throws Exception {
        Palette p = StageScene.spec("mirror").palette();
        V c = new V(0, 0, 1.6);
        // 반사막: the wall for two seconds, a shot swallowed and thrown back, the wall breaking
        StageScene a = scene("mirror_active", 76).camera(-4.6, 3.6, -3.4, 0.2, 1.2, 4.6).sheet(1, 3, 5, 9, 16, 19, 43, 46);
        boolean[] over = {false};
        Cast[] cs = new Cast[1];
        a.at(2, st -> {
            cs[0] = cast(st, Tier.ACTIVE);
            cs[0].follow(() -> Place.facing(c, LOOK), true, MirrorLooks.wall(p, 1.5, 2.6, 40));
            // the panes (the ability's own block displays)
            cs[0].play(Place.at(c), List.of(Sprite.block(Material.WHITE_STAINED_GLASS).from(Pose.of(0, 0.1, 0, Turn.none(), 3, 0.1, 0.08)).to(Pose.of(0, 1.3, 0, Turn.none(), 3, 2.6, 0.08), 3).hold(37),
                    Sprite.block(Material.IRON_BLOCK).from(Pose.of(0, 0.07, 0, Turn.none(), 3.2, 0.14, 0.16)).to(Pose.of(0, 2.62, 0, Turn.none(), 3.2, 0.14, 0.16), 3).hold(37),
                    Sprite.block(Material.IRON_BLOCK).from(Pose.of(0, 0, 0, Turn.none(), 3.2, 0.14, 0.16)).hold(40)));
        });
        V hit = new V(0.4, 1.3, 1.7);
        V[] shard = moving(a, 16, 20, hit, body(0));
        a.at(16, st -> {
            Cast k = cast(st, Tier.ACTIVE);
            cs[0] = k;
            k.play(Place.look(hit, body(0).sub(hit)), MirrorLooks.bounce(p));
            k.follow(() -> over[0] ? null : Place.look(shard[0], body(0).sub(hit)), true, StageKitC.comet(p, 27, 1.3, 2.8));
            k.follow(() -> over[0] ? null : Place.look(shard[0], body(0).sub(hit)), true, List.of(Sprite.model(MirrorLooks.SHARD).from(Pose.of(0, 0, 0, Turn.x(90), 1.1)).hold(30)));
        });
        a.at(20, st -> {
            over[0] = true;
            cs[0].play(Place.at(body(0)), MirrorLooks.shardHit(p));
        });
        a.at(42, st -> cast(st, Tier.ACTIVE).play(Place.facing(c.up(1.3), LOOK), MirrorLooks.shatter(p, 1.5, 2.6)));
        check(a, Tier.ACTIVE, 3);
        fits(Tier.ACTIVE, MirrorLooks.wall(p, 1.5, 2.6, 40), "mirror wall");
        fits(Tier.ACTIVE, MirrorLooks.shatter(p, 1.5, 2.6), "mirror shatter");
        // 되갚음: the burst on three foes, the shards on guard, a hit thrown back
        V[] foes = {new V(3, 0, 2.5), new V(-3.5, 0, 1.5), new V(0.5, 0, -4)};
        StageScene u = near("mirror_ult", 104, foes).sheet(1, 3, 5, 7, 10, 14, 30, 32);
        u.at(2, st -> {
            Cast k = cast(st, Tier.ULTIMATE);
            k.play(Place.at(O), MirrorLooks.burst(p, 5));
            k.follow(() -> Place.at(O), MirrorLooks.guard(p, 80));
            for (V f : foes) cast(st, Tier.BASIC).play(Place.at(f.up(0.99)), Sprite.delayed(StageKitC.hit(p, 1.5), 2));
        });
        u.at(31, st -> cast(st, Tier.BASIC).play(Place.at(new V(0, 0.99, 0)), MirrorLooks.retort(p, foes[1].up(0.99).sub(new V(0, 0.99, 0)), true)));
        check(u, Tier.ULTIMATE, 2);
        fits(Tier.ULTIMATE, Looks.all(MirrorLooks.burst(p, 5), MirrorLooks.guard(p, 80)), "mirror payback");
        fits(Tier.BASIC, MirrorLooks.retort(p, new V(3, 0, 3), true), "mirror retort");
    }

    @Test
    void vampire() throws Exception {
        Palette p = StageScene.spec("vampire").palette();
        // 박쥐 떼: six blocks in five ticks through a foe, the swarm round the body and breaking away
        V foe = new V(0.5, 0, 3.2), end = new V(0, 0, 6);
        StageScene a = new StageScene("vampire_active").ticks(40).dummy(foe).dummy(new V(-2.5, 0, 8)).camera(-6.0, 4.2, 0.6, 0.2, 1.0, 4.2).casterPath(2, 7, end)
                .sheet(1, 2, 3, 4, 5, 7, 10, 13);
        V[] me = moving(a, 2, 7, O, end);
        Cast[] cs = new Cast[1];
        a.at(2, st -> {
            cs[0] = cast(st, Tier.ACTIVE);
            cs[0].play(Place.at(O), VampireLooks.takeoff(p));
            cs[0].follow(() -> Place.facing(me[0], LOOK), VampireLooks.swarm(p, 5));
        });
        a.at(5, st -> {
            cast(st, Tier.BASIC).play(Place.at(foe.up(0.99)), StageKitC.hit(p, 1.1));
            cast(st, Tier.BASIC).play(Place.at(foe.up(0.99)), VampireLooks.drink(p, me[0].up(0.99).sub(foe.up(0.99)), 3));
        });
        a.at(7, st -> cs[0].play(Place.facing(O, LOOK), Looks.dash(p, 6, 1.0)));
        check(a, Tier.ACTIVE, 2);
        fits(Tier.ACTIVE, Looks.all(VampireLooks.takeoff(p), VampireLooks.swarm(p, 5), Looks.dash(p, 6, 1.0)), "vampire swarm");
        // 피의 밤: three seconds of it, foes drained every half second
        V[] foes = {new V(3.5, 0, 3), new V(-4, 0, 2), new V(1, 0, -4.5)};
        StageScene u = near("vampire_ult", 84, foes).camera(-10.0, 8.5, -8.0, 0, 1.8, 0.4).sheet(1, 3, 6, 10, 14, 30, 60, 66);
        u.at(2, st -> cast(st, Tier.ULTIMATE).follow(() -> Place.at(O), VampireLooks.night(p, 7, 60)));
        for (int t = 12; t <= 52; t += 10) u.at(t, st -> {
            for (V f : foes) cast(st, Tier.BASIC).play(Place.at(f.up(0.99)), VampireLooks.drain(p, new V(0, 0.99, 0).sub(f.up(0.99))));
        });
        check(u, Tier.ULTIMATE, 3);
        fits(Tier.ULTIMATE, VampireLooks.night(p, 7, 60), "vampire night");
        fits(Tier.BASIC, VampireLooks.drain(p, new V(3, 0, 3)), "vampire drain");
    }

    @Test
    void meteor() throws Exception {
        Palette p = StageScene.spec("meteor").palette();
        V tip = EYE.add(LOOK, 0.9).up(0.45), g = DUMMY[0];
        // 별똥: the call, the star down in 0.4 s, then the third mark bursting over a foe's head
        StageScene a = scene("meteor_active", 64).camera(-7.4, 5.0, -3.4, 0.2, 2.4, 6.0).sheet(1, 4, 7, 9, 10, 12, 15, 33);
        a.at(2, st -> {
            Cast c = cast(st, Tier.ACTIVE);
            c.play(Place.at(tip), MeteorLooks.call(p, 3));
            c.play(Place.at(g), MeteorLooks.star(p, Meteor.sky(g, O, false).sub(g), 2.5, 8, false));
        });
        V head = DUMMY[1].up(2.5);
        a.at(30, st -> cast(st, Tier.BASIC).play(Place.at(tip), MeteorLooks.mark(p, head.sub(tip), 3)));
        a.at(32, st -> cast(st, Tier.ACTIVE).play(Place.at(head), MeteorLooks.nova(p, 1.5)));
        a.at(32, st -> cast(st, Tier.BASIC).play(Place.at(head), MeteorLooks.link(p, DUMMY[2].up(2.5).sub(head))));
        check(a, Tier.ACTIVE, 2);
        fits(Tier.ACTIVE, Looks.all(MeteorLooks.call(p, 3), MeteorLooks.star(p, new V(0, 11, -4), 2.5, 8, false)), "meteor star");
        // 대유성
        StageScene u = scene("meteor_ult", 64).camera(-9.5, 6.5, -5.0, 0.2, 3.0, 6.6).sheet(1, 4, 8, 11, 12, 14, 17, 22);
        u.at(2, st -> {
            Cast c = cast(st, Tier.ULTIMATE);
            c.play(Place.at(tip), MeteorLooks.call(p, 7));
            c.play(Place.at(g), MeteorLooks.star(p, Meteor.sky(g, O, true).sub(g), 5, 10, true));
        });
        check(u, Tier.ULTIMATE, 1);
        fits(Tier.ULTIMATE, Looks.all(MeteorLooks.call(p, 7), MeteorLooks.star(p, new V(0, 13, -5), 5, 10, true)), "meteor big star");
    }

    /** The phoenix's wings and tail (the ability's own models), riding on the body at a scale, beating. */
    private static List<Sprite> wings(float scale, int ticks) {
        Sprite l = Sprite.model("ability_fx_phoenix_wing_l"), r = Sprite.model("ability_fx_phoenix_wing_r"), t = Sprite.model("ability_fx_phoenix_tail");
        Pose back = Pose.of(0, 1.35, -0.3, Turn.y(180), scale);
        l.from(back.scaled(0.05));
        r.from(back.scaled(0.05));
        t.from(Pose.of(0, 1.0, -0.35, Turn.of(Turn.y(180), Turn.x(15)), scale * 0.05));
        for (int i = 0; i < ticks; i += 3) {
            double flap = 30 * Math.sin(i * 0.5) + 12;
            l.to(back.turned(Turn.z(-flap)), 3);
            r.to(back.turned(Turn.z(flap)), 3);
            t.to(Pose.of(0, 1.0, -0.35, Turn.of(Turn.y(180), Turn.x(15 + flap * 0.1)), scale), 3);
        }
        return List.of(l.gone(4), r.gone(4), t.gone(4));
    }

    @Test
    void phoenix() throws Exception {
        Palette p = StageScene.spec("phoenix").palette();
        // 불꽃 날개: ten blocks in 0.4 s through a foe, the strip of fire left burning
        V foe = new V(0.6, 0, 5), end = new V(0, 0, 10);
        StageScene a = new StageScene("phoenix_active").ticks(84).dummy(foe).dummy(new V(-3, 0, 7)).camera(-8.5, 5.5, 0.5, 0.2, 0.8, 5.4).casterPath(2, 10, end)
                .sheet(1, 3, 5, 7, 9, 12, 20, 40);
        V[] me = moving(a, 2, 10, O, end);
        Cast[] cs = new Cast[1];
        boolean[] over = {false};
        a.at(2, st -> {
            cs[0] = cast(st, Tier.ACTIVE);
            cs[0].play(Place.facing(O, LOOK), PhoenixLooks.open(p));
            cs[0].follow(() -> over[0] ? null : Place.facing(me[0], LOOK), PhoenixLooks.wake(p, 10, 1, true));
            cs[0].follow(() -> Place.facing(me[0], LOOK), wings(0.8f, 12));
        });
        for (int i = 1; i <= 8; i++) {
            V at = O.lerp(end, i / 8.0);
            int k = i;
            a.at(2 + i, st -> cs[0].play(Place.at(at), PhoenixLooks.burn(p, 60 - k, k)));
        }
        a.at(6, st -> cast(st, Tier.BASIC).play(Place.at(foe.up(0.99)), StageKitC.hit(p, 1.2)));
        a.at(11, st -> over[0] = true);
        check(a, Tier.ACTIVE, 2);
        // 부활: the heap of ashes for a second and a half, then the rebirth
        StageScene r = near("phoenix_rebirth", 80, new V(2, 0, 2), new V(-2.2, 0, 1)).noCaster().sheet(1, 3, 6, 15, 33, 35, 38, 42);
        r.at(2, st -> {
            Cast c = cast(st, Tier.ACTIVE);
            c.play(Place.at(O.up(1)), Looks.explosion(p, 1.3, 1.0, 4));
            c.play(Place.at(O), PhoenixLooks.ashes(p, 30));
        });
        r.at(32, st -> {
            Cast c = cast(st, Tier.ULTIMATE);
            c.play(Place.at(O), PhoenixLooks.rebirth(p, 3));
            c.follow(() -> Place.at(O), Sprite.delayed(wings(1.3f, 12), 1));
        });
        check(r, Tier.ULTIMATE, 2);
        fits(Tier.ACTIVE, Looks.all(Looks.explosion(p, 1.3, 1.0, 4), PhoenixLooks.ashes(p, 30)), "phoenix ashes");
        // 불사조 변신: taking wing, two seconds of flight with fire dropped every half second
        V top = new V(0, 6, 12);
        StageScene u = scene("phoenix_ult", 80).camera(-10.5, 6.5, -4.0, 0.2, 2.6, 5.0).casterPath(2, 42, top).sheet(1, 4, 8, 12, 14, 18, 24, 30);
        V[] fly = moving(u, 2, 42, O, top);
        boolean[] done = {false};
        u.at(2, st -> {
            Cast c = cast(st, Tier.ULTIMATE);
            c.play(Place.at(O), PhoenixLooks.rebirth(p, 4));
            c.follow(() -> done[0] ? null : Place.facing(fly[0], LOOK), true, PhoenixLooks.wake(p, 42, 1.6, false));
            c.follow(() -> Place.facing(fly[0], LOOK), true, wings(1.6f, 42));
        });
        for (int t = 12; t <= 42; t += 10) u.at(t, st -> {
            V from = fly[0], gnd = new V(from.x(), 0, from.z());
            cast(st, Tier.ULTIMATE).play(Place.at(gnd.up(0.5)), PhoenixLooks.dive(p, from.sub(gnd.up(0.5)), 2.5));
        });
        u.at(44, st -> done[0] = true);
        check(u, Tier.ULTIMATE, 5);
        fits(Tier.ULTIMATE, Looks.all(PhoenixLooks.rebirth(p, 4), PhoenixLooks.wake(p, 82, 1.6, false)), "phoenix flight");
        fits(Tier.ULTIMATE, PhoenixLooks.dive(p, new V(0, 8, 0), 2.5), "phoenix dive");
    }

    /** A dragon of the pack's three pieces (the ability's own models) at a scale, its wings beating for ticks. */
    private static List<Sprite> wyrm(float scale, int ticks) {
        Sprite b = Sprite.model("ability_fx_dragon"), l = Sprite.model("ability_fx_dragon_wing_l"), r = Sprite.model("ability_fx_dragon_wing_r");
        // item displays show a model turned half round: its head (model -z) ahead
        Pose body = Pose.of(0, 0, 0, Turn.y(180), scale), sh = Pose.of(0, 0.22 * scale, 0.25 * scale, Turn.y(180), scale);
        b.from(body.scaled(0.05)).to(body, 3).hold(ticks);
        l.from(sh.scaled(0.05));
        r.from(sh.scaled(0.05));
        for (int i = 0; i < ticks; i += 4) {
            double flap = i % 8 == 0 ? 34 : 6;
            l.to(sh.turned(Turn.z(-flap)), 4);
            r.to(sh.turned(Turn.z(flap)), 4);
        }
        return List.of(b.gone(6), l.gone(6), r.gone(6));
    }

    @Test
    void dragon() throws Exception {
        Palette p = StageScene.spec("dragon").palette();
        V[] foes = {new V(0.4, 0, 5.2), new V(-1.6, 0, 4.0), new V(2.0, 0, 6.2)};
        // 새끼 용: a second of fire from the whelp on the shoulder
        V perch = new V(-0.48, 1.62, 0), jaws = perch.add(LOOK, 0.35);
        StageScene a = new StageScene("dragon_active").ticks(44).camera(-6.2, 4.4, -2.6, 0.2, 1.0, 4.2).sheet(1, 3, 5, 8, 11, 15, 19, 23);
        for (V f : foes) a.dummy(f);
        a.at(2, st -> {
            Cast c = cast(st, Tier.ACTIVE);
            c.follow(() -> Place.look(jaws, new V(0, -0.1, 1)), true, DragonLooks.breath(p, 7, Math.toRadians(25), 20, 5));
            c.play(Place.at(perch), wyrm(0.25f, 22));
        });
        for (int t = 2; t < 22; t += 5) a.at(t, st -> {
            for (V f : foes) cast(st, Tier.BASIC).play(Place.at(f.up(0.99)), DragonLooks.scorch(p, 3));
        });
        a.at(30, st -> cast(st, Tier.BASIC).play(Place.at(new V(0, 0.99, 0)), DragonLooks.scales(p)));
        check(a, Tier.ACTIVE, 2);
        fits(Tier.ACTIVE, DragonLooks.breath(p, 7, Math.toRadians(25), 20, 5), "dragon whelp breath");
        // 용의 숨결: the great dragon over the shoulders, two seconds of fire twelve blocks long
        V over = new V(0, 2.6, -1.2), mouth = over.add(LOOK, 1.45 * 1.7).up(-0.3);
        StageScene u = scene("dragon_ult", 64).dummy(new V(-3, 0, 11)).dummy(new V(3.4, 0, 5.5)).camera(-9.5, 7.0, -6.0, 0.4, 1.6, 5.0).sheet(1, 3, 5, 8, 12, 18, 26, 36);
        u.at(2, st -> {
            Cast c = cast(st, Tier.ULTIMATE);
            c.play(Place.at(O), DragonLooks.downbeat(p));
            c.play(Place.look(mouth, new V(0, -0.12, 1)), DragonLooks.roar(p));
            c.follow(() -> Place.look(mouth, new V(0, -0.12, 1)), true, DragonLooks.breath(p, 12, Math.toRadians(35), 40, 7));
            c.play(Place.at(over), wyrm(1.7f, 42));
        });
        for (int t = 2; t < 42; t += 5) u.at(t, st -> {
            for (int i = 0; i < 3; i++) cast(st, Tier.BASIC).play(Place.at(body(i)), DragonLooks.scorch(p, 4));
        });
        check(u, Tier.ULTIMATE, 2);
        fits(Tier.ULTIMATE, Looks.all(DragonLooks.downbeat(p), DragonLooks.roar(p), DragonLooks.breath(p, 12, Math.toRadians(35), 40, 7)), "dragon great breath");
    }

    @Test
    void illusion() throws Exception {
        Palette p = StageScene.spec("illusion").palette();
        // 환영 분산: what everyone sees of the split (the copies themselves are each one viewer's own)
        StageScene a = near("illusion_active", 40, new V(3, 0, 3), new V(-3, 0, 2)).camera(-5.6, 4.6, -4.6, 0, 0.9, 0.6);
        a.at(2, st -> cast(st, Tier.ACTIVE).play(Place.at(O), IllusionLooks.mirage(p, 3)));
        a.at(20, st -> cast(st, Tier.BASIC).play(Place.at(O), IllusionLooks.slip(p)));
        a.at(24, st -> cast(st, Tier.BASIC).follow(() -> Place.at(new V(1, 0, 0)), IllusionLooks.ready(p, 14)));
        check(a, Tier.ACTIVE, 2);
        fits(Tier.ACTIVE, IllusionLooks.mirage(p, 3), "illusion split");
        // 분신 돌격: three copies spring out and run at the three dummies, bursting on them (one runs out and only fades)
        StageScene u = scene("illusion_ult", 60).sheet(1, 3, 5, 8, 11, 13, 15, 18);
        Cast[] cs = new Cast[1];
        u.at(2, st -> {
            cs[0] = cast(st, Tier.ULTIMATE);
            cs[0].play(Place.at(O), IllusionLooks.mirage(p, 4));
        });
        for (int k = 0; k < 3; k++) {
            V from = new V(k == 0 ? 0 : k == 1 ? 1.1 : -1.1, 0, k == 0 ? 1.2 : -0.5), to = DUMMY[k], stop = to.add(from.sub(to).norm(), 1.6);
            int n = (int) Math.ceil(stop.sub(from).len() / 0.6);
            V[] at = moving(u, 2, 2 + n, from, stop);
            boolean[] over = {false};
            u.at(2, st -> {
                cs[0].follow(() -> over[0] ? null : Place.facing(at[0], to.sub(from)), true, IllusionLooks.chase(p, 30));
                // the copy itself (an entity in the match): a pale standing shape here
                cs[0].follow(() -> over[0] ? null : Place.facing(at[0], to.sub(from)), List.of(IllusionLooks.ghost(p, O, O, 30, true)));
            });
            boolean burst = k != 2;
            u.at(3 + n, st -> {
                over[0] = true;
                if (burst) cast(st, Tier.ACTIVE).play(Place.at(stop.up(1)), IllusionLooks.burst(p, 2.5, 1));
                else cast(st, Tier.BASIC).play(Place.at(stop), IllusionLooks.gone(p));
            });
        }
        check(u, Tier.ULTIMATE, 2);
        fits(Tier.ACTIVE, IllusionLooks.burst(p, 2.5, 1), "illusion burst");
    }
}
