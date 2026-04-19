package space.girlboss.tcmg.core.world;

public final class TileGrid {
    public final int width, height;

    // layer 0: ground tile index (0..N)
    private final short[] ground;

    // layer 1: obstacle tile index (0..N) of -1 voor none
    private final short[] obstacles;
    private final byte[] biome;

    public TileGrid(int width, int height) {
        this.width = width;
        this.height = height;
        this.ground = new short[width * height];
        this.obstacles = new short[width * height];
        for (int i = 0; i < obstacles.length; i++) obstacles[i] = -1;
        this.biome = new byte[width * height];
    }

    private int idx(int x, int y) { return x + y * width; }

    public short ground(int x, int y) { return ground[idx(x,y)]; }
    public void setGround(int x, int y, int tileIndex) { ground[idx(x,y)] = (short) tileIndex; }

    public short obstacle(int x, int y) { return obstacles[idx(x,y)]; }
    public void setObstacle(int x, int y, int tileIndex) { obstacles[idx(x,y)] = (short) tileIndex; }

    public int biome(int x, int y) { return biome[idx(x,y)] & 0xFF; }
    public void setBiome(int x, int y, int biomeIndex) { biome[idx(x,y)] = (byte) biomeIndex; }
}
