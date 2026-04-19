package space.girlboss.tcmg.api.input;

import com.badlogic.gdx.InputProcessor;
import space.girlboss.tcmg.core.GameContext;

public interface InputLayer {
    /** Higher runs first (UI should be high). */
    default int order() { return 0; }

    /** Return an InputProcessor instance (can be stateful). */
    InputProcessor create(GameContext ctx);
}
