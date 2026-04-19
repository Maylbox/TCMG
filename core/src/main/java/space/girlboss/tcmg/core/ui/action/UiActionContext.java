package space.girlboss.tcmg.core.ui.action;

import space.girlboss.tcmg.core.GameContext;

import java.util.Objects;

/**
 * Context passed to UI actions.
 */
public final class UiActionContext {
    public final GameContext game;
    public final UiNavigator navigator;

    public UiActionContext(GameContext game, UiNavigator navigator) {
        this.game = Objects.requireNonNull(game, "game");
        this.navigator = Objects.requireNonNull(navigator, "navigator");
    }
}
