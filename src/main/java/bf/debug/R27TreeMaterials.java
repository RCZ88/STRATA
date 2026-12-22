package bf.debug;

/** R27 forensic: what block ids do the tree structure materials resolve to?
 *  Prints each material's alias/texture -> block id + key, and flags any
 *  block whose painted atlas layer is mostly transparent (the 'natural
 *  blocks look transparent' probe). */
public final class R27TreeMaterials {
    public static void main(String[] args) throws Exception {
        bf.game.BlockRegistry.load();
        bf.game.AssetRegistry.get();
        bf.util.Rng rng = null; // unused
        bf.world.WorldGen gen = null;
        // StructureLoader needs (World, WorldGen) - but loadAll only reads the
        // classpath structures; pass nulls guarded? Safer: replicate the exact
        // material resolution inline for every structures/*.json:
        var registry = bf.game.BlockRegistry.get();
        var assets = bf.game.AssetRegistry.get();
        java.util.Map<String, String> ALIAS_MAP = java.util.Map.of(
            "basalt", "monolith_plating", "debris", "rubble", "steel", "foundry_riveted_steel",
            "pipes", "rusted_pipes", "bus", "conduit_trim", "timber", "worn_timber_beam",
            "ceramic", "spire_ceramic", "bulkhead", "cushioned_bulkhead", "copper", "oxidized_copper_plate");
        com.google.gson.Gson gson = new com.google.gson.Gson();
        java.nio.file.Path dir = java.nio.file.Path.of(
            "/home/z/my-project/blockforge/src/main/resources/structures");
        try (var walk = java.nio.file.Files.walk(dir)) {
            for (java.nio.file.Path p : walk.filter(java.nio.file.Files::isRegularFile).toList()) {
                if (!p.getFileName().toString().endsWith(".json")) continue;
                if (!p.getFileName().toString().startsWith("tree_")) continue;
                com.google.gson.JsonObject d = com.google.gson.JsonParser.parseReader(
                    java.nio.file.Files.newBufferedReader(p)).getAsJsonObject();
                System.out.println("== " + p.getFileName());
                for (com.google.gson.JsonElement m : d.getAsJsonArray("materials")) {
                    com.google.gson.JsonObject mo = m.getAsJsonObject();
                    String alias = mo.has("alias") ? mo.get("alias").getAsString() : "";
                    String tex = mo.has("texture") ? mo.get("texture").getAsString() : "";
                    int id = 0;
                    String via = "";
                    String key = assets.blockKeyForTexture(tex);
                    if (!key.isEmpty()) id = registry.id(key);
                    if (id <= 0 && ALIAS_MAP.containsKey(alias)) {
                        key = ALIAS_MAP.get(alias); id = registry.id(key); via = "alias";
                    }
                    if (id <= 0) { key = tex; id = registry.id(tex); via = "rawtex"; }
                    var def = id > 0 ? registry.def(id) : null;
                    String extra = "";
                    if (def != null) {
                        extra = " renderType=" + def.renderType + " cutout=" + def.cutout;
                    }
                    System.out.printf("  mat %s alias=%s tex=%s -> id=%d key=%s%s%s%n",
                        mo.get("id").getAsString(), alias, tex, id, key, via.isEmpty() ? "" : " (" + via + ")", extra);
                }
            }
        }
    }
}
