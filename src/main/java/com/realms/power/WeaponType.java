package com.realms.power;

import org.bukkit.Material;

public enum WeaponType {
    INFERNO("Inferno", Material.BLAZE_ROD, "Fire Warrior",
            "Cinder Wave", "Furnace Seal", "Sunfall"),
    FROSTBITE("Frostbite", Material.ICE, "Ice Guardian",
            "Crystal Mine", "Glacial Shell", "Whiteout"),
    VOID_REAPER("Void Reaper", Material.IRON_HOE, "Shadow Assassin",
            "Rift Rend", "Echo Anchor", "Eclipse"),
    STORMBREAKER("Stormbreaker", Material.TRIDENT, "Thunder Knight",
            "Arc Lance", "Static Relay", "Skyfork"),
    NATURES_WRATH("Nature's Wrath", Material.DIAMOND_HOE, "Forest Druid",
            "Thorn Whip", "Bloom", "Wildheart"),
    CELESTIAL("Celestial", Material.GOLDEN_SWORD, "Light Paladin",
            "Prism Guard", "Radiant Counter", "Dawnbeam"),
    PHANTOM_LONGBOW("Phantom Longbow", Material.BOW, "Ranged",
            "Astral Bolt", "Snare Arrow", "Starfall");

    private final String display;
    private final Material material;
    private final String className;
    private final String activeOne;
    private final String activeTwo;
    private final String ultimate;

    WeaponType(String display, Material material, String className,
               String activeOne, String activeTwo, String ultimate) {
        this.display = display;
        this.material = material;
        this.className = className;
        this.activeOne = activeOne;
        this.activeTwo = activeTwo;
        this.ultimate = ultimate;
    }

    public int modelId() { return 7101 + ordinal(); }

    public String display() { return display; }
    public Material material() { return material; }
    public String className() { return className; }
    public String activeOne() { return activeOne; }
    public String activeTwo() { return activeTwo; }
    public String ultimate() { return ultimate; }

    public static WeaponType fromString(String input) {
        if (input == null) return null;
        String normalized = input.toLowerCase().replace(" ", "_").replace("'", "");
        for (WeaponType type : values()) {
            if (type.name().toLowerCase().equals(normalized)
                    || type.display.toLowerCase().replace(" ", "_").replace("'", "").equals(normalized)) {
                return type;
            }
        }
        return null;
    }
}
