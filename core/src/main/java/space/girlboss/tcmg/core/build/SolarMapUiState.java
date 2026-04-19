package space.girlboss.tcmg.core.build;

import space.girlboss.tcmg.registries.ResourceId;

public final class SolarMapUiState {
    // 0 = none, +1 = forward, -1 = backward
    public int cycleDir = 0;

    public String selectedBodyId = null;
    public ResourceId selectedIcon = null;

    public float selectedIconW = 0f;
    public float selectedIconH = 0f;
    public float selectedIconScale = 0f;
    public float selectedIconTiltDeg = Float.NaN;
    public int revision = 0;

    public void requestCycle(int dir) {
        if (dir == 0) dir = 1;
        cycleDir = (dir < 0) ? -1 : 1;
    }

    public void setSelection(String bodyId, ResourceId icon, float w, float h, float scale, float tiltDeg) {
        selectedBodyId = (bodyId == null || bodyId.isBlank()) ? null : bodyId;
        selectedIcon = icon;
        selectedIconW = w;
        selectedIconH = h;
        selectedIconScale = scale;
        selectedIconTiltDeg = tiltDeg;
        revision++;
    }
}



