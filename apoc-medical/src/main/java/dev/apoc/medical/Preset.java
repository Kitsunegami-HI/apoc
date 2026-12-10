package dev.apoc.medical;

/**
 * How hard being hurt is (design doc, medical: the difficulty presets): what every {@link MedicalConfig.Setting} is
 * unless the config says otherwise. Survival is what the mod on its own plays as; hardcore is the modpack's.
 */
public enum Preset {
    CASUAL, SURVIVAL, HARDCORE
}
