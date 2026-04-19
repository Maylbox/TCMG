package space.girlboss.tcmg.core.ui.action;

import space.girlboss.tcmg.registries.ResourceId;

public interface UiNavigator {
    void openScreen(ResourceId screenId);
    void closeTop();
    void closeScreen(ResourceId id);
}
