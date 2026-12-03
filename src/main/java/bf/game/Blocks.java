package bf.game;

/**
 * Block id constants. blocks.json + BlockRegistry are the SINGLE SOURCE OF
 * TRUTH for block lookup/IDs; this file only mirrors the constants so Java
 * code can reference them without string lookups. bf.debug.HeadlessTest
 * asserts every constant below matches its blocks.json key and id - if the
 * two drift apart the build fails loudly (there is no external generator
 * script anymore).
 * 111 blocks, ids match src/main/resources/blocks.json exactly.
 * Phase 3: +109 monolith_plating (resonance-locked boss arena stone), +110 rubble.
 * Phase 7: +130 optic_cyan (palette), +131..137 machines/fixtures,
 * +138 foundry_riveted_steel (recipe texture).
 * Phase 8: +139..143 Wave 3 structure material PNG blocks (rusted_pipes,
 * conduit_trim, worn_timber_beam, cushioned_bulkhead, oxidized_copper_plate),
 * +144 untitled_7d59 (studio PNG), +145 untitled_a874 (studio layers recipe),
 * +146 optic_glass, +147 archived_tablet (placeable lore block),
 * +148 weathered_basalt, +149 layered_slate (terrain variety),
 * +150 waterwheel_generator (Phase 8 landmark turbine, renderType-3).
 * Every static query delegates to the registry loaded by BlockRegistry.load().
 */
public final class Blocks {
    public static final int COUNT = 225;   // G5.5: +24 regional palette blocks (0..224)

    public static final int AIR = 0;
    public static final int GRASS = 1;
    public static final int DIRT = 2;
    public static final int STONE = 3;
    public static final int COBBLESTONE = 4;
    public static final int SAND = 5;
    public static final int LOG = 6;
    public static final int LEAVES = 7;
    public static final int PLANKS = 8;
    public static final int WATER = 9;
    public static final int GLASS = 10;
    public static final int BEDROCK = 11;
    public static final int COAL_ORE = 12;
    public static final int IRON_ORE = 13;
    public static final int GOLD_ORE = 14;
    public static final int DIAMOND_ORE = 15;
    public static final int REDSTONE_ORE = 16;
    public static final int LAPIS_ORE = 17;
    public static final int COPPER_ORE = 18;
    public static final int EMERALD_ORE = 19;
    public static final int GRAVEL = 20;
    public static final int SNOW_GRASS = 21;
    public static final int GLOWSTONE = 22;
    public static final int BRICK = 23;
    public static final int DEEPSLATE = 24;
    public static final int GRANITE = 25;
    public static final int DIORITE = 26;
    public static final int ANDESITE = 27;
    public static final int SANDSTONE = 28;
    public static final int RED_SAND = 29;
    public static final int CLAY = 30;
    public static final int ICE = 31;
    public static final int SNOW_BLOCK = 32;
    public static final int OBSIDIAN = 33;
    public static final int MOSSY_COBBLE = 34;
    public static final int STONE_BRICKS = 35;
    public static final int LANTERN = 36;
    public static final int AMETHYST = 37;
    public static final int COPPER_BLOCK = 38;
    public static final int IRON_BLOCK = 39;
    public static final int TALL_GRASS = 40;
    public static final int POPPY = 41;
    public static final int DANDELION = 42;
    public static final int BLUE_ORCHID = 43;
    public static final int PODZOL = 44;
    public static final int SPRUCE_LOG = 45;
    public static final int SPRUCE_LEAVES = 46;
    public static final int SPRUCE_PLANKS = 47;
    public static final int ACACIA_LOG = 48;
    public static final int ACACIA_LEAVES = 49;
    public static final int ACACIA_PLANKS = 50;
    public static final int TERRACOTTA = 51;
    public static final int RED_TERRACOTTA = 52;
    public static final int ORANGE_TERRACOTTA = 53;
    public static final int YELLOW_TERRACOTTA = 54;
    public static final int VINE = 55;
    public static final int LILY_PAD = 56;
    public static final int CACTUS = 57;
    public static final int SUGAR_CANE = 58;
    public static final int PUMPKIN = 59;
    public static final int MELON = 60;
    public static final int HAY_BALE = 61;
    public static final int WOOL_WHITE = 62;
    public static final int WOOL_RED = 63;
    public static final int WOOL_BLUE = 64;
    public static final int CONCRETE_WHITE = 65;
    public static final int CONCRETE_BLACK = 66;
    public static final int PRISMARINE = 67;
    public static final int SEA_LANTERN = 68;
    public static final int CORAL_PINK = 69;
    public static final int CORAL_BLUE = 70;
    public static final int KELP = 71;
    public static final int SEAGRASS = 72;
    public static final int DEAD_BUSH = 73;
    public static final int FERN = 74;
    public static final int LAVA = 75;
    public static final int BIRCH_LOG = 76;
    public static final int BIRCH_LEAVES = 77;
    public static final int BIRCH_PLANKS = 78;
    public static final int CHERRY_LOG = 79;
    public static final int CHERRY_LEAVES = 80;
    public static final int MOSS_BLOCK = 81;
    public static final int MUD = 82;
    public static final int PACKED_MUD = 83;
    public static final int MYCELIUM = 84;
    public static final int BASALT = 85;
    public static final int BLACKSTONE = 86;
    public static final int TUFF = 87;
    public static final int CALCITE = 88;
    public static final int DRIPSTONE_BLOCK = 89;
    public static final int RED_SANDSTONE = 90;
    public static final int SMOOTH_STONE = 91;
    public static final int COAL_BLOCK = 92;
    public static final int GOLD_BLOCK = 93;
    public static final int DIAMOND_BLOCK = 94;
    public static final int EMERALD_BLOCK = 95;
    public static final int LAPIS_BLOCK = 96;
    public static final int REDSTONE_BLOCK = 97;
    public static final int WHEAT = 98;
    public static final int CORNFLOWER = 99;
    public static final int WHITE_TULIP = 100;
    public static final int MUSHROOM_RED = 101;
    public static final int MUSHROOM_BROWN = 102;
    public static final int TORCH = 103;
    public static final int PACKED_ICE = 104;
    public static final int BLUE_ICE = 105;
    public static final int MOSSY_STONE_BRICKS = 106;
    public static final int CRACKED_STONE_BRICKS = 107;
    public static final int WORKBENCH = 108;
    public static final int MONOLITH_PLATING = 109;
    public static final int RUBBLE = 110;
    // ---- Phase 4: Era 1-2 materials + machines ----
    public static final int WEATHERED_IRON = 111;
    public static final int CUT_TIMBER = 112;
    public static final int POURED_CONCRETE = 113;
    public static final int PRESSURE_GLASS = 114;
    public static final int HAZARD_ENAMEL = 115;
    public static final int WET_SOOT = 116;
    public static final int ABYSSAL_CHITIN = 117;
    public static final int HYDRO_TURBINE = 118;
    public static final int RELAY_PYLON = 119;
    public static final int ORE_CRUSHER = 120;
    public static final int THERMAL_SMELTER = 121;
    // ---- Phase 6: v1 asset palette + ruin transition kit ----
    public static final int OXIDIZED_COPPER = 122;
    public static final int BRUSHED_BRASS = 123;
    public static final int SOOT_BASALT_STEEL = 124;
    public static final int SPIRE_CERAMIC = 125;
    public static final int RUBBLE_SKIRT = 126;
    public static final int SEDIMENT_FILL = 127;
    public static final int BROKEN_EDGE_BLOCK = 128;
    public static final int EMBEDDED_FRAGMENT = 129;
    // ---- Phase 7: optic emissive palette + Wave 2 machines/fixtures ----
    public static final int OPTIC_CYAN = 130;
    public static final int FLOODLIGHT_TOWER = 131;
    public static final int ARC_BRAZIER = 132;
    public static final int CONVEYOR_BELT = 133;
    public static final int CAPACITOR_BANK = 134;
    public static final int BLAST_FURNACE = 135;
    public static final int DYNAMO_CORE = 136;
    public static final int WATERWHEEL_GEN = 137;
    public static final int FOUNDRY_RIVETED_STEEL = 138;
    // ---- Phase 8: Wave 3 structure materials + studio blocks + gameplay blocks ----
    public static final int RUSTED_PIPES = 139;
    public static final int CONDUIT_TRIM = 140;
    public static final int WORN_TIMBER_BEAM = 141;
    public static final int CUSHIONED_BULKHEAD = 142;
    public static final int OXIDIZED_COPPER_PLATE = 143;
    public static final int UNTITLED_7D59 = 144;
    public static final int UNTITLED_A874 = 145;
    public static final int OPTIC_GLASS = 146;
    public static final int ARCHIVED_TABLET = 147;
    public static final int WEATHERED_BASALT = 148;
    public static final int LAYERED_SLATE = 149;
    public static final int WATERWHEEL_GENERATOR = 150;
    /** Phase 9 lighting tiers: wall sconce (T2) + ceiling lamp (T3). */
    public static final int WALL_SCONCE = 151;
    public static final int CEILING_LAMP = 152;
    // ---- Stage-B lighting & industrial grate blocks (exact IDs 153-163) ----
    public static final int HIGHBAY_SODIUM_PANEL = 153;
    public static final int FORGE_HEARTH_GRATE = 154;
    public static final int ARC_CONDUIT_CORE = 155;
    public static final int BULKHEAD_CAGE_LAMP = 156;
    public static final int VOLTAGE_STRIP_PANEL = 157;
    public static final int CORRIDOR_SCONCE_BLOCK = 158;
    public static final int SMOLDER_SLAG_VENT = 159;
    public static final int GLOOM_VEIN_STONE = 160;
    public static final int HAZARD_GUIDE_TRIM = 161;
    public static final int INDUSTRIAL_FLOOR_GRATE = 162;
    public static final int BARRED_VENT_SCREEN = 163;
    // ---- Stage-A static-layout boxmodel machines + interactive fixtures (164-169) ----
    public static final int FIELD_TETHER_STAKE = 164;
    public static final int CATENARY_POWER_PYLON = 165;
    public static final int OSCILLOSCOPE_FIELD_CONSOLE = 166;
    public static final int CAMP_SENTRY_TURRET = 167;
    public static final int CAMP_TRANSFORMER_BOX = 168;
    public static final int ORBITAL_LOOT_POD = 169;
    // ---- Wave 4: the fractional palette (N-class = generator terrain-capable) ----
    public static final int MOSSED_CONCRETE = 170;
    public static final int TILTED_SLAB_CONCRETE = 171;
    public static final int SHELF_LOAM = 172;
    public static final int RIVER_COBBLE = 173;
    public static final int BUTTRESS_CEDAR_LOG = 174;
    public static final int ASH_SOIL = 175;
    public static final int SLAG_CRUST = 176;
    public static final int HEX_BENCH_BASALT = 177;
    public static final int TRENCH_SILT = 178;
    public static final int VENT_BASALT = 179;
    public static final int CEDAR_CANOPY_PLATE = 180;
    public static final int BRAMBLE_VINE = 181;
    public static final int SLUICE_GATE_STEEL = 182;
    public static final int FROZEN_TITANIUM = 183;
    public static final int COOLED_INGOT = 184;
    public static final int COOLANT_PIPE = 185;
    public static final int CINDER_GLASS = 186;
    public static final int RIVETED_HULL_PLATE = 187;
    public static final int ABYSSAL_KELP = 188;
    public static final int SPIRE_CERAMIC_TILE = 189;
    public static final int MIRROR_PANEL = 190;
    public static final int BRASS_GIMBAL_BLOCK = 191;
    public static final int CLOUD_MOSS = 192;
    public static final int MAG_RAIL_PLATE = 193;
    public static final int BURIED_CONDUIT = 194;
    public static final int GRID_LAMP = 195;
    public static final int GRID_LAMP_OFF = 196;
    public static final int CHARTER_LAMP = 197;
    public static final int CAST_CONCRETE_BRUT = 198;
    /** PART 1 (dual-state mirror): the upright thin reflector (block 190 is the flush floor state). */
    public static final int MIRROR_PANEL_UPRIGHT = 199;
    public static final int MOSS_CONCRETE_DECK = 201;   // G5.5 regional palette
    public static final int AQUEDUCT_VINE_CURTAIN = 202;   // G5.5 regional palette
    public static final int BRACKET_SHELF_FUNGUS = 203;   // G5.5 regional palette
    public static final int QUARRY_BASALT_BENCH = 204;   // G5.5 regional palette
    public static final int SOOT_STEEL_PLATE = 205;   // G5.5 regional palette
    public static final int BRUSHED_BRASS_CASING = 206;   // G5.5 regional palette
    public static final int PRESSURIZED_COOLANT_PIPE = 207;   // G5.5 regional palette
    public static final int VITRIFIED_SLAG_BLOCK = 208;   // G5.5 regional palette
    public static final int ABYSSAL_SEABED_ROCK = 209;   // G5.5 regional palette
    public static final int PRESSURE_HULL_BULKHEAD = 210;   // G5.5 regional palette
    public static final int SPIRE_CERAMIC_SLAB = 211;   // G5.5 regional palette
    public static final int SPIRE_CERAMIC_TRIM = 212;   // G5.5 regional palette
    public static final int SPIRE_CARBON_TRUSS = 213;   // G5.5 regional palette
    public static final int RIFT_SHEAR_ROCK = 214;   // G5.5 regional palette
    public static final int BUTTRESS_CEDAR_ROOT = 215;   // G5.5 regional palette
    public static final int IRON_PINE_TRUNK = 216;   // G5.5 regional palette
    public static final int IRON_PINE_NEEDLE = 217;   // G5.5 regional palette
    public static final int CABLE_KELP_STEM = 218;   // G5.5 regional palette
    public static final int KELP_GLOW_TIP = 219;   // G5.5 regional palette
    public static final int TUNING_FORK_VANE = 220;   // G5.5 regional palette
    public static final int US_FLOOR_GRATE_DECK = 221;   // G5.5 regional palette
    public static final int COPPER_BUSBAR_OUTCROP = 222;   // G5.5 regional palette
    public static final int SLAG_CRYSTAL_SPIRE = 223;   // G5.5 regional palette
    public static final int GLOOM_FRACTURE_BRAMBLE = 224;   // G5.5 regional palette

    /** Phase 7: cell-anchored machine/fixture renderType-3 id range. */
    public static boolean isPhase7Machine(int id) {
        return id >= FLOODLIGHT_TOWER && id <= WATERWHEEL_GEN;
    }

    /** Phase 8: landmark turbine renderType-3 machine id. */
    public static boolean isPhase8Machine(int id) {
        return id == WATERWHEEL_GENERATOR;
    }

    /** Stage A (Sprint 2A): static-layout boxmodel machines + interactive
     *  fixtures (renderType 3, non-occluder) - tether stake, catenary pylon,
     *  oscilloscope console, sentry turret, transformer box, loot pod. */
    public static boolean isStageAMachine(int id) {
        return id >= FIELD_TETHER_STAKE && id <= ORBITAL_LOOT_POD;
    }

    /** Parallel array of keys, index = id. */
    public static final String[] KEYS = {
        "air",
        "grass",
        "dirt",
        "stone",
        "cobblestone",
        "sand",
        "log",
        "leaves",
        "planks",
        "water",
        "glass",
        "bedrock",
        "coal_ore",
        "iron_ore",
        "gold_ore",
        "diamond_ore",
        "redstone_ore",
        "lapis_ore",
        "copper_ore",
        "emerald_ore",
        "gravel",
        "snow_grass",
        "glowstone",
        "brick",
        "deepslate",
        "granite",
        "diorite",
        "andesite",
        "sandstone",
        "red_sand",
        "clay",
        "ice",
        "snow_block",
        "obsidian",
        "mossy_cobble",
        "stone_bricks",
        "lantern",
        "amethyst",
        "copper_block",
        "iron_block",
        "tall_grass",
        "poppy",
        "dandelion",
        "blue_orchid",
        "podzol",
        "spruce_log",
        "spruce_leaves",
        "spruce_planks",
        "acacia_log",
        "acacia_leaves",
        "acacia_planks",
        "terracotta",
        "red_terracotta",
        "orange_terracotta",
        "yellow_terracotta",
        "vine",
        "lily_pad",
        "cactus",
        "sugar_cane",
        "pumpkin",
        "melon",
        "hay_bale",
        "wool_white",
        "wool_red",
        "wool_blue",
        "concrete_white",
        "concrete_black",
        "prismarine",
        "sea_lantern",
        "coral_pink",
        "coral_blue",
        "kelp",
        "seagrass",
        "dead_bush",
        "fern",
        "lava",
        "birch_log",
        "birch_leaves",
        "birch_planks",
        "cherry_log",
        "cherry_leaves",
        "moss_block",
        "mud",
        "packed_mud",
        "mycelium",
        "basalt",
        "blackstone",
        "tuff",
        "calcite",
        "dripstone_block",
        "red_sandstone",
        "smooth_stone",
        "coal_block",
        "gold_block",
        "diamond_block",
        "emerald_block",
        "lapis_block",
        "redstone_block",
        "wheat",
        "cornflower",
        "white_tulip",
        "mushroom_red",
        "mushroom_brown",
        "torch",
        "packed_ice",
        "blue_ice",
        "mossy_stone_bricks",
        "cracked_stone_bricks",
        "workbench",
        "monolith_plating",
        "rubble",
        "weathered_iron",
        "cut_timber",
        "poured_concrete",
        "pressure_glass",
        "hazard_enamel",
        "wet_soot",
        "abyssal_chitin",
        "hydro_turbine",
        "relay_pylon",
        "ore_crusher",
        "thermal_smelter",
        // Phase 6: v1 asset palette + ruin transition kit
        "oxidized_copper",
        "brushed_brass",
        "soot_basalt_steel",
        "spire_ceramic",
        "rubble_skirt",
        "sediment_fill",
        "broken_edge_block",
        "embedded_fragment",
        // Phase 7: optic emissive palette + Wave 2 machines/fixtures
        "optic_cyan",
        "floodlight_tower",
        "arc_brazier",
        "conveyor_belt",
        "capacitor_bank",
        "blast_furnace",
        "dynamo_core",
        "waterwheel_gen",
        "foundry_riveted_steel",
        // Phase 8: Wave 3 materials + studio blocks + gameplay blocks
        "rusted_pipes",
        "conduit_trim",
        "worn_timber_beam",
        "cushioned_bulkhead",
        "oxidized_copper_plate",
        "untitled_7d59",
        "untitled_a874",
        "optic_glass",
        "archived_tablet",
        "weathered_basalt",
        "layered_slate",
        "waterwheel_generator",
        "wall_sconce",
        "ceiling_lamp",
        // Stage-B lighting & industrial grate blocks (153-163)
        "highbay_sodium_panel",
        "forge_hearth_grate",
        "arc_conduit_core",
        "bulkhead_cage_lamp",
        "voltage_strip_panel",
        "corridor_sconce_block",
        "smolder_slag_vent",
        "gloom_vein_stone",
        "hazard_guide_trim",
        "industrial_floor_grate",
        "barred_vent_screen",
        // Stage-A static-layout boxmodel machines + interactive fixtures (164-169)
        "field_tether_stake",
        "catenary_power_pylon",
        "oscilloscope_field_console",
        "camp_sentry_turret",
        "camp_transformer_box",
        "orbital_loot_pod",
        // GROUP 6: the Arc Calibration Lathe (gear forge machine, id 200)
        "arc_calibration_lathe",
    };

    /** GROUP 6: the Arc Calibration Lathe block id (gear enhancement/reforge). */
    public static final int ARC_CALIBRATION_LATHE = 200;

    /** GROUP 6: shape-kit bitmask of a block (1 = cube-only, 15 = full kit). */
    public static int shapeLayers(int id) {
        return valid(id) ? BlockRegistry.get().def(id).shapeLayers() : 1;
    }

    /** GROUP 6: true when the block's material admits non-cube Core-12 forms. */
    public static boolean canShape(int id) {
        return valid(id) && BlockRegistry.get().def(id).shapeLayers() != 1;
    }

    private Blocks() { }

    public static boolean valid(int id) { return id >= 0 && id < COUNT; }
    public static boolean solid(int id)   { return valid(id) && BlockRegistry.get().def(id).solid(); }
    public static boolean opaque(int id)  { return valid(id) && BlockRegistry.get().def(id).opaque(); }

    // ---- Wave 1 Two-World terrain classification (blocks.json terrainClass) ----
    /** Rigid: industrial/structural/machine/ore - the default when the field is
     *  omitted. Placing an R block promotes fractional Class N cells below it
     *  back to full 8/8 height (World.setBlock Two-World rule). */
    public static final String TC_RIGID = "R";
    /** Natural: the 34 generator terrain keys - the only class allowed to carry
     *  fractional (1/8 m) column heights. */
    public static final String TC_NATURAL = "N";
    /** Surface-attached: non-solid flora/decor that anchors flush onto the
     *  fractional terrain surface; never promotes the cell below it. */
    public static final String TC_SURFACE = "S";

    /** Terrain class of a block id: "N", "S", or "R" (default for anything
     *  untagged or invalid, including air). */
    public static String terrainClass(int id) {
        return valid(id) ? BlockRegistry.get().def(id).terrainClass() : TC_RIGID;
    }
    /** Class N (natural generator terrain - fractional-height capable). */
    public static boolean isNatural(int id) {
        return valid(id) && BlockRegistry.get().def(id).terrainClass().equals(TC_NATURAL);
    }
    /** Class R (rigid full-cube blocks; the default class). */
    public static boolean isRigid(int id) {
        return !isNatural(id) && !isSurfaceAttached(id);
    }
    /** Class S (surface-attached flora/decor). */
    public static boolean isSurfaceAttached(int id) {
        return valid(id) && BlockRegistry.get().def(id).terrainClass().equals(TC_SURFACE);
    }
    /** Phase 5 Round-5 P0: a full-cube face OCCLUDER for the mesher. Machine
     *  cells (renderType 3) are opaque+solid for physics, light and the RT
     *  voxel tracer, but they emit NO chunk geometry - their visible body is
     *  a narrower boxmodel. Treating them as occluders culled the solid
     *  floor/wall faces directly behind narrow machine bodies, leaving void
     *  seams (confirmed in Mesher.faceVisible). Only true full-cube opaque
     *  blocks occlude neighbor faces now. */
    public static boolean occluder(int id) {
        if (!opaque(id)) return false;
        return valid(id) && BlockRegistry.get().def(id).renderType != 3;
    }
    public static boolean cross(int id)   { return valid(id) && BlockRegistry.get().def(id).cross(); }
    public static boolean cutout(int id)  { return valid(id) && BlockRegistry.get().def(id).cutout(); }
    public static boolean translucent(int id) { return valid(id) && BlockRegistry.get().def(id).translucent(); }
    public static boolean liquid(int id)  { return valid(id) && BlockRegistry.get().def(id).liquid(); }
    /** Phase 3 placement fix: air itself is always replaceable (the blocks.json
     *  entry was missing the flag, which silently blocked placing into open air
     *  in BOTH mesh modes). */
    public static boolean replaceable(int id) {
        if (id == 0) return true;
        return valid(id) && BlockRegistry.get().def(id).replaceable();
    }
    public static boolean emissive(int id) { return valid(id) && BlockRegistry.get().def(id).emissive(); }
    public static int light(int id)       { return valid(id) ? BlockRegistry.get().def(id).light() : 0; }
    public static int opacity(int id)     { return valid(id) ? BlockRegistry.get().def(id).opacity() : 15; }
    public static float hardness(int id)  { return valid(id) ? BlockRegistry.get().def(id).hardness() : 1f; }
    public static float rough(int id)     { return valid(id) ? BlockRegistry.get().def(id).roughness() : 0.9f; }
    public static float metal(int id)     { return valid(id) ? BlockRegistry.get().def(id).metallic() : 0f; }
    public static String name(int id)     { return valid(id) ? BlockRegistry.get().def(id).name() : "?"; }
    public static String key(int id)      { return valid(id) && id < KEYS.length ? KEYS[id] : registryKey(id); }
    /** GROUP 6 fix: ids appended to blocks.json after KEYS was authored
     *  (the boxmodel fixtures + the Calibration Lathe) resolve through the
     *  registry - the static array was already out of bounds for them. */
    private static String registryKey(int id) {
        if (!valid(id)) return "air";
        BlockRegistry.Def d = BlockRegistry.get().def(id);
        return d != null ? d.key : "air";
    }
    public static String category(int id) { return valid(id) ? BlockRegistry.get().def(id).category() : "none"; }
    public static int idOf(String key)    { return BlockRegistry.get().id(key); }
    public static int flowTicks(int id)   { return valid(id) ? BlockRegistry.get().def(id).flowTicks() : 5; }

    // ---- Phase 3A structural queries (blocks.json is the source of truth) ----
    public static float mass(int id)                { return valid(id) ? BlockRegistry.get().def(id).mass() : 0f; }
    public static int maxHorizontalSupport(int id)  { return valid(id) ? BlockRegistry.get().def(id).maxHorizontalSupport() : 0; }
    public static float compressiveStrength(int id) { return valid(id) ? BlockRegistry.get().def(id).compressiveStrength() : 0f; }
    /** Declared item drop key, null = drop itself, "none" = drop nothing. */
    public static String dropKey(int id)            { return valid(id) ? BlockRegistry.get().def(id).dropId() : null; }
    public static int dropCount(int id)             { return valid(id) ? BlockRegistry.get().def(id).dropCount() : 1; }
    /** Structural participation: mass-bearing solid blocks only (flora/liquids excluded). */
    public static boolean structural(int id)        { return solid(id) && mass(id) > 0f; }
    /** Per-face atlas layers for a block id: int[]{top, bottom, side}. */
    public static int[] tiles(int id)     {
        BlockRegistry.Def d = BlockRegistry.get().def(id);
        int t = d.layerTop    >= 0 ? d.layerTop    : d.layerSide;
        int b = d.layerBottom >= 0 ? d.layerBottom : t;
        int s = d.layerSide   >= 0 ? d.layerSide   : d.layerTop;
        return new int[]{ t, b, s };
    }
}
