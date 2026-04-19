package space.girlboss.tcmg.api.econ;

public final class ResourceDef {
    public final String displayName;
    public final long defaultCap; // 0 = uncapped by default

    public ResourceDef(String displayName, long defaultCap) {
        this.displayName = displayName == null ? "" : displayName;
        this.defaultCap = Math.max(0, defaultCap);
    }
}
