package space.girlboss.tcmg.core.econ;

import space.girlboss.tcmg.api.econ.ResStack;

import java.util.List;

public interface ArrivalSink {
    void addArrival(long tick, List<ResStack> payload);
}
