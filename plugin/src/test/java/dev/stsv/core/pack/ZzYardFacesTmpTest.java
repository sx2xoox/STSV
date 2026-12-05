package dev.stsv.core.pack;

import dev.stsv.core.content.ContentPack;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

class ZzYardFacesTmpTest {
    @Test
    void print() throws Exception {
        Path content = Path.of(System.getProperty("stsv.content"));
        ContentPack cp = new ContentPack("stsv", "stsv", content.resolve("stsv"));
        PackBuilder b = new PackBuilder();
        b.build(List.of(cp), List.of(), 97, "t");
        StringBuilder sb = new StringBuilder();
        b.faceCounts().forEach((m, c) -> { if (m.equals("stsv:kettle_bbq")) sb.append(m + " " + c[1] + "\n"); });
        Files.writeString(Path.of("/tmp/claude-0/-home-user-STSV/bc1c6368-0c0c-55d1-9732-55d2cfa054ba/scratchpad/kettle_faces.txt"), sb.toString());
    }
}
