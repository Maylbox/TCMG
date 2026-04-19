package space.girlboss.tcmg.api.econ;

import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.econ.FactoryInstance;
import space.girlboss.tcmg.core.econ.PlanetEconRuntime;

public interface FactoryLogic {
    void catchUp(GameContext ctx, PlanetEconRuntime planet, FactoryInstance inst, long dtTicks);
}
