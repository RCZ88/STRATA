import bf.game.*;
import java.nio.file.*;
import java.util.*;
import java.io.*;

var reg = ItemRegistry.get();
var wmks = WeaponMk.all();
var eggs = EggRegistry.eggKeys();
var armorPieces = ArmorRegistry.all();

int found = 0;
List<String> indexed = new ArrayList<>();
for (int id = 0; id < 60000; id++) {
    var def = reg.def(id);
    if (def == null) continue;
    String key = def.key == null ? "" : def.key;
    if (key.isEmpty()) continue;
    try (var in = Class.forName("bf.gfx.ItemIcons").getResourceAsStream("/rmlui_prod/tex/items/" + key + ".png")) {
        if (in != null) { found++; indexed.add(id + "\t" + key); }
    } catch (Throwable t) { indexed.add(id + "\tERR"); }
}
try (var w = Files.newBufferedWriter(Path.of("/tmp/e_indexed.tsv"))) { for (String s : indexed) w.write(s + "\n"); }
System.out.println("E_INDEXED_COUNT=" + found);

var dlines = new ArrayList<String>();
for (int id = 0; id < 60000; id++) { var d = reg.def(id); if (d != null) dlines.add(id + "\t" + d.key); }
try (var w = Files.newBufferedWriter(Path.of("/tmp/e_defs.tsv"))) { for (String s : dlines) w.write(s + "\n"); }
System.out.println("E_DEFS_COUNT=" + dlines.size());

var rlines = new ArrayList<String>();
for (String line : Files.readAllLines(Path.of("/tmp/e_keys.txt"))) {
    line = line.trim();
    if (line.isEmpty()) continue;
    String[] f = line.split("\t");
    String cat = f[0]; String key = f[1];
    int id = 0;
    try { id = reg.resolve(key); } catch (Throwable t) { id = -1; }
    int bid = -1;
    try { bid = Blocks.idOf(key); } catch (Throwable t) { bid = -1; }
    var d = id > 0 ? reg.def(id) : null;
    boolean inDefs = d != null;
    String defKey = inDefs ? d.key : "";
    rlines.add(cat + "\t" + key + "\t" + id + "\t" + bid + "\t" + inDefs + "\t" + defKey);
}
try (var w = Files.newBufferedWriter(Path.of("/tmp/e_resolve.tsv"))) { for (String s : rlines) w.write(s + "\n"); }
System.out.println("E_RESOLVE_ROWS=" + rlines.size());

var wlines = new ArrayList<String>();
for (var wm : wmks) wlines.add("weapon\t" + wm.key);
for (String e : eggs) wlines.add("egg\t" + e);
try (var w = Files.newBufferedWriter(Path.of("/tmp/e_wpn_eggs.tsv"))) { for (String s : wlines) w.write(s + "\n"); }
System.out.println("E_WPN=" + wmks.size() + " E_EGGS=" + eggs.size());
System.out.println("E_BLOCKS_COUNT=" + Blocks.COUNT);
/exit
