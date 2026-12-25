package dev.juaanp.barehanded.physics;

// Shared numerical tolerances and physics constants for grab simulation subsystems.
public final class PhysicsConstants {
// Minimum squared velocity delta before applying a velocity update.
public static final double VELOCITY_EPSILON = 0.0001;
// Minimum angular tolerance in radians for orientation comparisons.
public static final double ANGLE_EPSILON = 1e-10;
// Minimum positive scalar/vector magnitude before dividing or normalizing.
public static final double VECTOR_EPSILON = 1e-6;
// Minimum squared pull distance before normalizing the tether pull direction.
public static final double MIN_PULL_DISTANCE_SQ = 1.0E-8;
// Horizontal tether correction multiplier applied when standing on the grabbed sublevel.
public static final double PROP_SURF_HORIZONTAL_CORRECTION_SCALE = 0.1;
// Minimum encumbrance ratio required before tether recoil blocking engages.
public static final double MIN_RECOIL_ENCUMBRANCE_THRESHOLD = 0.1;
// Floor denominator in Newtons when normalizing effective grabbed weight ratio.
public static final double MIN_EXHAUSTION_WEIGHT_DENOMINATOR = 1.0;
// Minimum exertion ratio required before applying food exhaustion.
public static final double MIN_EXERTION_THRESHOLD = 0.001;
// Minecraft simulation tick rate used to convert per-tick speed to blocks per second.
public static final double TICKS_PER_SECOND = 20.0;



private PhysicsConstants() {}

}