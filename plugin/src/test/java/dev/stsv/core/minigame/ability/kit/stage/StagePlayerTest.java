package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.content.ModelRef;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Limits.Tier;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Run;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The stage engine: timelines become few packets, budgets hold with the important sprites first, nothing outlives its owner. */
class StagePlayerTest {

    static final UUID A = new UUID(1, 1), B = new UUID(2, 2);

    private static Sprite ring(int rank) {
        return Sprite.fx("ring").rank(rank).from(Pose.of(0, 0, 0, Turn.floor(), 0.4)).to(Pose.of(0, 0, 0, Turn.floor(), 5), 6).gone(3);
    }

    private static void run(StagePlayer st, StageRecorder rec, int ticks) {
        for (int i = 0; i < ticks; i++) {
            st.tick();
            rec.advance();
        }
    }

    @Test
    void aTimelineIsSpawnedThenToldEachKeyframeOnceAndRemoved() {
        StageRecorder rec = new StageRecorder();
        StagePlayer st = new StagePlayer(rec, Limits.DEFAULT);
        Sprite s = ring(0);
        assertEquals(10, s.life());
        st.cast(A, Tier.ACTIVE).play(Place.at(new V(0, 64, 0)), List.of(s.delayed(2)));
        assertEquals(1, st.live(A), "counted from the moment it is admitted");
        run(st, rec, 14);
        // spawn, two keyframes (6 ticks, 3 ticks): three packets for ten ticks of motion; the recorder throws if a
        // keyframe comes in the spawn's own tick
        assertEquals(3, rec.packets());
        assertTrue(rec.events.get(0).startsWith("{\"t\":2,\"op\":\"spawn\""), rec.events.get(0));
        assertTrue(rec.events.get(1).startsWith("{\"t\":3,\"op\":\"xf\"") && rec.events.get(1).endsWith("\"ticks\":6}"), rec.events.get(1));
        assertTrue(rec.events.get(2).startsWith("{\"t\":9,\"op\":\"xf\"") && rec.events.get(2).endsWith("\"ticks\":3}"), rec.events.get(2));
        assertTrue(rec.events.get(3).startsWith("{\"t\":12,\"op\":\"remove\""), rec.events.get(3));
        assertEquals(0, st.liveTotal());
        // a hold sends nothing; a recolor does
        Sprite h = Sprite.fx("glow").from(Pose.of(0, 0, 0, Turn.none(), 1)).hold(5).recolor(Tint.SMOKE).hold(2);
        st.cast(A, Tier.ACTIVE).play(Place.at(new V(0, 64, 0)), List.of(h));
        run(st, rec, 10);
        assertEquals(3 + 2, rec.packets());
        assertEquals(0, rec.live());
    }

    @Test
    void budgetsHoldAndTheImportantSpritesComeFirst() {
        StageRecorder rec = new StageRecorder();
        Limits lim = new Limits(4, 10, 20, 12, 15, 1f);
        StagePlayer st = new StagePlayer(rec, lim);
        List<Sprite> many = new ArrayList<>();
        for (int i = 0; i < 8; i++) many.add(Sprite.fx(i < 6 ? "smoke" : "flare").rank(i < 6 ? 2 : 0).from(Pose.of(0, 0, 0, Turn.none(), 1)).hold(20));
        Cast basic = st.cast(A, Tier.BASIC);
        assertEquals(4, basic.play(Place.at(new V(0, 0, 0)), many).size(), "one basic attack: four displays");
        assertEquals(0, basic.left());
        assertEquals(0, basic.play(Place.at(new V(0, 0, 0)), many).size(), "the cast is spent");
        // the two flares (rank 0) were listed last and are in; smoke filled the rest
        assertEquals(2, rec.events.stream().filter(e -> e.contains("ability_fx_sp_flare")).count());
        // per player: 12 at a time, whatever the casts
        st.cast(A, Tier.ACTIVE).play(Place.at(new V(0, 0, 0)), many);
        st.cast(A, Tier.ACTIVE).play(Place.at(new V(0, 0, 0)), many);
        assertEquals(12, st.live(A));
        // the whole match: 15
        st.cast(B, Tier.ULTIMATE).play(Place.at(new V(0, 0, 0)), many);
        assertEquals(15, st.liveTotal());
        assertEquals(3, st.live(B));
        // an owner released: theirs go at once, the other's stay
        st.release(A);
        assertEquals(3, st.liveTotal());
        assertEquals(3, rec.live());
        st.releaseAll();
        assertEquals(0, rec.live());
        assertEquals(0, st.liveTotal());
        run(st, rec, 30);
        assertEquals(0, rec.live());
        // the defaults are sane and what the bundled config says
        YamlConfiguration cfg = new YamlConfiguration();
        assertTrue(Limits.DEFAULT.basic() <= 20 && Limits.DEFAULT.ultimate() <= 100 && Limits.DEFAULT.perPlayer() <= 160 && Limits.DEFAULT.global() <= 500);
        try {
            cfg.loadFromString(Files.readString(java.nio.file.Path.of("src/main/resources/config.yml")));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        assertEquals(Limits.DEFAULT.basic(), cfg.getInt("minigames.ability.fx.basic-sprites"));
        assertEquals(Limits.DEFAULT.active(), cfg.getInt("minigames.ability.fx.active-sprites"));
        assertEquals(Limits.DEFAULT.ultimate(), cfg.getInt("minigames.ability.fx.ultimate-sprites"));
        assertEquals(Limits.DEFAULT.perPlayer(), cfg.getInt("minigames.ability.fx.per-player"));
        assertEquals(Limits.DEFAULT.global(), cfg.getInt("minigames.ability.fx.global"));
    }

    @Test
    void aFollowingRunRidesItsAnchorAndEndsWithIt() {
        StageRecorder rec = new StageRecorder();
        StagePlayer st = new StagePlayer(rec, Limits.DEFAULT);
        V[] at = {new V(0, 64, 0)};
        boolean[] gone = {false};
        Sprite tail = Sprite.fx("streak").from(Pose.of(0, 0, 0, Turn.x(90), 0.3, 2, 0.3)).hold(40);
        Sprite glow = Sprite.fx("glow").camera().from(Pose.of(0, 0, 0, Turn.none(), 0.6)).hold(40);
        Run run = st.cast(A, Tier.ACTIVE).follow(() -> gone[0] ? null : Place.look(at[0], new V(0, 0, 1)), true, List.of(tail, glow));
        for (int i = 0; i < 8; i++) {
            at[0] = at[0].add(new V(0, 0, 1.2));
            st.tick();
            rec.advance();
        }
        // one move a tick each, no transformations: they only ride
        assertEquals(2 * 8, rec.events.stream().filter(e -> e.contains("\"op\":\"move\"")).count());
        assertEquals(0, rec.events.stream().filter(e -> e.contains("\"op\":\"xf\"")).count());
        gone[0] = true;
        run(st, rec, 4);
        assertTrue(run.done());
        assertEquals(0, rec.live());
        // an anchor that is already gone plays nothing
        assertTrue(st.cast(A, Tier.ACTIVE).follow(() -> null, List.of(glow)).done());
    }

    @Test
    void aBlockIsCentredAndAnItemIsShownAsModelled() {
        Place p = Place.look(new V(10, 64, 10), new V(1, 0, 0));       // facing east: local z is +x, local x (left) is -z ... north
        Sprite cube = Sprite.block(org.bukkit.Material.STONE).from(Pose.of(0, 1, 2, Turn.none(), 1));
        Surface.Xf x = StagePlayer.xf(cube, p, cube.first());
        // its centre: 2 ahead (east) and 1 up of the place; the translation is its corner
        org.joml.Vector3f centre = new org.joml.Vector3f(0.5f).mul(x.scale()).rotate(x.rotation()).add(x.translation());
        assertEquals(2, centre.x, 1e-4);
        assertEquals(1, centre.y, 1e-4);
        assertEquals(0, centre.z, 1e-4);
        // an item display's model is turned half round by the client: the transformation takes that back, so the
        // model's +x ends up on the frame's +x (left)
        Sprite item = Sprite.fx("crescent").from(Pose.of(0, 0, 0, Turn.none(), 1));
        Surface.Xf xi = StagePlayer.xf(item, Place.at(new V(0, 0, 0)), item.first());
        org.joml.Vector3f shown = xi.rotation().transform(new org.joml.Vector3f(-1, 0, 0));    // the client's flip of model +x
        assertEquals(1, shown.x, 1e-4);
        // camera-facing: the entity sits on the sprite's centre, nothing in the translation
        Sprite glow = Sprite.fx("glow").camera().from(Pose.of(0, 1, 2, Turn.none(), 1));
        assertEquals(12, StagePlayer.pos(glow, p, glow.first()).x(), 1e-4);
        assertEquals(0, StagePlayer.xf(glow, p, glow.first()).translation().length(), 1e-6);
        assertNotNull(new ModelRef(ModelRef.Kind.BBMODEL, "x", false).tinted("dye").tint());
        assertFalse(Sprite.fx("ring").from(Pose.of(0, 0, 0, Turn.none(), 1)).gone(2).keys().isEmpty());
    }
}
