package dev.juaanp.barehanded.physics;

import java.util.UUID;

/**
 * Immutable client-side snapshot of collision-ignoring flags for a grabbed sub-level.
 */
public class ClientGhostState {
    public static final byte MASK_EVERYTHING = 1;
    public static final byte MASK_SELF = 2;
    public static final byte MASK_OTHERS = 4;
    public static final byte MASK_ENTITIES = 8;
    public static final byte MASK_ROTATING = 16;

    public final UUID subLevelId;
    public final boolean ignoreEverything;
    public final boolean ignoreSelf;
    public final boolean ignoreOthers;
    public final boolean ignoreEntities;
    public final boolean isRotating;

    /**
     * Constructs a ghost collision state from a sub-level ID and bitmask.
     * 
     * @param subLevelId the grabbed sub-level UUID (may be null only when unused)
     * @param mask       bitmask combining {@link #MASK_EVERYTHING}, {@link #MASK_SELF},
     *                   {@link #MASK_OTHERS}, and {@link #MASK_ENTITIES}
     */
    public ClientGhostState(UUID subLevelId, byte mask) {
        this.subLevelId = subLevelId;
        this.ignoreEverything = (mask & MASK_EVERYTHING) != 0;
        this.ignoreSelf = (mask & MASK_SELF) != 0;
        this.ignoreOthers = (mask & MASK_OTHERS) != 0;
        this.ignoreEntities = (mask & MASK_ENTITIES) != 0;
        this.isRotating = (mask & MASK_ROTATING) != 0;
    }
}
