package space.girlboss.tcmg.api.econ;

import space.girlboss.tcmg.core.GameContext;

@FunctionalInterface
public interface FactoryLogicProvider {
    FactoryLogic create(GameContext ctx);
}
