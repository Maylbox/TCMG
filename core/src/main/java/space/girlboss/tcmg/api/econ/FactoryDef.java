package space.girlboss.tcmg.api.econ;

import space.girlboss.tcmg.registries.ResourceId;

import java.util.List;

public final class FactoryDef {
    public final ResourceId logic;       // points to FactoryLogicProvider registry
    public final int durationTicks;      // cycle duration
    public final List<ResStack> inputs;  // reserved at cycle start
    public final List<ResStack> outputs; // granted at cycle finish

    public FactoryDef(ResourceId logic, int durationTicks, List<ResStack> inputs, List<ResStack> outputs) {
        if (logic == null) throw new IllegalArgumentException("logic");
        if (durationTicks <= 0) throw new IllegalArgumentException("durationTicks");
        this.logic = logic;
        this.durationTicks = durationTicks;
        this.inputs = List.copyOf(inputs);
        this.outputs = List.copyOf(outputs);
    }
}
