package dev.stsv.core.minigame.parkour;

/** A block's place (course coordinates). */
public record Cell(int x, int y, int z) {

    public Cell plus(Cell o) {
        return new Cell(x + o.x, y + o.y, z + o.z);
    }

    public Cell plus(int dx, int dy, int dz) {
        return new Cell(x + dx, y + dy, z + dz);
    }

    @Override
    public String toString() {
        return x + " " + y + " " + z;
    }
}
