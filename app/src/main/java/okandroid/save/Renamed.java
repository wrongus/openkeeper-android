package okandroid.save;

import java.util.Map;

/** What OpenKeeper has given another name since there are saves, as those know it by its old one */
final class Renamed {

    /** Where the settings of a level are */
    static final String LEVEL = "toniarts.openkeeper.tools.convert.map.";
    private static final Map<String, Map<String, String>> CONSTANTS = Map.of(
            LEVEL + "Variable$MiscVariable$MiscType", Map.of(
                    "UNKNOWN_233", "MPD_SCORE_CREATURE_CONVERTED"),
            LEVEL + "Variable$CreatureStats$StatType", Map.of(
                    "UNKNOWN_8", "UNUSED_8",
                    "UNKNOWN_11", "UNUSED_11",
                    "UNKNOWN_12", "SCORE",
                    "UNKNOWN_14", "UNUSED_14",
                    "UNKNOWN_20", "DISARM_FAILURE_PERCENTAGE",
                    "UNKNOWN_23", "MAX_FORCE",
                    "UNKNOWN_25", "ABILITY_JUMP_HEIGHT_TILES",
                    "UNKNOWN_26", "ABILITY_CREEP_PERCENTAGE",
                    "UNKNOWN_29", "SCALE"));

    private Renamed() {
    }

    /** Null if there is no new name */
    static String constant(String type, String name) {
        return CONSTANTS.getOrDefault(type, Map.of()).get(name);
    }

    /** The way to a part of the level, with the new names in it */
    static String path(String path) {
        String[] parts = path.split("/");
        for (int i = 0; i < parts.length; i++) {
            for (Map<String, String> names : CONSTANTS.values()) {
                parts[i] = names.getOrDefault(parts[i], parts[i]);
            }
        }
        return String.join("/", parts);
    }
}
