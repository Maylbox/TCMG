package space.girlboss.tcmg.core.build;

import com.badlogic.gdx.utils.IntArray;
import space.girlboss.tcmg.registries.ResourceId;

public final class BuildState {

    // already have:
    public ResourceId selectedPlaceable = null;
    public int hoverTx = Integer.MIN_VALUE;
    public int hoverTy = Integer.MIN_VALUE;
    public boolean hoverValid = false;
    public boolean commitPendingRect = false;

    // --- NEW: drag rectangle selection ---
    public boolean dragSelecting = false;
    public int dragStartTx = Integer.MIN_VALUE;
    public int dragStartTy = Integer.MIN_VALUE;
    public int dragEndTx = Integer.MIN_VALUE;
    public int dragEndTy = Integer.MIN_VALUE;

    // anchors (pairs: x,y,x,y...)
    public final IntArray dragValidAnchors = new IntArray(256);
    public final IntArray dragInvalidAnchors = new IntArray(256);

    // --- NEW: confirm UI state ---
    public boolean confirmUiOpen = false;
    // BuildState.java (add fields)
    public com.badlogic.gdx.utils.IntArray pendingValid = new com.badlogic.gdx.utils.IntArray(256);   // pairs: tx,ty
    public com.badlogic.gdx.utils.IntArray pendingInvalid = new com.badlogic.gdx.utils.IntArray(256); // pairs: tx,ty

    public boolean hasPendingRect = false;

    // optional: remember bbox in tiles for UI positioning
    public int pendingMinTx, pendingMinTy, pendingMaxTx, pendingMaxTy;

    // --- NEW: UI action results (set by UI actions, consumed by LocationScene) ---
    public boolean requestCommit = false;
    public boolean requestCancel = false;

    public void clearDrag() {
        dragSelecting = false;
        dragStartTx = dragStartTy = Integer.MIN_VALUE;
        dragEndTx = dragEndTy = Integer.MIN_VALUE;
        dragValidAnchors.clear();
        dragInvalidAnchors.clear();
    }
}
