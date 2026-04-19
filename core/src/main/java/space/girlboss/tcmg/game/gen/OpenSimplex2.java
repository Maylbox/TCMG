package space.girlboss.tcmg.game.gen;

/**
 * OpenSimplex2 (2D) – compact implementation.
 * Produces smooth coherent noise roughly in [-1, 1].
 *
 * This is a small, self-contained version for games.
 */
public final class OpenSimplex2 {
    private OpenSimplex2() {}

    // 2D skew constants for the “ImproveXY” variant
    private static final double ROOT2OVER2 = 0.7071067811865476;
    private static final double SKEW_2D = 0.366025403784439;        // (sqrt(3)-1)/2
    private static final double UNSKEW_2D = 0.21132486540518713;    // (3-sqrt(3))/6

    // Gradient directions (8)
    private static final double[] GRAD_X = { 1, -1,  1, -1, 0, 0,  ROOT2OVER2, -ROOT2OVER2 };
    private static final double[] GRAD_Y = { 0,  0,  0,  0, 1,-1,  ROOT2OVER2, -ROOT2OVER2 };

    public static double noise2_ImproveXY(long seed, double x, double y) {
        // Skew to simplex grid
        double s = (x + y) * SKEW_2D;
        double xs = x + s;
        double ys = y + s;

        int i = fastFloor(xs);
        int j = fastFloor(ys);

        double t = (i + j) * UNSKEW_2D;
        double X0 = i - t;
        double Y0 = j - t;

        double x0 = x - X0;
        double y0 = y - Y0;

        // Determine simplex corner ordering
        int i1, j1;
        if (x0 > y0) { i1 = 1; j1 = 0; }
        else         { i1 = 0; j1 = 1; }

        // Offsets for corners
        double x1 = x0 - i1 + UNSKEW_2D;
        double y1 = y0 - j1 + UNSKEW_2D;
        double x2 = x0 - 1.0 + 2.0 * UNSKEW_2D;
        double y2 = y0 - 1.0 + 2.0 * UNSKEW_2D;

        // Contributions
        double n0 = corner(seed, i,     j,     x0, y0);
        double n1 = corner(seed, i+i1,  j+j1,  x1, y1);
        double n2 = corner(seed, i+1,   j+1,   x2, y2);

        // Scale to roughly [-1,1]
        return (n0 + n1 + n2) * 10.125;
    }

    private static double corner(long seed, int i, int j, double x, double y) {
        double t = 0.5 - x*x - y*y;
        if (t <= 0) return 0;

        int h = hash2(seed, i, j) & 7;
        double gx = GRAD_X[h];
        double gy = GRAD_Y[h];

        double dot = gx * x + gy * y;

        t *= t;
        return t * t * dot;
    }

    private static int hash2(long seed, int x, int y) {
        long h = seed;
        h ^= x * 0x9E3779B97F4A7C15L;
        h ^= y * 0xC2B2AE3D27D4EB4FL;
        h *= 0x165667B19E3779F9L;
        h ^= (h >>> 32);
        return (int) h;
    }

    private static int fastFloor(double x) {
        int xi = (int) x;
        return x < xi ? xi - 1 : xi;
    }
}
