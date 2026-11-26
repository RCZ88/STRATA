package bf.game;

/** Compatibility facade over the JSON registry. Face order: 0=DOWN 1=UP 2=N 3=S 4=W 5=E. */
public final class Blocks {
    private static final BlockRegistry R = BlockRegistry.get();

    public static final int AIR = R.id("air"), GRASS = R.id("grass"), DIRT = R.id("dirt"),
            STONE = R.id("stone"), COBBLE = R.id("cobblestone"), SAND = R.id("sand"),
            LOG = R.id("log"), LEAVES = R.id("leaves"), PLANKS = R.id("planks"),
            WATER = R.id("water"), GLASS = R.id("glass"), BEDROCK = R.id("bedrock"),
            COAL_ORE = R.id("coal_ore"), IRON_ORE = R.id("iron_ore"), GOLD_ORE = R.id("gold_ore"),
            DIAMOND_ORE = R.id("diamond_ore"), REDSTONE_ORE = R.id("redstone_ore"),
            LAPIS_ORE = R.id("lapis_ore"), COPPER_ORE = R.id("copper_ore"), EMERALD_ORE = R.id("emerald_ore"),
            GRAVEL = R.id("gravel"), SNOW_GRASS = R.id("snow_grass"), GLOWSTONE = R.id("glowstone"),
            BRICK = R.id("brick"), DEEPSLATE = R.id("deepslate"), GRANITE = R.id("granite"),
            DIORITE = R.id("diorite"), ANDESITE = R.id("andesite"), SANDSTONE = R.id("sandstone"),
            RED_SAND = R.id("red_sand"), CLAY = R.id("clay"), ICE = R.id("ice"),
            SNOW_BLOCK = R.id("snow_block"), OBSIDIAN = R.id("obsidian"), MOSSY_COBBLE = R.id("mossy_cobble"),
            STONE_BRICKS = R.id("stone_bricks"), LANTERN = R.id("lantern"), AMETHYST = R.id("amethyst"),
            COPPER_BLOCK = R.id("copper_block"), IRON_BLOCK = R.id("iron_block"),
            TALL_GRASS = R.id("tall_grass"), POPPY = R.id("poppy"),
            DANDELION = R.id("dandelion"), BLUE_ORCHID = R.id("blue_orchid");

    public static final int COUNT = R.count();

    public record Def(String name, int[] tiles) {}

    public static boolean solid(int id)       { return id < 0 || R.def(id).solid(); }
    public static boolean opaque(int id)      { return id < 0 || R.def(id).opaque(); }
    public static int     opacity(int id)     { return id < 0 ? 15 : R.def(id).opacity(); }
    public static int     light(int id)       { return id < 0 ? 0 : R.def(id).light(); }
    public static boolean liquid(int id)      { return id >= 0 && R.def(id).liquid(); }
    public static boolean translucent(int id) { return id >= 0 && R.def(id).translucent(); }
    public static boolean cutout(int id)      { return id >= 0 && R.def(id).cutout(); }
    public static boolean cross(int id)       { return id >= 0 && R.def(id).cross(); }
    public static boolean replaceable(int id) { return id == AIR || liquid(id) || cross(id); }
    public static double  hardness(int id)    { return id < 0 ? -1 : R.def(id).hardness(); }
    public static int[]   tiles(int id)       { return R.def(id).layers(); }
    public static String  label(int id)       { return R.def(id).name(); }
    public static String  key(int id)         { return R.def(id).key(); }
    public static String  category(int id)    { return R.def(id).category(); }
    public static Def     def(int id)         { BlockRegistry.Def d = R.def(id); return new Def(d.name(), d.layers()); }
    public static int     byKey(String k)     { return R.id(k); }

    private Blocks() {}
}