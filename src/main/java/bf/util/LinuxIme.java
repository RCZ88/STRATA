package bf.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * R18 W1 — the Linux twin of WinIme. Windows detaches the IME from the
 * HWND (imm32 ImmAssociateContext) so OS hotkeys like Ctrl+Space stop
 * firing during play; Fedora/GNOME has no per-window detach, and its
 * input-source switcher listens on two compositor-side bindings:
 *
 *   org.gnome.desktop.wm.keybindings  switch-input-source(-backward)
 *   org.freedesktop.ibus.general.hotkey  triggers        (IBus: Control+space)
 *
 * Fedora ships Ctrl+Space as a live switch-input-source/ibus trigger by
 * default (verified: Arch IBus wiki documents the triggers schema; Fedora
 * discussion threads confirm the GNOME binding; GNOME only resolves
 * Control+Space there once a second input source is configured). The
 * game's canon scheme holds LEFT CTRL (sprint) + SPACE (jump) constantly,
 * so the OS would hijack those chords mid-fight. THE GUARD:
 *
 *   1. SNAPSHOT the three bindings (only on Linux, only through gsettings).
 *   2. STRIP the entries that are exactly Ctrl+Space (Primary+space in GTK
 *      markup counts). Super+Space and every other binding are preserved,
 *      so input switching stays available — just not on Ctrl+Space while
 *      the game runs.
 *   3. RESTORE the exact originals on JVM shutdown (hook) — and self-heal
 *      after a hard kill (SIGKILL/power loss): the next boot finds the
 *      restore file, sees its owner is dead, and puts the values back
 *      before re-arming.
 *
 * HONESTY CONTRACT: nothing here ever throws into the game; a missing
 * gsettings (plain X11/KDE) degrades to a UI notice + the exact manual
 * one-liner. A second live game instance never double-strips and never
 * restores another instance's snapshot (pid ownership in the file).
 *
 * TEST SEAM: applyGuard()/forceRestore() accept a fake gsettings command
 * and an explicit restore file so the battery proves snapshot/strip/
 * restore/idempotency without a desktop (R18Checks).
 */
public final class LinuxIme {
   /** schema | key pairs that can carry the Ctrl+Space hijack */
   private static final String[][] GUARD_KEYS = {
      {"org.gnome.desktop.wm.keybindings", "switch-input-source"},
      {"org.gnome.desktop.wm.keybindings", "switch-input-source-backward"},
      {"org.freedesktop.ibus.general.hotkey", "triggers"},
   };
   private static final Path DEFAULT_RESTORE = Path.of("ime_guard_restore.json");
   private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

   // statuses (UI-facing)
   public static final int OFF = 0;      // not linux
   public static final int ACTIVE = 1;   // stripped; restore hook armed
   public static final int CLEAN = 2;    // nothing carried ctrl+space
   public static final int MISSING = 3;  // gsettings absent (manual notice)
   public static final int FAILED = 4;   // gsettings present but errored
   public static final int HELD = 5;      // another live instance holds the guard

   private static int lastStatus = OFF;
   private static boolean tried;

   private LinuxIme() {
   }

   /** boot entry (Main, right after WinIme.detach). Idempotent, never throws. */
   public static void guard(long window) {
      try {
         if (tried) {
            return;
         }
         tried = true;
         String os = System.getProperty("os.name", "").toLowerCase();
         if (!os.contains("linux")) {
            System.out.println("[ime-linux] not a Linux session - guard off (os=" + os + ")");
            return;
         }
         String cmd = System.getProperty("strata.ime.gsettings", "gsettings");
         lastStatus = applyGuard(cmd, DEFAULT_RESTORE, ProcessHandle.current().pid(),
            pid -> pid > 0 && ProcessHandle.of(pid).isPresent(), true);
      } catch (Throwable t) {
         // absolute never-throw: a desktop quirk must never kill the game
         lastStatus = FAILED;
         System.out.println("[ime-linux] guard skipped: " + t.getClass().getSimpleName()
            + (t.getMessage() != null ? " (" + t.getMessage() + ")" : ""));
      }
   }

   /** pid liveness probe (injectable for the battery; real callers use ProcessHandle). */
   public interface PidLiveness {
      boolean isAlive(long pid);
   }

   /**
    * THE testable core. Returns the status. livenessCheck may be null
    * (assumes any foreign snapshot owner is dead).
    */
   public static int applyGuard(String gsettingsCmd, Path restoreFile, long myPid,
                                PidLiveness livenessCheck, boolean registerShutdownHook) {
      List<String[]> toStrip = new ArrayList<>();
      boolean anySchemaPresent = false;
      Map<String, String> snapshot = new LinkedHashMap<>();

      // 0) self-heal / ownership check for an existing snapshot
      if (Files.exists(restoreFile)) {
         try {
            JsonObject f = JsonParser.parseReader(Files.newBufferedReader(restoreFile)).getAsJsonObject();
            long ownerPid = f.has("pid") ? f.get("pid").getAsLong() : -1L;
            boolean ownerAlive = livenessCheck != null && ownerPid > 0 && livenessCheck.isAlive(ownerPid);
            if (ownerAlive && ownerPid != myPid) {
               return HELD;
            }
            // dead owner (or ours after a hard kill): put the values back
            forceRestore(gsettingsCmd, restoreFile);
         } catch (Exception e) {
            System.out.println("[ime-linux] orphan snapshot unreadable (" + e.getClass().getSimpleName() + ") - removing");
            try {
               Files.deleteIfExists(restoreFile);
            } catch (Exception e2) {
            }
         }
      }

      // 1) snapshot + find ctrl+space entries
      for (String[] sk : GUARD_KEYS) {
         Res r = gsettings(gsettingsCmd, "get", sk[0], sk[1]);
         if (r.exit != 0) {
            continue; // schema/key absent on this desktop (normal)
         }
         anySchemaPresent = true;
         List<String> keep = new ArrayList<>();
         boolean hadCtrlSpace = false;
         Matcher m = QUOTED.matcher(r.out);
         while (m.find()) {
            String entry = m.group(1);
            if (isPlainCtrlSpace(entry)) {
               hadCtrlSpace = true;
            } else {
               keep.add(entry);
            }
         }
         if (hadCtrlSpace) {
            snapshot.put(sk[0] + "|" + sk[1], r.out.trim());
            toStrip.add(new String[]{sk[0], sk[1], gvariantArray(keep)});
         }
      }

      if (!anySchemaPresent) {
         String desk = System.getenv().getOrDefault("XDG_CURRENT_DESKTOP", "");
         System.out.println("[ime-linux] no gsettings schemas on this desktop (XDG_CURRENT_DESKTOP=" + desk + ")");
         if (desk.toUpperCase().contains("KDE")) {
            System.out.println("[ime-linux] KDE one-liner: kwriteconfig6 --file kglobalshortcutsrc --group ibus --key Trigger \"\"");
            System.out.println("[ime-linux] (or System Settings > Shortcuts > Input Method: clear the Ctrl+Space trigger)");
         }
         return MISSING;
      }

      // 2) strip + write the snapshot
      if (toStrip.isEmpty()) {
         return CLEAN;
      }
      try {
         for (String[] s : toStrip) {
            Res set = gsettings(gsettingsCmd, "set", s[0], s[1], s[2]);
            if (set.exit != 0) {
               System.out.println("[ime-linux] gsettings set FAILED " + s[0] + " " + s[1] + ": " + set.err.trim());
               return FAILED;
            }
            System.out.println("[ime-linux] guarded " + s[0] + " " + s[1] + ": removed Ctrl+Space -> " + s[2]);
         }
         JsonObject f = new JsonObject();
         f.addProperty("pid", myPid);
         JsonArray held = new JsonArray();
         for (Map.Entry<String, String> e : snapshot.entrySet()) {
            String[] sk = e.getKey().split("\\|");
            JsonObject rec = new JsonObject();
            rec.addProperty("schema", sk[0]);
            rec.addProperty("key", sk[1]);
            rec.addProperty("value", e.getValue());
            held.add(rec);
         }
         f.add("held", held);
         Files.writeString(restoreFile, f.toString(), StandardCharsets.UTF_8);
      } catch (Exception e) {
         System.out.println("[ime-linux] snapshot write failed: " + e);
         return FAILED;
      }

      if (registerShutdownHook) {
         try {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
               try {
                  forceRestore("gsettings", restoreFile);
               } catch (Throwable t) {
                  System.out.println("[ime-linux] restore-on-exit failed (next boot will self-heal): " + t.getClass().getSimpleName());
               }
            }, "strata-ime-guard-restore"));
         } catch (Throwable ignored) {
         }
      }
      return ACTIVE;
   }

   /** restore a snapshot file (self-heal + shutdown hook + UI action). Never throws. */
   public static boolean forceRestore(String gsettingsCmd, Path restoreFile) {
      try {
         if (!Files.exists(restoreFile)) {
            return false;
         }
         JsonObject f = JsonParser.parseReader(Files.newBufferedReader(restoreFile)).getAsJsonObject();
         if (!f.has("held")) {
            Files.deleteIfExists(restoreFile);
            return false;
         }
         JsonArray held = f.getAsJsonArray("held");
         for (int i = 0; i < held.size(); i++) {
            JsonObject rec = held.get(i).getAsJsonObject();
            Res r = gsettings(gsettingsCmd, "set",
               rec.get("schema").getAsString(), rec.get("key").getAsString(), rec.get("value").getAsString());
            if (r.exit == 0) {
               System.out.println("[ime-linux] restored " + rec.get("schema").getAsString()
                  + " " + rec.get("key").getAsString() + " = " + rec.get("value").getAsString());
            } else {
               System.out.println("[ime-linux] could not restore " + rec.get("schema").getAsString()
                  + " " + rec.get("key").getAsString() + ": " + r.err.trim());
            }
         }
         Files.deleteIfExists(restoreFile);
         return true;
      } catch (Exception e) {
         System.out.println("[ime-linux] restore failed: " + e.getClass().getSimpleName());
         return false;
      }
   }

   /** UI action: re-run the guard on demand (CONTROLS screen button). */
   public static boolean uiFixNow() {
      if (!System.getProperty("os.name", "").toLowerCase().contains("linux")) {
         return false;
      }
      tried = false;
      guard(0L);
      return lastStatus == ACTIVE || lastStatus == CLEAN;
   }

   public static int status() {
      return lastStatus;
   }

   public static String statusLine() {
      return describe(lastStatus);
   }

   private static String describe(int st) {
      return switch (st) {
         case ACTIVE -> "OS HOTKEY GUARD ACTIVE - Ctrl+Space stripped from the desktop input switcher (restores on exit)";
         case CLEAN -> "OS HOTKEY GUARD CLEAN - no desktop binding carries Ctrl+Space";
         case HELD -> "OS HOTKEY GUARD HELD BY ANOTHER RUNNING GAME INSTANCE";
         case MISSING -> "OS HOTKEY GUARD N/A - no gsettings on this desktop (see console one-liner)";
         case FAILED -> "OS HOTKEY GUARD FAILED - gsettings present but rejected the change (see console)";
         default -> "OS HOTKEY GUARD OFF";
      };
   }

   /** '<Control>space' / '<Primary>space' / 'Control+space' == exactly Ctrl+Space */
   public static boolean isPlainCtrlSpace(String token) {
      String n = token.replace("<", "").replace(">", "").replace(" ", "").replace("+", "").toLowerCase();
      return n.equals("controlspace") || n.equals("primaryspace");
   }

   /** rebuild a GVariant string-array literal; empty -> @as [] */
   public static String gvariantArray(List<String> entries) {
      if (entries.isEmpty()) {
         return "@as []";
      }
      StringBuilder sb = new StringBuilder("[");
      for (int i = 0; i < entries.size(); i++) {
         if (i > 0) {
            sb.append(", ");
         }
         sb.append('\'').append(entries.get(i)).append('\'');
      }
      return sb.append(']').toString();
   }

   private static Res gsettings(String cmd, String op, String schema, String key, String... extra) {
      List<String> argv = new ArrayList<>();
      argv.add(cmd);
      argv.add(op);
      argv.add(schema);
      argv.add(key);
      for (String e : extra) {
         argv.add(e);
      }
      try {
         ProcessBuilder pb = new ProcessBuilder(argv);
         pb.redirectErrorStream(false);
         Process p = pb.start();
         StringBuilder out = new StringBuilder();
         StringBuilder err = new StringBuilder();
         try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
               out.append(line).append('\n');
            }
         }
         try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
               err.append(line).append('\n');
            }
         }
         if (!p.waitFor(8, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            return new Res(-1, "", "timeout");
         }
         return new Res(p.exitValue(), out.toString(), err.toString());
      } catch (Exception e) {
         return new Res(-1, "", String.valueOf(e));
      }
   }

   private static final class Res {
      final int exit;
      final String out;
      final String err;

      Res(int exit, String out, String err) {
         this.exit = exit;
         this.out = out;
         this.err = err;
      }
   }
}
