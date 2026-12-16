package bf.debug;

import bf.game.ArmorRegistry;
import bf.game.PlayerInventory;
import bf.gfx.Settings;
import bf.gfx.SettingsRegistry;
import bf.item.Equipment;
import java.util.List;

/**
 * STRATA-1.0.1 round checks: the UI-RECOVERY battery. Headless-only.
 *
 * Covers exactly what the operator demanded this round:
 *  - graphics QUALITY TIERS are real rows with real flat-key consumers and
 *    the r13.1 -> r13.2 migration derives them from legacy booleans;
 *  - LOW/MEDIUM/HIGH/ULTRA presets stage coherently and CUSTOM detection
 *    tells the truth (the "why is it only applied for one setting" defect);
 *  - FOV is a real registry row with the same persistence key GameSettings
 *    has always used, and the graph of consumers stays intact;
 *  - the armor-picker equip path verifies ownership, consumes, swaps back;
 *  - the EQUIPMENT SAVE ROUND TRIP (worn pieces never lived in inv_N and
 *    were silently lost on every restart before this round);
 *  - BootProbe's new LWJGL version-consistency gate parses real jar names.
 */
public final class R17Checks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   public static void uiRecoveryChecks() {
      // ---- 1. the r13.2 tier schema + consumer wiring -----------------------
      try {
        SettingsRegistry.registerAll();
        // registry tier rows -> flat keys
        check("r17: shadowQuality row persists shadowQualityIdx",
            "shadowQualityIdx".equals(SettingsRegistry.byId("graphics.shadowQuality").persistenceKey));
        check("r17: shadow tier options OFF/LOW/HIGH/ULTRA",
            SettingsRegistry.byId("graphics.shadowQuality").options.equals(List.of(Settings.SHADOW_QUALITY)));
        check("r17: shadow tier sizes map 0/1024/2048/4096",
            Settings.SHADOW_SIZE[0] == 0 && Settings.SHADOW_SIZE[1] == 1024
                && Settings.SHADOW_SIZE[2] == 2048 && Settings.SHADOW_SIZE[3] == 4096);
        check("r17: voxelGiQuality row persists giQualityIdx (rtx.gi 0/1/2)",
            "giQualityIdx".equals(SettingsRegistry.byId("graphics.voxelGiQuality").persistenceKey));
        check("r17: bloomQuality row persists bloomQualityIdx (bloom/bloomHigh)",
            "bloomQualityIdx".equals(SettingsRegistry.byId("graphics.bloomQuality").persistenceKey));
        check("r17: bloomIntensity + sharpenStrength rows exist (0-200%)",
            "bloomIntensity".equals(SettingsRegistry.byId("graphics.bloomIntensity").persistenceKey)
                && "sharpenStrength".equals(SettingsRegistry.byId("graphics.sharpenStrength").persistenceKey)
                && ((Double) SettingsRegistry.byId("graphics.bloomIntensity").max) == 200.0);
        check("r17: camera.fov 55..110 persists through the legacy 'fov' key",
            "fov".equals(SettingsRegistry.byId("camera.fov").persistenceKey)
                && ((Double) SettingsRegistry.byId("camera.fov").min) == 55.0
                && ((Double) SettingsRegistry.byId("camera.fov").max) == 110.0);
      } catch (Throwable t) {
        check("r17 registry tier wiring threw: " + t, false);
      }

      // ---- 2. the r13.1 -> r13.2 one-time migration --------------------------
      try {
        // simulate an OLD settings state: booleans only, no tier keys.
        // (The singleton loaded a NEW file at boot - resetTiersForTest forgets
        // the tier keys so the migration replays exactly like an old install.)
        Settings s = Settings.get();
        s.setBool("shadows", false);
        s.setBool("rtgi", true);
        s.setBool("bloom", true);
        s.setBool("bloomHigh", true);
        s.resetTiersForTest();
        s.migrateTiersForTest();
        check("r17: migration maps shadows=false -> shadowQuality OFF",
            s.shadowTier() == 0);
        // the persisted preset decides STANDARD vs HIGH for the old rtgi bool
        boolean ultraPreset = "ultra".equals(s.presetName);
        check("r17: migration maps rtgi=true -> gi "
            + (ultraPreset ? "HIGH (ultra preset)" : "STANDARD (non-ultra preset)"),
            ultraPreset ? s.giTier() == 2 : s.giTier() == 1);
        check("r17: migration maps bloom+bloomHigh -> bloom HIGH",
            s.bloomTier() == 2);
        // deterministic branch check: preset explicitly ultra
        s.applyPreset("ultra");
        s.setBool("rtgi", true);
        s.resetTiersForTest();
        s.migrateTiersForTest();
        check("r17: migration maps rtgi=true + ultra preset -> gi HIGH",
            s.giTier() == 2);
        // restore a coherent state for later groups
        s.setNum("shadowQualityIdx", 2.0);
        s.setNum("giQualityIdx", 0.0);
        s.setNum("bloomQualityIdx", 1.0);
      } catch (Throwable t) {
        check("r17 migration threw: " + t, false);
      }

      // ---- 3. presets stage coherently + CUSTOM tells the truth --------------
      try {
        Settings s = Settings.get();
        SettingsRegistry.resetForTest();
        SettingsRegistry.registerAll();
        // ULTRA preset -> flat table + registry staged rows must agree
        SettingsRegistry.stagePreset("ultra");
        check("r17: stagePreset(ultra) stages shadowQuality ULTRA",
            "ULTRA".equals(String.valueOf(SettingsRegistry.byId("graphics.shadowQuality").pending)));
        check("r17: stagePreset(ultra) stages voxelGiQuality HIGH",
            "HIGH".equals(String.valueOf(SettingsRegistry.byId("graphics.voxelGiQuality").pending)));
        check("r17: stagePreset(ultra) stages bloomQuality HIGH + pom on",
            "HIGH".equals(String.valueOf(SettingsRegistry.byId("graphics.bloomQuality").pending))
                && Boolean.TRUE.equals(SettingsRegistry.byId("graphics.pom").pending));
        check("r17: staged preset detects back to ultra (no lie)",
            "ultra".equals(SettingsRegistry.detectStagedPreset()));
        // one hand edit -> CUSTOM
        SettingsRegistry.stage("graphics.ssr", Boolean.FALSE);
        check("r17: one hand edit flips detection to CUSTOM",
            "custom".equals(SettingsRegistry.detectStagedPreset()));
        // and the flat state agrees after apply
        SettingsRegistry.apply();
        check("r17: apply() persists the CUSTOM mix (ssr off, tiers kept)",
            !s.bool("ssr") && s.shadowTier() == 3 && s.giTier() == 2 && s.bloomTier() == 2);
        // hand the state back to a clean preset for later groups
        SettingsRegistry.stagePreset("high");
        SettingsRegistry.apply();
        check("r17: back to HIGH preset detection after restage",
            "high".equals(SettingsRegistry.detectStagedPreset()));
      } catch (Throwable t) {
        check("r17 preset/custom battery threw: " + t, false);
      }

      // ---- 4. the armor-picker equip contract (no UI needed) -----------------
      try {
        Equipment eq = new Equipment();
        PlayerInventory pack = new PlayerInventory();
        ArmorRegistry.Piece anyChest = null;
        ArmorRegistry.Piece otherChest = null;
        ArmorRegistry.Piece anyHead = null;
        for (int id = 1000; id < 4000; id++) {
           ArmorRegistry.Piece p = ArmorRegistry.pieceFor(id);
           if (p == null || p.broken) continue;
           if (anyChest == null && "chest".equals(p.slot)) anyChest = p;
           else if (otherChest == null && "chest".equals(p.slot) && p != anyChest) otherChest = p;
           if (anyHead == null && "head".equals(p.slot)) anyHead = p;
        }
        check("r17: armor catalog has chest pieces (two for swap) + one head",
            anyChest != null && anyHead != null);
        if (anyChest != null && anyHead != null) {
           // ownership gate: equipping a piece the pack does NOT hold must fail
           int notOwned = eq.equipFromPack(anyChest.itemId, pack);
           check("r17: equip without ownership is refused", notOwned == 0);
           // give one chest piece + one head piece
           pack.clear();
           pack.add(anyChest.itemId, 1);
           pack.add(anyHead.itemId, 1);
           int rc = eq.equipFromPack(anyChest.itemId, pack);
           check("r17: equip consumes exactly one owned piece",
               rc == 1 && pack.countOf(anyChest.itemId) == 0 && eq.slot(Equipment.CHEST) == anyChest.itemId);
           // equip the head piece
           pack.add(anyHead.itemId, 1);
           check("r17: head equip works", eq.equipFromPack(anyHead.itemId, pack) == 1
               && eq.slot(Equipment.HEAD) == anyHead.itemId);
           // THE SWAP: chest A worn, chest B owned -> B on, A back in the pack
           if (otherChest != null) {
              pack.add(otherChest.itemId, 1);
              int swapRc = eq.equipFromPack(otherChest.itemId, pack);
              check("r17: swap consumes B, returns A to the pack",
                  swapRc == 1 && eq.slot(Equipment.CHEST) == otherChest.itemId
                      && pack.countOf(anyChest.itemId) == 1 && pack.countOf(otherChest.itemId) == 0);
           } else {
              HeadlessTest.check("r17: (single chest piece in catalog - swap branch skipped)", true);
           }
           // idempotence: already worn = honest no-op
           pack.add(eq.slot(Equipment.CHEST) > 0 ? eq.slot(Equipment.CHEST) : anyChest.itemId, 1);
           int wornNow = eq.slot(Equipment.CHEST) > 0 ? eq.slot(Equipment.CHEST) : anyChest.itemId;
           check("r17: re-equipping the worn piece is a no-op",
               eq.equipFromPack(wornNow, pack) == 1 && pack.countOf(wornNow) == 1);
           // unequip returns it to the caller
           int removed = eq.unequip(Equipment.CHEST);
           check("r17: unequip returns the piece to the caller",
               removed == wornNow && eq.slot(Equipment.CHEST) == 0);
           pack.add(removed, 1);
        }
      } catch (Throwable t) {
        check("r17 picker equip battery threw: " + t, false);
      }

      // ---- 5. the EQUIPMENT SAVE ROUND TRIP (meta encode/decode) ------------
      try {
        // the exact codec capturePlayerMeta writes + readEquipment parses
        Equipment eq = new Equipment();
        ArmorRegistry.Piece head = null;
        for (int id = 1000; id < 4000 && head == null; id++) {
           ArmorRegistry.Piece p = ArmorRegistry.pieceFor(id);
           if (p != null && !p.broken && "head".equals(p.slot)) head = p;
        }
        if (head != null) {
           eq.equip(head.itemId);
        }
        int[] decoded = Equipment.decode(eq.encoded());
        boolean roundTrip = decoded != null && decoded.length == 4;
        if (head != null && decoded != null) {
           roundTrip &= decoded[Equipment.HEAD] == head.itemId
              && decoded[Equipment.CHEST] == 0 && decoded[Equipment.LEGS] == 0 && decoded[Equipment.FEET] == 0;
        }
        check("r17: equipment meta encodes/decodes slot-exact (head only)", roundTrip);
        check("r17: empty rig encodes all zeros",
            "0,0,0,0".equals(new Equipment().encoded()));
        check("r17: garbage decode is refused (null)",
            Equipment.decode("x,y,z") == null && Equipment.decode("") == null
                && Equipment.decode(null) == null);
      } catch (Throwable t) {
        check("r17 equipment round trip threw: " + t, false);
      }

      // ---- 6. BootProbe LWJGL jar-name parsing -------------------------------
      try {
        check("r17: LWJGL jar parser takes lwjgl-3.3.3.jar",
            BootProbe.parseLwjglJar("lwjgl-3.3.3.jar") != null
                && BootProbe.parseLwjglJar("lwjgl-3.3.3.jar")[1].equals("3.3.3"));
        check("r17: LWJGL jar parser takes binding + natives names",
            BootProbe.parseLwjglJar("lwjgl-opengl-3.3.3-natives-linux.jar") != null
                && BootProbe.parseLwjglJar("lwjgl-glfw-3.3.3-natives-linux.jar")[1].equals("3.3.3"));
        check("r17: LWJGL jar parser rejects unrelated jars",
            BootProbe.parseLwjglJar("gson-2.10.1.jar") == null);
        check("r17: version compare 3.10 > 3.9",
            BootProbe.versionKey("3.10") > BootProbe.versionKey("3.9"));
      } catch (Throwable t) {
        check("r17 lwjgl parser threw: " + t, false);
      }
    }
}
