package space.girlboss.tcmg.core.scene;

import space.girlboss.tcmg.core.GameContext;

public interface Scene {

    default void onEnter(GameContext ctx) {}
    default void onExit(GameContext ctx) {}

    // NEW: active/inactive focus signals (no dispose)
    default void onFocus(GameContext ctx) {}
    default void onBlur(GameContext ctx) {}

    void tick(GameContext ctx);
    void render(GameContext ctx, float alpha);

    default void resize(GameContext ctx, int width, int height) {}
}
