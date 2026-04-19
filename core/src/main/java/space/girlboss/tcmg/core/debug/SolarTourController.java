package space.girlboss.tcmg.core.debug;

import com.badlogic.gdx.Gdx;
import space.girlboss.tcmg.core.render.PixelCamera;
import space.girlboss.tcmg.game.scene.SolarMapRuntime;

import java.util.ArrayList;
import java.util.List;

public final class SolarTourController {
    private static final double LIGHT_SPEED_KM_PER_SEC = 299_792.458;
    private static final double AU_KM = 149_597_870.0;

    // --- Zoom choreography ---
    private static final float TRAVEL_ZOOM = 8f;      // zoomed out while moving
    private static final float ZOOM_LERP = 0.22f;     // 0..1 per ~60fps step (higher = snappier)
    private static final float DEPART_WINDUP_SEC = 1f; // last N seconds of hold = zoom out

    // Per-planet arrival zoom (smaller = more zoomed in)
    // Tune to taste. These assume your planet scales are relatively small.
    private static float arrivalZoomFor(String id) {
        if (id == null) return 4f;
        switch (id) {
            case "sun":     return 2.0f;
            case "mercury": return 0.2f;
            case "venus":   return 0.2f;
            case "earth":   return 0.3f;
            case "moon":    return 0.2f;
            case "mars":    return 0.2f;
            case "jupiter": return 1.0f;
            case "saturn":  return 1.0f;
            case "uranus":  return 1.0f;
            case "neptune": return 1.0f;
            case "pluto":   return 0.5f;
            default:        return 2.0f;
        }
    }

    private final List<String> route = List.of(
        "sun", "mercury", "venus", "earth", "mars",
        "jupiter", "saturn", "uranus", "neptune", "pluto"
    );

    private final List<SolarMapRuntime.BodyRt> bodies = new ArrayList<>();

    private int index = 0;

    private float holdTimer = 0f;
    private float holdDurationSec = 5f;
    private float travelSpeedKmPerSec = (float)(300 * LIGHT_SPEED_KM_PER_SEC);
    private double totalKmTraveled = 0.0;
    private double elapsedTourSec = 0.0;
    private double travelOnlySec = 0.0;


    private String statusLine = "";
    private String targetName = "";

    public void reset() {
        bodies.clear();
        index = 0;
        holdTimer = 0f;
        totalKmTraveled = 0.0;
        statusLine = "";
        targetName = "";
        elapsedTourSec = 0.0;
        travelOnlySec = 0.0;

    }

    public String statusLine() { return statusLine; }
    public String targetName() { return targetName; }
    public double totalKmTraveled() { return totalKmTraveled; }

    public void ensureInit(SolarMapRuntime rt) {
        if (rt == null || rt.byId == null) return;
        if (!bodies.isEmpty()) return;

        for (String id : route) {
            SolarMapRuntime.BodyRt b = rt.byId.get(id);
            if (b != null) bodies.add(b);
        }
    }

    public void tick(PixelCamera cam, SolarMapRuntime rt) {
        if (!DebugFlags.solarTour) return;
        if (cam == null || rt == null) return;

        if (DebugFlags.solarTourReset) {
            DebugFlags.solarTourReset = false;
            reset();
        }

        ensureInit(rt);
        if (bodies.isEmpty()) return;

        float dt = 1f / 20f;
        elapsedTourSec += dt;

        // compute km/px from Earth orbit radius
        SolarMapRuntime.BodyRt earth = rt.byId.get("earth");
        double kmPerPx = (earth != null && earth.orbitRadiusPx > 0f)
            ? (AU_KM / (double) earth.orbitRadiusPx)
            : 1.0;

        if (index < 0) index = 0;
        if (index >= bodies.size()) index = 0;

        SolarMapRuntime.BodyRt target = bodies.get(index);
        targetName = prettyName(target.id);

        // If holding: zoom in most of the time, then zoom out in the last second.
        if (holdTimer > 0f) {
            float prev = holdTimer;
            holdTimer -= dt;

            // Zoom logic:
            float desiredZoom;
            if (holdTimer <= DEPART_WINDUP_SEC) {
                desiredZoom = TRAVEL_ZOOM; // wind-up to travel zoom
                statusLine = "Departing soon: " + targetName + " (" + (int)Math.ceil(holdTimer) + "s)"
                    + " | time: " + formatTime(elapsedTourSec)
                    + " | travel: " + formatTime(travelOnlySec);

            } else {
                desiredZoom = arrivalZoomFor(target.id); // stay zoomed in on planet
                statusLine = "Holding on " + targetName + " (" + (int)Math.ceil(holdTimer) + "s)"
                    + " | time: " + formatTime(elapsedTourSec)
                    + " | travel: " + formatTime(travelOnlySec);
            }

            smoothSetZoom(cam, desiredZoom, dt);

            if (holdTimer <= 0f) {
                index = (index + 1) % bodies.size();
            }
            return;
        }

        // Traveling: keep zoomed out
        smoothSetZoom(cam, TRAVEL_ZOOM, dt);

        // travel toward target
        float cx = cam.x();
        float cy = cam.y();

        float tx = target.x;
        float ty = target.y;

        float dx = tx - cx;
        float dy = ty - cy;

        float distPx = (float)Math.sqrt(dx*dx + dy*dy);

        // arrival threshold scales with zoom
        float arrivePx = Math.max(2f, 6f / Math.max(0.01f, cam.zoom()));

        if (distPx <= arrivePx) {
            cam.centerOn(tx, ty);

            // Start hold, and immediately start zooming in on arrival
            holdTimer = holdDurationSec;
            statusLine = "Arrived at " + targetName;

            // Nudge zoom toward arrival zoom instantly (still smoothed)
            smoothSetZoom(cam, arrivalZoomFor(target.id), dt);
            return;
        }

        // speed in px/s
        float speedPxPerSec = (float)(travelSpeedKmPerSec / kmPerPx);
        float step = speedPxPerSec * dt;

        travelOnlySec += dt;

        float move = Math.min(step, distPx);
        float nx = dx / Math.max(0.0001f, distPx);
        float ny = dy / Math.max(0.0001f, distPx);

        float mx = nx * move;
        float my = ny * move;

        cam.centerOn(cx + mx, cy + my);

        // accumulate distance traveled
        totalKmTraveled += (double)move * kmPerPx;

        // status
        double remainingKm = (double)distPx * kmPerPx;
        statusLine =
            "Traveling to " + targetName +
                " @ 300c" +
                " | remaining: " + formatKm(remainingKm) +
                " | total: " + formatKm(totalKmTraveled) +
                " | time: " + formatTime(elapsedTourSec) +
                " | travel: " + formatTime(travelOnlySec);


    }
    private static String formatTime(double sec) {
        long s = (long)Math.floor(sec);
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long r = s % 60;

        if (h > 0) return String.format("%dh %02dm %02ds", h, m, r);
        if (m > 0) return String.format("%dm %02ds", m, r);
        return String.format("%ds", r);
    }

    private static void smoothSetZoom(PixelCamera cam, float targetZoom, float dt) {
        // dt unused now; PixelCamera handles smoothing internally
        cam.setZoomTarget(targetZoom, 0.25f, 32f, null);
    }


    private static String prettyName(String id) {
        if (id == null || id.isBlank()) return "Unknown";
        String s = id.replace('_', ' ').trim();
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String formatKm(double km) {
        if (km >= 1_000_000_000d) return String.format("%.2fB km", km / 1_000_000_000d);
        if (km >= 1_000_000d)     return String.format("%.2fM km", km / 1_000_000d);
        if (km >= 1_000d)         return String.format("%.2fk km", km / 1_000d);
        return String.format("%.0f km", km);
    }
}
