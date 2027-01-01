package dev.juaanp.barehanded.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.juaanp.barehanded.Constants;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

public class ServerConfig {
private static final Logger LOGGER = LogUtils.getLogger();
private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
private static final File FILE = Paths.get("config", Constants.MOD_ID + "-server.json").toFile();


public static final int CONFIG_VERSION = 24;

public int configVersion = CONFIG_VERSION;

public double maxForce = 90.0;
public double minDistance = 1.5;
public double grabReachBonus = 0.0;
public double grabStabilization = 0.05;
public boolean creativeSuperStrength = true;
public boolean spectatorSuperStrength = true;
public double strengthLevelMultiplier = 7.0;
public boolean enableHealthHungerStrengthScaling = false;
public double minHealthHungerStrengthFactor = 0.25;

public boolean preventPropSurfing = true;
public boolean preventGrabbingWhilePassenger = false;
public boolean allowSpectatorGrabbing = false;
public boolean enableRipOffBlocks = true;
public boolean preventGravityInSubLevels = true;
public boolean allowGrabbingSpawners = false;
public boolean useWhitelistMode = false;
public boolean allowGrabbingUnbreakableBlocks = false;
public boolean preventGrabbingSubLevelsWithUngrabbableBlocks = true;
public boolean allowHeldSubLevelInteraction = true;
public boolean preventItemPickupInGrabbingHand = true;
public boolean enableLandClaimProtection = true;
public boolean enableCooperativeLifting = true;
public double cooperativeForceBonusPerExtraPlayer = 0.15;
public boolean enableThrowDamage = true;
public double throwDamageMinSpeed = 2.2;
public double throwDamageScale = 0.45;
public double throwDamageMax = 14.0;
public int throwDamageWindowTicks = 60;
public double shoveImpulseMultiplier = 1.0;
public int throwMaxChargeTicks = 24;
public double throwBaseExhaustion = 0.35;
public double throwChargeExhaustion = 1.65;
public boolean enableFragileThrowShatter = true;
public boolean enableTactileAudioAndParticles = true;

public String[] surfMechanicalBlocks = new String[]{
        "simulated:swivel_bearing",
        "simulated:swivel_bearing_link_block",
        "simulated:linear_bearing",
        "simulated:linear_bearing_link_block",
        "create:mechanical_bearing",
        "create:clockwork_bearing",
        "create:rope_pulley"
};

public boolean enableDistanceScroll = true;
public boolean dynamicScrollMaxDistance = true;
public double scrollMinDistance = 1.0;
public double scrollMaxDistance = 256.0;
public double scrollSpeedReduction = 0.8;

public boolean enableRotation = true;
public boolean cameraLockedRotationX = true;
public boolean cameraLockedRotationY = true;
public boolean preventFastRotations = true;
public double minAngularForceForSmallObjects = 5.0;

public double maxRotationSpeed = 0.22;
public double rotationMassDampingFactor = 0.04;
public boolean enableSnapRotation = true;
public double rotationSnapAngle = 45.0;
public boolean relativeSnapRotation = false;
public double snapSlewBaseSpeed = 8.5;
public double heavyRotationMinSpeed = 1.1;
public int rotationTicksWindow = 8;
public double rotationRebuildThreshold = 0.3;

public double angularDamping = 300.0;
public double rotatingAngularStiffnessBase = 0.8;
public double rotatingAngularStiffnessRange = 1.5;
public double swayAngularStiffnessBase = 0.5;
public double swayAngularStiffnessRange = 2.0;
public double stabilizationExponent = 2.0;
public double rotationStabilization = 0.3;

public double angularBrakeThreshold = 0.3;
public double angularBrakeMultiplier = 8.0;
public double freePivotDampingMultiplier = 5.0;

public boolean enableBarehandedAssembly = true;
public double barehandedAssemblySpeedMultiplier = 1.0;
public double barehandedAssemblyMaxDistance = 2.5;
public double assemblyServerDistanceTolerance = 1.0;
public double assemblyClientDistanceTolerance = 1.5;
public int fastLiftAssemblyTicks = 1;
public double pullThreshold = 0.05;
public double pullResistanceMultiplier = 0.6;
public double assemblyMovementDamping = 0.5;
public double assemblyTetherStiffness = 0.5;
public double assemblyMaxStretchBuffer = 2.0;

public boolean enablePhysicsBlockPlacement = true;
public int blockLimit = 0;

public boolean enableImpactDisassemble = true;
public double impactForceThreshold = 3.55;
public double impactMinSpeed = 0.55;
public double impactContactDistance = 1.5;
public double impactSlowdownRatio = 0.25;
public boolean impactRequireIntentionalThrow = true;
public double impactThrowSpeedRatio = 2.0;
public boolean impactBreakReplaceableBlocks = true;
public double impactRotationTolerance = 45.0;
public double impactPositionTolerance = 0.5;

public boolean enableKeybindDisassemble = true;
public boolean showDisassembleMessages = true;
public double keybindRotationTolerance = 55.0;
public double keybindPositionTolerance = 0.5;

public boolean ignoreCollisionsGrabEverything = false;
public boolean ignoreCollisionsGrabEntities = false;
public boolean ignoreCollisionsGrabOtherPlayers = false;
public boolean ignoreCollisionsGrabSelf = false;
public double selfCollisionIgnoreDistanceSq = 4.0;
public int disassembleBlockLimit = 8;

public boolean ignoreCollisionsRotationEverything = false;
public boolean ignoreCollisionsRotationEntities = true;
public boolean ignoreCollisionsRotationOtherPlayers = true;
public boolean ignoreCollisionsRotationSelf = true;
    public double grabColliderShrinkMargin = 0.025;
    public int grabColliderShrinkMaxBlocks = 64;

public int standingOnGrabSuspendTicks = 15;
public double grabProximityEyeSuspendDistance = 0.8;
public double grabProximityBodySuspendDistance = 0.6;
public double tensionSuspendThreshold = 3.0;
public double tensionBreakThreshold = 4.5;
public double creativeTensionSuspendThreshold = 64.0;
public double creativeTensionBreakThreshold = 96.0;

public double maxPlayerVelocityYUp = 2.5;
public double maxPlayerVelocityYDown = -4.0;
public double maxPlayerVelocityXZ = 2.5;

public double stiffness = 800.0;
public double damping = 48.0;
public double creativeStrengthMultiplier = 10.0;
public double speedStiffnessMultiplierFactor = 2.5;
public double maxSpeedStiffnessMultiplier = 3.5;

public double baseAngularForceFactor = 0.03;
public double stableAngularForceMassBase = 10.0;
public double stableAngularForceMassFactor = 0.5;

public double heavyObjectMassCurveMultiplier = 1.5;
public double heavyObjectMaxForceFactor = 0.0;
public double heavyDragHorizontalFactor = 1.35;
public double closeCarryLeverageBonus = 0.25;
public double grabElasticityStiffnessFactor = 0.65;
public double grabElasticityDampingFactor = 0.85;
public double swayStiffnessEdgeFactor = 0.7;
public double swayStiffnessEdgeRangeFactor = 0.45;

public double baseMovementPenalty = 0.0;
public double weightPenaltyMultiplier = 0.40;
public double tensionPenaltyMultiplier = 0.05;
public double kineticPenaltyMultiplier = 0.02;
public double minSpeedWhileGrabbing = 0.05;
public double tensionPenaltyStartOffset = 0.5;
public double tensionPenaltyMaxDistance = 5.0;
public double kineticPenaltyReferenceSpeed = 1.0;

public boolean enableEncumbrance = true;
public double physicsGravity = 9.81;
public double maxMovementPenalty = 0.85;
public double jumpPreventionThreshold = 0.7;
public double sneakPreventionThreshold = 0.3;
public double maxCameraPenalty = 0.5;

public boolean enablePhysicalTether = true;
public double armStretchTolerance = 0.3;
public double tetherStiffnessBase = 0.15;
public double tetherStiffnessMultiplier = 0.85;
public double tetherVerticalSmoothing = 0.4;
public double recoilVelocityThreshold = 0.01;
public double tetherHardEscapeBuffer = 2.0;

public boolean enableExhaustion = true;
public double exhaustionIdleRate = 0.03;
public double exhaustionMovementRate = 0.05;
public double exhaustionTensionRate = 0.04;
public double exhaustionForceRate = 0.04;
public double exhaustionPassiveThreshold = 20.0;
public double exhaustionSupportHeightThreshold = 0.8;
public double exhaustionLowSupportMultiplier = 0.5;
public double exhaustionMaxOverStretch = 2.0;
public double exhaustionKineticReferenceSpeed = 3.0;
public double exhaustionVerticalWeightFactor = 4.0;

public double minPhysicsMass = 0.01;

public double leadVelocityThreshold = 0.12;
public double leadPredictionFactor = 0.25;
public double leadDownwardClamp = 0.0;
public double creativeMaxMotorForce = 1e12;
public double maxReleaseLinearSpeed = 12.0;
public double maxReleaseAngularSpeed = 4.0;
public double throwVelocityMultiplier = 1.25;

public enum TreeAssemblyMode {
    AUTO,
    NONE,
    BREAK,
    BLOCK
}

public boolean sableRagdollsCompatAllowGrabbingPlayerRagdolls = false;
public boolean sableRagdollsCompatAllowGrabbingMobRagdolls = true;
public double sableRagdollsCompatMobRagdollMaxSize = 1.0;
public TreeAssemblyMode treeAssemblyMode = TreeAssemblyMode.AUTO;

public static ServerConfig INSTANCE = new ServerConfig();

private static double sanitizeDouble(double value, double fallback, double min, double max) {
    if (!Double.isFinite(value)) {
        return fallback;
    }
    return Math.max(min, Math.min(max, value));
}

private static int sanitizeInt(int value, int min, int max) {
    return Math.max(min, Math.min(max, value));
}

public void sanitize() {
    maxForce = sanitizeDouble(maxForce, 90.0, 1.0, 1000000.0);
    minDistance = sanitizeDouble(minDistance, 1.5, 0.1, 1024.0);
    grabReachBonus = sanitizeDouble(grabReachBonus, 0.0, 0.0, 1024.0);
    grabStabilization = sanitizeDouble(grabStabilization, 0.05, 0.0, 1.0);
    strengthLevelMultiplier = sanitizeDouble(strengthLevelMultiplier, 7.0, 0.0, 100.0);
    minHealthHungerStrengthFactor = sanitizeDouble(minHealthHungerStrengthFactor, 0.25, 0.05, 1.0);

    if (surfMechanicalBlocks == null) {
        surfMechanicalBlocks = new String[]{
                "simulated:swivel_bearing",
                "simulated:swivel_bearing_link_block",
                "simulated:linear_bearing",
                "simulated:linear_bearing_link_block",
                "create:mechanical_bearing",
                "create:clockwork_bearing",
                "create:rope_pulley"
        };
    }

    scrollMinDistance = sanitizeDouble(scrollMinDistance, 1.0, 0.5, 5.0);
    scrollMaxDistance = sanitizeDouble(scrollMaxDistance, 256.0, 2.0, 256.0);
    if (scrollMinDistance > scrollMaxDistance) {
        scrollMaxDistance = scrollMinDistance;
    }
    scrollSpeedReduction = sanitizeDouble(scrollSpeedReduction, 0.8, 0.0, 1.0);

    minAngularForceForSmallObjects = sanitizeDouble(minAngularForceForSmallObjects, 5.0, 0.0, 100.0);
    maxRotationSpeed = sanitizeDouble(maxRotationSpeed, 0.22, 0.0, 3.14);
    rotationMassDampingFactor = sanitizeDouble(rotationMassDampingFactor, 0.04, 0.0, 100.0);
    rotationSnapAngle = sanitizeDouble(rotationSnapAngle, 45.0, 15.0, 90.0);
    snapSlewBaseSpeed = sanitizeDouble(snapSlewBaseSpeed, 8.5, 0.5, 30.0);
    heavyRotationMinSpeed = sanitizeDouble(heavyRotationMinSpeed, 1.1, 0.2, 10.0);
    rotationTicksWindow = sanitizeInt(rotationTicksWindow, 1, 1200);
    rotationRebuildThreshold = sanitizeDouble(rotationRebuildThreshold, 0.3, 0.01, 3.14);

    angularDamping = sanitizeDouble(angularDamping, 300.0, 1.0, 10000000.0);
    rotatingAngularStiffnessBase = sanitizeDouble(rotatingAngularStiffnessBase, 0.8, 0.0, 1000.0);
    rotatingAngularStiffnessRange = sanitizeDouble(rotatingAngularStiffnessRange, 1.5, 0.0, 5000.0);
    swayAngularStiffnessBase = sanitizeDouble(swayAngularStiffnessBase, 0.5, 0.0, 1000.0);
    swayAngularStiffnessRange = sanitizeDouble(swayAngularStiffnessRange, 2.0, 0.0, 5000.0);
    stabilizationExponent = sanitizeDouble(stabilizationExponent, 2.0, 0.1, 10.0);
    rotationStabilization = sanitizeDouble(rotationStabilization, 0.3, 0.0, 1.0);

    angularBrakeThreshold = sanitizeDouble(angularBrakeThreshold, 0.3, 0.0, 3.14);
    angularBrakeMultiplier = sanitizeDouble(angularBrakeMultiplier, 8.0, 1.0, 100.0);
    freePivotDampingMultiplier = sanitizeDouble(freePivotDampingMultiplier, 5.0, 0.0, 100.0);

    barehandedAssemblySpeedMultiplier = sanitizeDouble(barehandedAssemblySpeedMultiplier, 1.0, 0.1, 1000.0);
    barehandedAssemblyMaxDistance = sanitizeDouble(barehandedAssemblyMaxDistance, 2.5, 1.0, 1024.0);
    assemblyServerDistanceTolerance = sanitizeDouble(assemblyServerDistanceTolerance, 1.0, 0.0, 1024.0);
    assemblyClientDistanceTolerance = sanitizeDouble(assemblyClientDistanceTolerance, 1.5, 0.0, 1024.0);
    fastLiftAssemblyTicks = sanitizeInt(fastLiftAssemblyTicks, 1, 12000);
    pullThreshold = sanitizeDouble(pullThreshold, 0.05, 0.0, 100.0);
    pullResistanceMultiplier = sanitizeDouble(pullResistanceMultiplier, 0.6, 0.0, 1000.0);
    assemblyMovementDamping = sanitizeDouble(assemblyMovementDamping, 0.5, 0.0, 1.0);
    assemblyTetherStiffness = sanitizeDouble(assemblyTetherStiffness, 0.5, 0.0, 10.0);
    assemblyMaxStretchBuffer = sanitizeDouble(assemblyMaxStretchBuffer, 2.0, 0.0, 20.0);

    blockLimit = sanitizeInt(blockLimit, 0, 10000);

    impactForceThreshold = sanitizeDouble(impactForceThreshold, 3.55, 1.0, 1000.0);
    impactMinSpeed = sanitizeDouble(impactMinSpeed, 0.55, 0.0, 10.0);
    impactContactDistance = sanitizeDouble(impactContactDistance, 1.5, 0.0, 10.0);
impactSlowdownRatio = sanitizeDouble(impactSlowdownRatio, 0.25, 0.01, 0.50);
impactThrowSpeedRatio = sanitizeDouble(impactThrowSpeedRatio, 2.0, 1.0, 5.0);
impactRotationTolerance = sanitizeDouble(impactRotationTolerance, 45.0, 0.0, 90.0);
impactPositionTolerance = sanitizeDouble(impactPositionTolerance, 0.5, 0.0, 0.5);

    keybindRotationTolerance = sanitizeDouble(keybindRotationTolerance, 55.0, 0.0, 90.0);
    keybindPositionTolerance = sanitizeDouble(keybindPositionTolerance, 0.5, 0.0, 0.5);

    selfCollisionIgnoreDistanceSq = sanitizeDouble(selfCollisionIgnoreDistanceSq, 4.0, 0.0, 1000.0);
    disassembleBlockLimit = sanitizeInt(disassembleBlockLimit, 0, 50000);
    grabColliderShrinkMargin = sanitizeDouble(grabColliderShrinkMargin, 0.025, 0.0, 0.15);
    grabColliderShrinkMaxBlocks = sanitizeInt(grabColliderShrinkMaxBlocks, 0, 4096);

    standingOnGrabSuspendTicks = sanitizeInt(standingOnGrabSuspendTicks, 0, 12000);
    grabProximityEyeSuspendDistance = sanitizeDouble(grabProximityEyeSuspendDistance, 0.8, 0.0, 1024.0);
    grabProximityBodySuspendDistance = sanitizeDouble(grabProximityBodySuspendDistance, 0.6, 0.0, 1024.0);
    tensionSuspendThreshold = sanitizeDouble(tensionSuspendThreshold, 3.0, 0.0, 10000.0);
    tensionBreakThreshold = sanitizeDouble(tensionBreakThreshold, 4.5, 0.0, 10000.0);
    if (tensionSuspendThreshold > tensionBreakThreshold) {
        tensionBreakThreshold = tensionSuspendThreshold;
    }
    creativeTensionSuspendThreshold = sanitizeDouble(creativeTensionSuspendThreshold, 64.0, 0.0, 10000.0);
    creativeTensionBreakThreshold = sanitizeDouble(creativeTensionBreakThreshold, 96.0, 0.0, 10000.0);
    if (creativeTensionSuspendThreshold > creativeTensionBreakThreshold) {
        creativeTensionBreakThreshold = creativeTensionSuspendThreshold;
    }

    maxPlayerVelocityYUp = sanitizeDouble(maxPlayerVelocityYUp, 2.5, 0.0, 1000.0);
    maxPlayerVelocityYDown = sanitizeDouble(maxPlayerVelocityYDown, -4.0, -1000.0, 0.0);
    maxPlayerVelocityXZ = sanitizeDouble(maxPlayerVelocityXZ, 2.5, 0.0, 1000.0);

stiffness = sanitizeDouble(stiffness, 800.0, 1.0, 10000000.0);
damping = sanitizeDouble(damping, 48.0, 1.0, 10000000.0);
creativeStrengthMultiplier = sanitizeDouble(creativeStrengthMultiplier, 10.0, 1.0, 10000.0);
    speedStiffnessMultiplierFactor = sanitizeDouble(speedStiffnessMultiplierFactor, 2.5, 0.0, 100000.0);
    maxSpeedStiffnessMultiplier = sanitizeDouble(maxSpeedStiffnessMultiplier, 3.5, 1.0, 10004.0);

    baseAngularForceFactor = sanitizeDouble(baseAngularForceFactor, 0.03, 0.0, 1.0);
    stableAngularForceMassBase = sanitizeDouble(stableAngularForceMassBase, 10.0, 0.0, 1000000.0);
    stableAngularForceMassFactor = sanitizeDouble(stableAngularForceMassFactor, 0.5, 0.0, 100000.0);

    heavyObjectMassCurveMultiplier = sanitizeDouble(heavyObjectMassCurveMultiplier, 1.5, 0.0, 100.0);
    heavyObjectMaxForceFactor = sanitizeDouble(heavyObjectMaxForceFactor, 0.0, 0.0, 10.0);
    heavyDragHorizontalFactor = sanitizeDouble(heavyDragHorizontalFactor, 1.35, 1.0, 3.0);
    closeCarryLeverageBonus = sanitizeDouble(closeCarryLeverageBonus, 0.25, 0.0, 1.0);
    grabElasticityStiffnessFactor = sanitizeDouble(grabElasticityStiffnessFactor, 0.65, 0.0, 10.0);
    grabElasticityDampingFactor = sanitizeDouble(grabElasticityDampingFactor, 0.85, 0.0, 10.0);
    swayStiffnessEdgeFactor = sanitizeDouble(swayStiffnessEdgeFactor, 0.7, 0.0, 10.0);
    swayStiffnessEdgeRangeFactor = sanitizeDouble(swayStiffnessEdgeRangeFactor, 0.45, 0.0, 10.0);

    baseMovementPenalty = sanitizeDouble(baseMovementPenalty, 0.0, 0.0, 1.0);
    weightPenaltyMultiplier = sanitizeDouble(weightPenaltyMultiplier, 0.40, 0.0, 5.0);
    tensionPenaltyMultiplier = sanitizeDouble(tensionPenaltyMultiplier, 0.05, 0.0, 5.0);
    kineticPenaltyMultiplier = sanitizeDouble(kineticPenaltyMultiplier, 0.02, 0.0, 5.0);
    minSpeedWhileGrabbing = sanitizeDouble(minSpeedWhileGrabbing, 0.05, 0.0, 1.0);
    tensionPenaltyStartOffset = sanitizeDouble(tensionPenaltyStartOffset, 0.5, 0.0, 100.0);
    tensionPenaltyMaxDistance = sanitizeDouble(tensionPenaltyMaxDistance, 5.0, 0.1, 1000.0);
    kineticPenaltyReferenceSpeed = sanitizeDouble(kineticPenaltyReferenceSpeed, 1.0, 0.1, 100.0);

    physicsGravity = sanitizeDouble(physicsGravity, 9.81, 0.1, 1000.0);
    maxMovementPenalty = sanitizeDouble(maxMovementPenalty, 0.85, 0.0, 1.0);
    jumpPreventionThreshold = sanitizeDouble(jumpPreventionThreshold, 0.7, 0.0, 1.0);
    sneakPreventionThreshold = sanitizeDouble(sneakPreventionThreshold, 0.3, 0.0, 1.0);
    maxCameraPenalty = sanitizeDouble(maxCameraPenalty, 0.5, 0.0, 1.0);

    armStretchTolerance = sanitizeDouble(armStretchTolerance, 0.3, 0.0, 50.0);
    tetherStiffnessBase = sanitizeDouble(tetherStiffnessBase, 0.15, 0.0, 10.0);
    tetherStiffnessMultiplier = sanitizeDouble(tetherStiffnessMultiplier, 0.85, 0.0, 50.0);
    tetherVerticalSmoothing = sanitizeDouble(tetherVerticalSmoothing, 0.4, 0.0, 1.0);
    recoilVelocityThreshold = sanitizeDouble(recoilVelocityThreshold, 0.01, 0.0, 1.0);
    tetherHardEscapeBuffer = sanitizeDouble(tetherHardEscapeBuffer, 2.0, 0.0, 100.0);

    exhaustionIdleRate = sanitizeDouble(exhaustionIdleRate, 0.03, 0.0, 1.0);
    exhaustionMovementRate = sanitizeDouble(exhaustionMovementRate, 0.05, 0.0, 1.0);
    exhaustionTensionRate = sanitizeDouble(exhaustionTensionRate, 0.04, 0.0, 1.0);
    exhaustionForceRate = sanitizeDouble(exhaustionForceRate, 0.04, 0.0, 1.0);
    exhaustionPassiveThreshold = sanitizeDouble(exhaustionPassiveThreshold, 20.0, 0.0, 1000.0);
    exhaustionSupportHeightThreshold = sanitizeDouble(exhaustionSupportHeightThreshold, 0.8, 0.0, 10.0);
    exhaustionLowSupportMultiplier = sanitizeDouble(exhaustionLowSupportMultiplier, 0.5, 0.0, 1.0);
    exhaustionMaxOverStretch = sanitizeDouble(exhaustionMaxOverStretch, 2.0, 0.0, 100.0);
    exhaustionKineticReferenceSpeed = sanitizeDouble(exhaustionKineticReferenceSpeed, 3.0, 0.1, 100.0);
    exhaustionVerticalWeightFactor = sanitizeDouble(exhaustionVerticalWeightFactor, 4.0, 0.0, 100.0);

    minPhysicsMass = sanitizeDouble(minPhysicsMass, 0.01, 0.0, 100.0);

leadVelocityThreshold = sanitizeDouble(leadVelocityThreshold, 0.12, 0.0, 100.0);
leadPredictionFactor = sanitizeDouble(leadPredictionFactor, 0.25, 0.0, 100.0);
leadDownwardClamp = sanitizeDouble(leadDownwardClamp, 0.0, -100.0, 0.0);
creativeMaxMotorForce = sanitizeDouble(creativeMaxMotorForce, 1e12, 1.0, 1e15);
maxReleaseLinearSpeed = sanitizeDouble(maxReleaseLinearSpeed, 12.0, 0.5, 40.0);
maxReleaseAngularSpeed = sanitizeDouble(maxReleaseAngularSpeed, 4.0, 0.1, 20.0);
throwVelocityMultiplier = sanitizeDouble(throwVelocityMultiplier, 1.25, 0.1, 3.0);
cooperativeForceBonusPerExtraPlayer = sanitizeDouble(cooperativeForceBonusPerExtraPlayer, 0.15, 0.0, 1.0);
throwDamageMinSpeed = sanitizeDouble(throwDamageMinSpeed, 2.2, 0.5, 20.0);
throwDamageScale = sanitizeDouble(throwDamageScale, 0.45, 0.05, 5.0);
throwDamageMax = sanitizeDouble(throwDamageMax, 14.0, 1.0, 100.0);
throwDamageWindowTicks = sanitizeInt(throwDamageWindowTicks, 10, 400);
shoveImpulseMultiplier = sanitizeDouble(shoveImpulseMultiplier, 1.0, 0.1, 4.0);
throwMaxChargeTicks = sanitizeInt(throwMaxChargeTicks, 4, 200);
throwBaseExhaustion = sanitizeDouble(throwBaseExhaustion, 0.35, 0.0, 10.0);
throwChargeExhaustion = sanitizeDouble(throwChargeExhaustion, 1.65, 0.0, 20.0);
    sableRagdollsCompatMobRagdollMaxSize = sanitizeDouble(sableRagdollsCompatMobRagdollMaxSize, 1.0, 0.1, 1000.0);
    if (treeAssemblyMode == null) {
        treeAssemblyMode = TreeAssemblyMode.AUTO;
    }
}

public static void load() {
    Path path = FILE.toPath();
    Path backupPath = path.resolveSibling(FILE.getName() + ".backup");

    try {
        if (Files.exists(path)) {
            ServerConfig loaded;
            try (FileReader reader = new FileReader(FILE)) {
                loaded = GSON.fromJson(reader, ServerConfig.class);
            }

            if (loaded != null) {
                if (loaded.treeAssemblyMode == null) {
                    loaded.treeAssemblyMode = TreeAssemblyMode.AUTO;
                }
if (loaded.configVersion < CONFIG_VERSION) {
if (loaded.configVersion == 13 || loaded.configVersion == 14 || loaded.configVersion == 15 || loaded.configVersion == 16 || loaded.configVersion == 17 || loaded.configVersion == 18 || loaded.configVersion == 19 || loaded.configVersion == 20 || loaded.configVersion == 21 || loaded.configVersion == 22 || loaded.configVersion == 23) {
int oldVersion = loaded.configVersion;
if (oldVersion == 13) {
loaded.enableHealthHungerStrengthScaling = false;
loaded.minHealthHungerStrengthFactor = 0.25;
}
if (oldVersion <= 14) {
loaded.allowHeldSubLevelInteraction = true;
if (Math.abs(loaded.tensionSuspendThreshold - 3.5) < 1e-6
&& Math.abs(loaded.tensionBreakThreshold - 3.0) < 1e-6) {
loaded.tensionSuspendThreshold = 3.0;
loaded.tensionBreakThreshold = 4.5;
} else if (loaded.tensionSuspendThreshold > loaded.tensionBreakThreshold) {
loaded.tensionBreakThreshold = loaded.tensionSuspendThreshold;
}
if (Math.abs(loaded.creativeTensionSuspendThreshold - 64.0) < 1e-6
&& Math.abs(loaded.creativeTensionBreakThreshold - 64.0) < 1e-6) {
loaded.creativeTensionSuspendThreshold = 64.0;
loaded.creativeTensionBreakThreshold = 96.0;
}
}
if (oldVersion <= 15) {
if (Math.abs(loaded.impactSlowdownRatio - 0.1) < 1e-6) {
loaded.impactSlowdownRatio = 0.35;
}
if (Math.abs(loaded.impactRotationTolerance - 45.0) < 1e-6) {
loaded.impactRotationTolerance = 25.0;
}
if (Math.abs(loaded.impactPositionTolerance - 0.5) < 1e-6) {
loaded.impactPositionTolerance = 0.35;
}
if (Math.abs(loaded.damping - 45.0) < 1e-6) {
loaded.damping = 65.0;
}
if (Math.abs(loaded.leadPredictionFactor - 0.5) < 1e-6) {
loaded.leadPredictionFactor = 0.25;
}
}
if (oldVersion <= 16) {
loaded.enableSnapRotation = true;
loaded.rotationSnapAngle = 45.0;
if (Math.abs(loaded.damping - 65.0) < 1e-6) {
loaded.damping = 48.0;
}
if (Math.abs(loaded.maxRotationSpeed - 0.08) < 1e-6) {
loaded.maxRotationSpeed = 0.22;
}
if (Math.abs(loaded.rotationMassDampingFactor - 0.05) < 1e-6) {
loaded.rotationMassDampingFactor = 0.04;
}
if (Math.abs(loaded.impactSlowdownRatio - 0.35) < 1e-6) {
loaded.impactSlowdownRatio = 0.25;
}
if (Math.abs(loaded.impactRotationTolerance - 25.0) < 1e-6) {
loaded.impactRotationTolerance = 32.0;
}
if (Math.abs(loaded.impactPositionTolerance - 0.35) < 1e-6) {
loaded.impactPositionTolerance = 0.42;
}
}
if (oldVersion <= 17) {
loaded.relativeSnapRotation = false;
loaded.throwVelocityMultiplier = 1.25;
if (Math.abs(loaded.maxReleaseLinearSpeed - 4.5) < 1e-6) {
loaded.maxReleaseLinearSpeed = 12.0;
}
if (Math.abs(loaded.maxReleaseAngularSpeed - 2.0) < 1e-6) {
loaded.maxReleaseAngularSpeed = 4.0;
}
}
if (oldVersion <= 18) {
loaded.snapSlewBaseSpeed = 8.5;
loaded.heavyRotationMinSpeed = 1.1;
loaded.heavyDragHorizontalFactor = 1.35;
loaded.closeCarryLeverageBonus = 0.25;
if (Math.abs(loaded.weightPenaltyMultiplier - 0.02) < 1e-6) {
loaded.weightPenaltyMultiplier = 0.40;
}
if (Math.abs(loaded.heavyObjectMaxForceFactor - 0.4) < 1e-6) {
loaded.heavyObjectMaxForceFactor = 0.0;
}
}
if (oldVersion <= 19) {
    if (Math.abs(loaded.impactRotationTolerance - 32.0) < 1e-6) loaded.impactRotationTolerance = 45.0;
    if (Math.abs(loaded.impactPositionTolerance - 0.42) < 1e-6) loaded.impactPositionTolerance = 0.5;
    if (Math.abs(loaded.keybindRotationTolerance - 45.0) < 1e-6) loaded.keybindRotationTolerance = 55.0;
}
if (oldVersion <= 20) {
if (loaded.disassembleBlockLimit == 6) loaded.disassembleBlockLimit = 8;
}
if (oldVersion <= 21) {
loaded.preventItemPickupInGrabbingHand = true;
}
if (oldVersion <= 22) {
loaded.enableLandClaimProtection = true;
loaded.enableCooperativeLifting = true;
loaded.cooperativeForceBonusPerExtraPlayer = 0.15;
loaded.enableThrowDamage = true;
loaded.throwDamageMinSpeed = 2.2;
loaded.throwDamageScale = 0.45;
loaded.throwDamageMax = 14.0;
loaded.throwDamageWindowTicks = 60;
loaded.shoveImpulseMultiplier = 1.0;
loaded.enableTactileAudioAndParticles = true;
}
if (oldVersion <= 23) {
if (Math.abs(loaded.strengthLevelMultiplier - 1.5) < 1e-6) {
loaded.strengthLevelMultiplier = 7.0;
}
}
loaded.configVersion = CONFIG_VERSION;
loaded.sanitize();
INSTANCE = loaded;
save();
LOGGER.info("Sable Barehanded server config migrated v{} -> v{}", oldVersion, INSTANCE.configVersion);
} else {
                        LOGGER.warn("Sable Barehanded server config outdated (v{} -> v{}). Backing up to {}.backup and resetting to new defaults...",
                                loaded.configVersion, CONFIG_VERSION, FILE.getName());

                        Files.move(path, backupPath, StandardCopyOption.REPLACE_EXISTING);

                        INSTANCE = new ServerConfig();
                        INSTANCE.sanitize();
                        save();
                    }
                } else {
                    loaded.sanitize();
                    INSTANCE = loaded;
                }
            }
        } else {
            INSTANCE.sanitize();
            save();
        }
    } catch (Exception e) {
        LOGGER.error("Failed to load server config", e);
    }
}

public static void save() {
    try {
        INSTANCE.sanitize();
        if (!FILE.getParentFile().exists()) {
            FILE.getParentFile().mkdirs();
        }
        try (FileWriter writer = new FileWriter(FILE)) {
            GSON.toJson(INSTANCE, writer);
        }
    } catch (Exception e) {
        LOGGER.error("Failed to save server config", e);
    }
}

}
