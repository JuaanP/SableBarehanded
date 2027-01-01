package dev.juaanp.barehanded.config;

public enum ServerConfigPreset {
CUSTOM,
VANILLA_BALANCED,
REALISTIC_HEAVY,
SANDBOX_FUN,
SMP_SAFE;



public void applyTo(ServerConfig cfg) {
    if (cfg == null || this == CUSTOM) return;
    switch (this) {
        case VANILLA_BALANCED -> {
            cfg.maxForce = 90.0;
            cfg.strengthLevelMultiplier = 7.0;
            cfg.enableEncumbrance = true;
            cfg.enableExhaustion = true;
            cfg.enablePhysicalTether = true;
            cfg.enableBarehandedAssembly = true;
            cfg.enablePhysicsBlockPlacement = true;
            cfg.enableImpactDisassemble = true;
            cfg.enableKeybindDisassemble = true;
            cfg.disassembleBlockLimit = 8;
            cfg.blockLimit = 0;
            cfg.throwVelocityMultiplier = 1.25;
            cfg.maxReleaseLinearSpeed = 12.0;
            cfg.enableThrowDamage = true;
            cfg.enableCooperativeLifting = true;
            cfg.enableLandClaimProtection = true;
            cfg.preventPropSurfing = true;
            cfg.allowGrabbingUnbreakableBlocks = false;
            cfg.allowGrabbingSpawners = false;
            cfg.enableHealthHungerStrengthScaling = false;
        }
        case REALISTIC_HEAVY -> {
            cfg.maxForce = 65.0;
            cfg.strengthLevelMultiplier = 4.5;
            cfg.enableEncumbrance = true;
            cfg.weightPenaltyMultiplier = 0.55;
            cfg.maxMovementPenalty = 0.90;
            cfg.enableExhaustion = true;
            cfg.exhaustionIdleRate = 0.04;
            cfg.exhaustionMovementRate = 0.07;
            cfg.enablePhysicalTether = true;
            cfg.enableHealthHungerStrengthScaling = true;
            cfg.minHealthHungerStrengthFactor = 0.30;
            cfg.throwVelocityMultiplier = 0.95;
            cfg.maxReleaseLinearSpeed = 9.0;
            cfg.enableThrowDamage = true;
            cfg.enableCooperativeLifting = true;
            cfg.cooperativeForceBonusPerExtraPlayer = 0.20;
            cfg.disassembleBlockLimit = 6;
            cfg.enableLandClaimProtection = true;
            cfg.preventPropSurfing = true;
        }
        case SANDBOX_FUN -> {
            cfg.maxForce = 280.0;
            cfg.strengthLevelMultiplier = 10.0;
            cfg.enableEncumbrance = false;
            cfg.enableExhaustion = false;
            cfg.enablePhysicalTether = false;
            cfg.enableBarehandedAssembly = true;
            cfg.enablePhysicsBlockPlacement = true;
            cfg.disassembleBlockLimit = 32;
            cfg.blockLimit = 0;
            cfg.throwVelocityMultiplier = 1.85;
            cfg.maxReleaseLinearSpeed = 20.0;
            cfg.shoveImpulseMultiplier = 1.5;
            cfg.enableThrowDamage = true;
            cfg.throwDamageMax = 24.0;
            cfg.enableCooperativeLifting = true;
            cfg.preventPropSurfing = false;
            cfg.allowGrabbingSpawners = true;
        }
        case SMP_SAFE -> {
            cfg.maxForce = 85.0;
            cfg.strengthLevelMultiplier = 5.5;
            cfg.enableEncumbrance = true;
            cfg.enableExhaustion = true;
            cfg.enablePhysicalTether = true;
            cfg.enableLandClaimProtection = true;
            cfg.preventPropSurfing = true;
            cfg.allowGrabbingSpawners = false;
            cfg.allowGrabbingUnbreakableBlocks = false;
            cfg.preventGrabbingSubLevelsWithUngrabbableBlocks = true;
            cfg.disassembleBlockLimit = 6;
            cfg.blockLimit = 24;
            cfg.enableThrowDamage = false;
            cfg.enableCooperativeLifting = true;
            cfg.enableBarehandedAssembly = true;
            cfg.enablePhysicsBlockPlacement = true;
        }
        default -> {}
    }
    cfg.sanitize();
}

}