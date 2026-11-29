package dev.stsv.core.minigame;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.StringReader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The removed 점프맵's leftovers: its undo files (as its Construction wrote them) and built file are read right. */
class ParkourCleanupTest {

    private static final Logger LOG = Logger.getLogger("test");

    /** What Construction.writeUndo wrote: "# id " + its Area record, then "x y z data" lines. */
    private static void undo(File f, String text) throws IOException {
        Files.createDirectories(f.getParentFile().toPath());
        try (Writer w = new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(f.toPath())), StandardCharsets.UTF_8)) {
            w.write(text);
        }
    }

    @Test
    void theHeaderNamesTheArea() {
        assertEquals(new ParkourCleanup.Area(-2, 40, 58, 120, -8200, -8100),
                ParkourCleanup.headerArea("# hanok Area[minX=-2, maxX=40, minY=58, maxY=120, minZ=-8200, maxZ=-8100]"));
        assertNull(ParkourCleanup.headerArea("# hanok"));
        assertNull(ParkourCleanup.headerArea("1 2 3 minecraft:stone"));
        assertNull(ParkourCleanup.headerArea(null));
    }

    @Test
    void undoLinesAreReadAndBrokenOnesSkipped() throws IOException {
        String text = """
                # sky Area[minX=0, maxX=9, minY=60, maxY=70, minZ=-5, maxZ=5]
                1 64 -3 minecraft:stone
                -4 65 2 minecraft:oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]

                x 64 1 minecraft:dirt
                2 64
                # another comment
                3 66 4 minecraft:light[level=0,waterlogged=false]
                """;
        ParkourCleanup.Undo u = ParkourCleanup.readUndo(new BufferedReader(new StringReader(text)));
        assertEquals(new ParkourCleanup.Area(0, 9, 60, 70, -5, 5), u.area());
        assertEquals(List.of(new ParkourCleanup.Saved(1, 64, -3, "minecraft:stone"),
                new ParkourCleanup.Saved(-4, 65, 2, "minecraft:oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]"),
                new ParkourCleanup.Saved(3, 66, 4, "minecraft:light[level=0,waterlogged=false]")), u.blocks());
    }

    @Test
    void aGzipUndoFileAndABrokenOne(@TempDir Path dir) throws IOException {
        File f = dir.resolve("a.undo").toFile();
        undo(f, "# a Area[minX=1, maxX=2, minY=3, maxY=4, minZ=5, maxZ=6]\n7 8 9 minecraft:glass\n");
        ParkourCleanup.Undo u = ParkourCleanup.readUndo(f, LOG);
        assertEquals(new ParkourCleanup.Area(1, 2, 3, 4, 5, 6), u.area());
        assertEquals(List.of(new ParkourCleanup.Saved(7, 8, 9, "minecraft:glass")), u.blocks());
        File bad = dir.resolve("b.undo").toFile();
        Files.writeString(bad.toPath(), "not gzip");
        ParkourCleanup.Undo none = ParkourCleanup.readUndo(bad, LOG);
        assertNull(none.area());
        assertTrue(none.blocks().isEmpty());
    }

    @Test
    void thePlanCoversEveryBuiltSlotAndEveryUndoFile(@TempDir Path dir) throws IOException {
        File data = dir.toFile();
        assertFalse(ParkourCleanup.pending(data), "nothing was ever built");
        assertTrue(ParkourCleanup.plan(data, LOG).isEmpty());
        // hanok: built (in the built file) with its undo; daily: built, the undo file's area the same; sky: only an undo
        // file (a build stopped half way)
        Files.createDirectories(dir.resolve("data"));
        Files.writeString(dir.resolve(ParkourCleanup.BUILT), """
                hanok:
                  hash: 2:abc
                  course: hanok
                  area:
                    min-x: -10
                    max-x: 50
                    min-y: 60
                    max-y: 110
                    min-z: -8300
                    max-z: -8200
                  built: 1700000000000
                daily:
                  hash: 2:def
                  course: daily-20261129
                  area:
                    min-x: 100
                    max-x: 160
                    min-y: 60
                    max-y: 90
                    min-z: -8300
                    max-z: -8250
                """);
        undo(dir.resolve(ParkourCleanup.UNDO_DIR + "/hanok.undo").toFile(),
                "# hanok Area[minX=-12, maxX=50, minY=60, maxY=110, minZ=-8300, maxZ=-8200]\n0 70 -8250 minecraft:stone\n");
        undo(dir.resolve(ParkourCleanup.UNDO_DIR + "/daily.undo").toFile(),
                "# daily-20261129 Area[minX=100, maxX=160, minY=60, maxY=90, minZ=-8300, maxZ=-8250]\n");
        undo(dir.resolve(ParkourCleanup.UNDO_DIR + "/sky.undo").toFile(),
                "# sky Area[minX=300, maxX=380, minY=60, maxY=140, minZ=-8300, maxZ=-8180]\n301 61 -8299 minecraft:dirt\n");
        assertTrue(ParkourCleanup.pending(data));
        List<ParkourCleanup.Job> jobs = ParkourCleanup.plan(data, LOG);
        assertEquals(List.of("daily", "hanok", "sky"), jobs.stream().map(ParkourCleanup.Job::slot).toList());
        ParkourCleanup.Job daily = jobs.get(0), hanok = jobs.get(1), sky = jobs.get(2);
        assertEquals(List.of(new ParkourCleanup.Area(100, 160, 60, 90, -8300, -8250)), daily.clear(), "the same area once");
        assertTrue(daily.restore().isEmpty());
        assertEquals(List.of(new ParkourCleanup.Area(-10, 50, 60, 110, -8300, -8200), new ParkourCleanup.Area(-12, 50, 60, 110, -8300, -8200)),
                hanok.clear(), "the built area and the undo file's, both");
        assertEquals(List.of(new ParkourCleanup.Saved(0, 70, -8250, "minecraft:stone")), hanok.restore());
        assertEquals(List.of(new ParkourCleanup.Area(300, 380, 60, 140, -8300, -8180)), sky.clear());
        assertEquals(1, sky.restore().size());
        assertTrue(sky.undo().isFile());
    }
}
