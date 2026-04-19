package space.girlboss.tcmg.core.econ;

import space.girlboss.tcmg.api.econ.ResStack;

import java.util.List;

public final class ArrivalEvent {
    public final long tick;
    public final List<ResStack> payload;

    public ArrivalEvent(long tick, List<ResStack> payload) {
        this.tick = tick;
        this.payload = payload;
    }
}
