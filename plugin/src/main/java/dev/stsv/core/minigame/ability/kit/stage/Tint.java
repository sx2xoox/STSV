package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;

/**
 * The three colours a sprite model is dyed with: its narrow bright core, its body, its dark rim (the layers of the
 * ability_fx_sp_* models, tools/assetgen/ability_sprites.py). Usually an ability's {@link Palette}, or a shade of it.
 */
public record Tint(int core, int body, int edge) {

    public static final Tint WHITE = new Tint(0xFFFFFF, 0xFFFFFF, 0xC8D0DC);
    /** Smoke and soot. */
    public static final Tint SMOKE = new Tint(0x6E6A68, 0x44403F, 0x24201F);
    public static final Tint DUST = new Tint(0xD8CCB4, 0xA89A82, 0x6E6252);

    /** The palette for sprites: its core and body, and a rim half way to its dark edge (a full-dark rim reads as mud at a sprite's size). */
    public static Tint of(Palette p) {
        return new Tint(p.core(), p.body(), Vfx.mix(p.body(), p.edge(), 0.5));
    }

    /** One colour: itself, washed towards white inside, darkened outside. */
    public static Tint of(int rgb) {
        return new Tint(Vfx.mix(rgb, 0xFFFFFF, 0.7), rgb, Vfx.mix(rgb, 0x000000, 0.6));
    }

    /** White-hot: the palette pushed towards its core (the first frames of a flash). */
    public static Tint hot(Palette p) {
        return new Tint(0xFFFFFF, p.core(), Vfx.mix(p.core(), p.body(), 0.7));
    }

    /** Cooling: the palette pushed towards its edge (the last frames of something dying away). */
    public static Tint cool(Palette p) {
        return new Tint(Vfx.mix(p.core(), p.body(), 0.6), Vfx.mix(p.body(), p.edge(), 0.3), Vfx.mix(p.body(), p.edge(), 0.7));
    }

    /** All three layers one colour (a flat silhouette). */
    public static Tint flat(int rgb) {
        return new Tint(rgb, rgb, rgb);
    }
}
