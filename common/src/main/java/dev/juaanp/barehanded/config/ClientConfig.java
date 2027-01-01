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

public class ClientConfig {
private static final Logger LOGGER = LogUtils.getLogger();
private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
private static final File FILE = Paths.get("config", Constants.MOD_ID + "-client.json").toFile();

public int configVersion = 17;
public double verticalRotationSensitivity = 0.1;
public double horizontalRotationSensitivity = 0.1;
public double scrollDistanceSensitivity = 0.5;
public boolean invertVerticalRotation = true;
public boolean invertHorizontalRotation = true;
public boolean rotateAroundCenter = true;
public boolean toggleRotationPivot = true;
public boolean toggleRotationMode = false;
public boolean preventMovementWhileRotating = false;

public double armTransitionSpeed = 0.13;
public double armGrabLowerOffset = 1.5;
public double armTransitionDelay = 0.2;
public double armVanillaDropDistance = 1.2;
public double armEaseFullThreshold = 0.99;

public boolean hideHandsWhileGrabbing = false;
public boolean hideFirstPersonArms = false;
public boolean hideThirdPersonArms = false;
public int dynamicFovStrength = 100;

public boolean legacyHandAnimations = false;
public double immersiveHandStretch = 0.1;
public double immersiveHandMaxLength = 3.2;
public double immersiveHandShoulderOffsetX = 0.34;
public double immersiveHandShoulderOffsetY = -0.5;
public double immersiveHandShoulderOffsetZ = 0.3;
public double immersiveHandTargetOffsetX = 0.0;
public double immersiveHandTargetOffsetY = 0.0;
public double immersiveHandTargetOffsetZ = 0.0;
public double assemblyShakeMultiplier = 0.04;
public double shakeFrequencyX = 3.0;
public double shakeFrequencyY = 4.0;
public double shakeFrequencyZ = 5.0;
public double visualShakeThreshold = 0.3;

public boolean immersiveMode = false;
public boolean showPhysicsPlacementMessage = true;
public boolean showSnapCycleMessage = true;
public boolean showRotationModeMessage = true;
public boolean showPhysicsPlacementOverlay = false;
public boolean showRotationPivotBox = false;
public boolean showRotateHint = false;
public boolean showPivotHint = false;
public boolean showSnapHint = false;
public boolean showInteractHint = false;
public boolean showDistanceHint = false;
public boolean showDisassembleHint = false;
public boolean showDisassembleGhostPreview = false;
public boolean showDiegeticWeightCue = false;
public boolean showThrowChargeBar = false;
public boolean showFirstGrabHint = true;
public boolean hasSeenFirstGrabHint = false;

public double grabArmOffsetX = 0.18;
public double grabArmOffsetY = -0.6;
public double grabArmOffsetZ = -0.2;

public boolean preventAssemblyWhenMining = true;
public double barehandedAssemblyMiningThreshold = 0.08;
public boolean unsneakOnTreeBreak = true;
public boolean enableClientAssembly = true;
public boolean enableClientDisassembly = true;

public int regrabDebounceTicks = 2;

public static ClientConfig INSTANCE = new ClientConfig();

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
    verticalRotationSensitivity = sanitizeDouble(verticalRotationSensitivity, 0.1, 0.1, 2.0);
    horizontalRotationSensitivity = sanitizeDouble(horizontalRotationSensitivity, 0.1, 0.1, 2.0);
    scrollDistanceSensitivity = sanitizeDouble(scrollDistanceSensitivity, 0.5, 0.1, 2.0);

    armTransitionSpeed = sanitizeDouble(armTransitionSpeed, 0.13, 0.05, 0.5);
    armGrabLowerOffset = sanitizeDouble(armGrabLowerOffset, 1.5, 0.0, 10.0);
    armTransitionDelay = sanitizeDouble(armTransitionDelay, 0.2, 0.0, 1.0);
    armVanillaDropDistance = sanitizeDouble(armVanillaDropDistance, 1.2, 0.0, 10.0);
    armEaseFullThreshold = sanitizeDouble(armEaseFullThreshold, 0.99, 0.5, 1.0);

    assemblyShakeMultiplier = sanitizeDouble(assemblyShakeMultiplier, 0.04, 0.0, 0.2);
    shakeFrequencyX = sanitizeDouble(shakeFrequencyX, 3.0, 0.0, 100.0);
    shakeFrequencyY = sanitizeDouble(shakeFrequencyY, 4.0, 0.0, 100.0);
    shakeFrequencyZ = sanitizeDouble(shakeFrequencyZ, 5.0, 0.0, 100.0);
    visualShakeThreshold = sanitizeDouble(visualShakeThreshold, 0.3, 0.0, 10.0);

grabArmOffsetX = sanitizeDouble(grabArmOffsetX, 0.18, -5.0, 5.0);
grabArmOffsetY = sanitizeDouble(grabArmOffsetY, -0.6, -5.0, 5.0);
grabArmOffsetZ = sanitizeDouble(grabArmOffsetZ, -0.2, -5.0, 5.0);
immersiveHandStretch = sanitizeDouble(immersiveHandStretch, 0.1, 0.0, 1.0);
immersiveHandMaxLength = sanitizeDouble(immersiveHandMaxLength, 3.2, 0.5, 6.0);
immersiveHandShoulderOffsetX = sanitizeDouble(immersiveHandShoulderOffsetX, 0.34, -1.0, 1.0);
immersiveHandShoulderOffsetY = sanitizeDouble(immersiveHandShoulderOffsetY, -0.5, -1.5, 0.5);
immersiveHandShoulderOffsetZ = sanitizeDouble(immersiveHandShoulderOffsetZ, 0.3, -1.0, 1.0);
immersiveHandTargetOffsetX = sanitizeDouble(immersiveHandTargetOffsetX, 0.0, -1.0, 1.0);
immersiveHandTargetOffsetY = sanitizeDouble(immersiveHandTargetOffsetY, 0.0, -1.0, 1.0);
immersiveHandTargetOffsetZ = sanitizeDouble(immersiveHandTargetOffsetZ, 0.0, -1.0, 1.0);
barehandedAssemblyMiningThreshold = sanitizeDouble(barehandedAssemblyMiningThreshold, 0.08, 0.01, 1.0);
regrabDebounceTicks = sanitizeInt(regrabDebounceTicks, 0, 100);
dynamicFovStrength = sanitizeInt(dynamicFovStrength, 0, 200);
}

public static void load() {
    Path path = FILE.toPath();
    Path backupPath = path.resolveSibling(FILE.getName() + ".backup");

    try {
if (Files.exists(path)) {
ClientConfig loaded;
try (FileReader reader = new FileReader(FILE)) {
loaded = GSON.fromJson(reader, ClientConfig.class);
}
if (loaded != null) {
if (loaded.configVersion < INSTANCE.configVersion) {
if (loaded.configVersion == 11 || loaded.configVersion == 12 || loaded.configVersion == 13 || loaded.configVersion == 14 || loaded.configVersion == 15 || loaded.configVersion == 16) {
int oldVer = loaded.configVersion;
if (oldVer == 11) {
loaded.enableClientAssembly = true;
loaded.enableClientDisassembly = true;
}
if (oldVer <= 13) {
loaded.showDisassembleGhostPreview = false;
loaded.showDiegeticWeightCue = false;
loaded.showThrowChargeBar = false;
loaded.showFirstGrabHint = true;
}
if (oldVer <= 14) {
loaded.rotateAroundCenter = true;
loaded.toggleRotationPivot = true;
}
if (oldVer <= 15) {
loaded.toggleRotationMode = false;
}
if (oldVer <= 16) {
loaded.dynamicFovStrength = 100;
}
loaded.configVersion = INSTANCE.configVersion;
loaded.sanitize();
INSTANCE = loaded;
save();
LOGGER.info("Sable Barehanded client config migrated v{} -> v{}", oldVer, INSTANCE.configVersion);
} else {
LOGGER.warn("Sable Barehanded client config outdated (v{} -> v{}). Backing up to {}.backup and resetting to new defaults...",
loaded.configVersion, INSTANCE.configVersion, FILE.getName());
Files.move(path, backupPath, StandardCopyOption.REPLACE_EXISTING);
INSTANCE = new ClientConfig();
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
        LOGGER.error("Failed to load client config", e);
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
        LOGGER.error("Failed to save client config", e);
    }
}

}
