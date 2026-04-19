package space.girlboss.tcmg.core.ui.action;

@FunctionalInterface
public interface UiAction {
    void run();

    default void runWithInt(String key, int value) {
        run();
    }
}
