package space.girlboss.tcmg.game.econ;

import space.girlboss.tcmg.api.econ.FactoryDef;
import space.girlboss.tcmg.api.econ.FactoryLogic;
import space.girlboss.tcmg.api.econ.ResStack;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.econ.FactoryInstance;
import space.girlboss.tcmg.core.econ.PlanetEconRuntime;

public final class BasicCycleFactoryLogic implements FactoryLogic {

    @Override
    public void catchUp(GameContext ctx, PlanetEconRuntime planet, FactoryInstance inst, long dtTicks) {
        if (dtTicks <= 0) return;

        FactoryDef def = ctx.registries().view(FactoryDef.class).get(inst.defId);
        int dur = def.durationTicks;

        long remaining = dtTicks;

        // If mid-cycle, try to advance to completion
        if (inst.progressTicks > 0) {
            int need = dur - inst.progressTicks;
            if (remaining < need) {
                inst.progressTicks += (int) remaining;
                return;
            }
            remaining -= need;
            inst.progressTicks = 0;
            emitOutputs(planet, def);
        }

        // Run as many full cycles as possible
        while (remaining >= dur) {
            if (!canStartCycle(planet, def)) break;

            reserveInputs(planet, def);
            remaining -= dur;
            emitOutputs(planet, def);
        }

        // Partial cycle
        if (remaining > 0 && inst.progressTicks == 0) {
            if (canStartCycle(planet, def)) {
                reserveInputs(planet, def);
                inst.progressTicks = (int) Math.min(Integer.MAX_VALUE, remaining);
            }
        }
    }

    private static boolean canStartCycle(PlanetEconRuntime planet, FactoryDef def) {
        for (ResStack s : def.inputs) {
            if (!planet.inv.canSub(s.res(), s.amount())) return false;
        }
        return true;
    }

    private static void reserveInputs(PlanetEconRuntime planet, FactoryDef def) {
        for (ResStack s : def.inputs) {
            planet.inv.sub(s.res(), s.amount());
        }
    }

    private static void emitOutputs(PlanetEconRuntime planet, FactoryDef def) {
        for (ResStack s : def.outputs) {
            long before = planet.inv.get(s.res());
            long after = planet.inv.add(s.res(), s.amount()); // clamps using inv.getCap()

            if (after != before) {
                long cap = planet.inv.getCap(s.res());
                System.out.println("[Econ] " + planet.planetId + " +" + (after - before) + " " + s.res()
                    + (cap > 0 ? (" (cap " + cap + ")") : ""));
            }
        }
    }
}
