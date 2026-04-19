package space.girlboss.tcmg.core.render;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Disposable;

import java.util.Random;

public final class SimpleStarfieldRenderer implements Disposable {

    private static final class Layer {
        Texture tile;
        int tilePx;
        float parallax;   // 1.0 = moves with world, 0.2 = far background
        float alpha;
    }

    private final Layer[] layers;

    public SimpleStarfieldRenderer() {
        // 3 layers gives “depth” + hides repetition
        layers = new Layer[] {
            makeLayer(2048, 0.0f, 0.55f),
            makeLayer(1536, 0.0f, 0.70f),
            makeLayer(1024, 0.0f, 0.85f)
        };

    }

    private static Layer makeLayer(int tilePx, float parallax, float alpha) {
        Layer l = new Layer();
        l.tilePx = tilePx;
        l.parallax = parallax;
        l.alpha = alpha;
        return l;
    }

    /** Call once (e.g. onEnter) */
    public void build(long seed) {
        // Different salt per layer so patterns don’t line up
        long s0 = seed ^ 0x9E3779B97F4A7C15L;
        long s1 = seed ^ 0xD1B54A32D192ED03L;
        long s2 = seed ^ 0x94D049BB133111EBL;

        layers[0].tile = makeStarTile(layers[0].tilePx, s0, 1400, 0.55f, 2, 4);
        layers[1].tile = makeStarTile(layers[1].tilePx, s1,  900, 0.65f, 1, 3);
        layers[2].tile = makeStarTile(layers[2].tilePx, s2,  650, 0.85f, 1, 2);
    }

    @Override
    public void dispose() {
        for (Layer l : layers) {
            if (l.tile != null) l.tile.dispose();
            l.tile = null;
        }
    }

    public void render(SpriteBatch batch,
                       OrthographicCamera cam,
                       double originPxX,
                       double originPxY) {

        // World view rect (LOCAL)
        float halfW = cam.viewportWidth * cam.zoom * 0.5f;
        float halfH = cam.viewportHeight * cam.zoom * 0.5f;

        float leftL   = cam.position.x - halfW;
        float rightL  = cam.position.x + halfW;
        float bottomL = cam.position.y - halfH;
        float topL    = cam.position.y + halfH;

        // draw each layer tiled
        for (Layer l : layers) {
            if (l.tile == null) continue;

            double oX = originPxX * (double)l.parallax;
            double oY = originPxY * (double)l.parallax;

            double leftA   = oX + (double)leftL;
            double rightA  = oX + (double)rightL;
            double bottomA = oY + (double)bottomL;
            double topA    = oY + (double)topL;

            int tilePx = l.tilePx;

            int tx0 = (int)Math.floor(leftA  / (double)tilePx) - 1;
            int tx1 = (int)Math.floor(rightA / (double)tilePx) + 1;
            int ty0 = (int)Math.floor(bottomA / (double)tilePx) - 1;
            int ty1 = (int)Math.floor(topA    / (double)tilePx) + 1;

            float prevR = batch.getColor().r;
            float prevG = batch.getColor().g;
            float prevB = batch.getColor().b;
            float prevA = batch.getColor().a;

            batch.setColor(1f, 1f, 1f, l.alpha);

            for (int ty = ty0; ty <= ty1; ty++) {
                for (int tx = tx0; tx <= tx1; tx++) {
                    float drawX = (float)((double)tx * (double)tilePx - oX);
                    float drawY = (float)((double)ty * (double)tilePx - oY);
                    batch.draw(l.tile, drawX, drawY, tilePx, tilePx);
                }
            }

            batch.setColor(prevR, prevG, prevB, prevA);
        }
    }
    public void renderScreen(SpriteBatch batch, int screenW, int screenH) {
        for (Layer l : layers) {
            if (l.tile == null) continue;

            float prevR = batch.getColor().r;
            float prevG = batch.getColor().g;
            float prevB = batch.getColor().b;
            float prevA = batch.getColor().a;

            batch.setColor(1f, 1f, 1f, l.alpha);

            int tilePx = l.tilePx;
            int tx0 = -1;
            int tx1 = (int)Math.ceil(screenW / (double)tilePx) + 1;
            int ty0 = -1;
            int ty1 = (int)Math.ceil(screenH / (double)tilePx) + 1;

            for (int ty = ty0; ty <= ty1; ty++) {
                for (int tx = tx0; tx <= tx1; tx++) {
                    float drawX = tx * tilePx;
                    float drawY = ty * tilePx;
                    batch.draw(l.tile, drawX, drawY, tilePx, tilePx);
                }
            }

            batch.setColor(prevR, prevG, prevB, prevA);
        }
    }

    // -------------------- tile generation --------------------

    private static Texture makeStarTile(int size, long seed,
                                        int starCount,
                                        float baseAlpha,
                                        int minR, int maxR) {

        Pixmap pm = new Pixmap(size, size, Pixmap.Format.RGBA8888);

        pm.setColor(0.018f, 0.036f, 0.078f, 1f);
        pm.fill();

        Random rng = new Random(seed);

        for (int i = 0; i < starCount; i++) {
            int x = rng.nextInt(size);
            int y = rng.nextInt(size);

            int r = minR + rng.nextInt(Math.max(1, (maxR - minR + 1)));
            float a = baseAlpha * (0.35f + rng.nextFloat() * 0.65f);

            // Slight color variation (subtle)
            float tint = 0.92f + rng.nextFloat() * 0.08f;
            float blueBoost = (rng.nextFloat() < 0.18f) ? (0.10f * rng.nextFloat()) : 0f;

            float rr = tint;
            float gg = tint;
            float bb = Math.min(1f, tint + blueBoost);

            for (int dy = -r; dy <= r; dy++) {
                for (int dx = -r; dx <= r; dx++) {
                    int px = x + dx;
                    int py = y + dy;
                    if ((dx*dx + dy*dy) > r*r) continue;
                    if (px < 0 || px >= size || py < 0 || py >= size) continue;

                    float falloff = 1f - (float)Math.sqrt(dx*dx + dy*dy) / (float)Math.max(1, r);
                    falloff = falloff * falloff;

                    pm.setColor(rr, gg, bb, a * falloff);
                    pm.drawPixel(px, py);
                }
            }
        }

        Texture t = new Texture(pm);
        pm.dispose();

        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        t.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
        return t;
    }
}
