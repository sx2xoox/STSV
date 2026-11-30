package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Limits.Tier;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StageScene;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

class StageLooksATest {
    @Test
    void props() throws Exception {
        String[] ids = {"anvil", "icicle", "keg", "angler_net", "angler_harpoon", "clock_hand", "arrow", "flask", "blink_rift", "clone_shard", "mirror_shard", "crack", "fissure", "crater"};
        StageScene sc = new StageScene("zz_props").ticks(12).camera(3, 4.5, -3.5, 3, 0.8, 3.5).fov(70);
        List<Sprite> l = new ArrayList<>();
        for (int i = 0; i < ids.length; i++)
            l.add(Sprite.model("ability_fx_" + ids[i]).from(Pose.of((i % 5) * 2 - 1, 1, 1 + (i / 5) * 2.5, Turn.none(), 1)).hold(10));
        l.add(Sprite.block(org.bukkit.Material.LIGHT_BLUE_STAINED_GLASS).from(Pose.of(-3, 1, 3, Turn.none(), 1, 2, 0.1)).hold(10));
        sc.at(1, st -> st.cast(StageScene.OWNER, Tier.ULTIMATE).play(Place.at(new V(0, 0, 0)), l));
        sc.record().write();
    }
}
