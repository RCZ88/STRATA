================================================================================
STRATA - R35 RELEASE - THE MAIN CHARACTER SYSTEM
================================================================================

WHAT IS NEW IN R35
------------------
- The delivered DesignBridge native bundle is IN: VEIN WALKER (200 cubes,
  13 bones - furnace core, boiler pack, lance arm, drill claw) and
  RUNEBLADE VANGUARD (40 cubes, 7 bones, integral runeblade arm) are
  playable third-person bodies, side by side with the authored VANGUARD
  SHELL and the legacy CHARTER LINEMAN.
- OPERATIVE SELECT screen: main menu -> OPERATIVE SELECT, or ESC ->
  OPERATIVE RIG. Four registry cards with live stats, click to select,
  DEPLOY to return. The selection persists (settings.json).
- Debug toggle: press C in the field to cycle
  VANGUARD -> VEIN WALKER -> RUNEBLADE -> LINEMAN -> VANGUARD.
- The vanguard player body now renders its delivered 5-slot material
  palette (shell / mech / core / plate / brass tiles).
- Full combat animation + SFX + VFX grammar retargeted onto the new rigs
  (27 clips, sockets, the 14-recipe fx bank, the WO2 sfx bank).
- Gate: HeadlessTest 2568 passed, 0 failed (evidence log ships in the
  docs ZIP).

REQUIREMENTS
------------
- Java 21 or newer (Adoptium Temurin recommended: https://adoptium.net)

INSTALL
-------
1. Unzip this archive. It already contains compiled classes AND source;
   no build step is required for first play.
2. Windows:  double-click PLAY_WINDOWS.bat
   Linux/mac: run  ./play-linux-mac.sh
   or run manually:
     java -cp "build/classes:src/main/resources:lib/*" bf.Main
   (Windows manual: java -cp "build/classes;src/main/resources;lib/*" bf.Main)

The launcher self-heals both known unzip-over-install failure classes:
- mixed build/classes -> it detects and rebuilds from source
- mixed lib/ LWJGL versions -> the LIB GUARDIAN moves foreign-version jars
  to lib/stale and reloads

CONTROLS (the essentials)
-------------------------
WASD move · SPACE jump · CTRL sprint · Q dodge · B block/guard · E inventory
MOUSE1 attack · MOUSE2 use/place · F5 third-person (see the body + held rig)
C cycle the operative body (R35 debug toggle) · F3 debug overlay · ESC pause

IN-GAME UI
----------
Main menu: OPERATIVE SELECT shows the roster; the pause menu's OPERATIVE RIG
row shows the active body name. The character sheet (Q/E tab ribbon) keeps
the vitals/armor screens.

TROUBLESHOOTING
---------------
- "Java not found" -> install Java 21+, or edit the launcher to point at it.
- RTX voxels run slowly on software GL -> the game warns at boot; use a
  hardware GPU, or press F10 to cycle RTX GI off.
- A previous install's old LWJGL jars -> let the launcher's lwjglfix pass
  run once; it quarantines them into lib/stale.

This release follows the project release law: no saves/, no logs/, no
shader_cache/ ship in the ZIP. Your world saves live in saves/strata.db and
are created on first run.
================================================================================
