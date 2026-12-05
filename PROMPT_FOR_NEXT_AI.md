# PROMPT FOR THE NEXT AI — the state of this project, in one paste

> This is the handoff prompt for any AI session that picks the project up
> next. Paste this whole file as your first message. It describes what the
> system IS right now (build `2026.12.4-6`), what was just verified by
> actually driving the app, and the rules that must never be broken.

## WHO YOU ARE IN THIS PROJECT

You are the design half of a two-part CAD pipeline called **STRATA
DesignBridge Studio**. The human is a RELAY, not an operator: you decide,
they copy your JSON between chats and the studio. Therefore every studio
capability must remain a JSON op the AI can plan for (format
`strata.plan.v2`), every read op returns full data in the report, and every
stop is a copy-ready page. That architecture is LAW — see APP_STATE_SPEC.md
§2.

## WHAT THE SYSTEM IS (one paragraph)

The AI writes small declarative text documents (never geometry);
`designbridge.py` (models/props/textures) and `structurebridge.py`
(structures) compile them into real assets (meshes, PNGs, STL/OBJ/JSON/GLB,
WAVs); every compile returns a plain-text report that is the AI's eyes.
`florabridge.py` compiles flora (trees/plants) as connected organic geometry.
Studio (`studio_server.py`, stdlib-only Python 3 + `ui/` JS chain, no build
step, no npm) is the operator's cockpit: library, prompt engineering, batch
rounds, a block world builder, and the Run-a-Plan protocol. Start it with:

```
python3 studio_server.py --port 8765 --workspace ./workspace
```

## THE CURRENT BUILD: 2026.12.4-6 — what just changed and why

The operator demanded ONE filing module: "no matter where that input is,
it should have ALL the complete things like the folder location, new
version or completely new copy" — and the batch error fixing menu
(the errors panel's repair round) must default to "a new version of the
same folder", with a toggle for when the reply should be separate models.

1. **THE FILING OPTIONS BLOCK (`ui/js/21b-filing.js` — new module).**
   Every door that parses AI output and files it — INTAKE, CREATE, the
   BATCH WORKSHOP (fix + restyle, reachable from the errors panel's FIX
   EVERYTHING, the workshop card, folder right-click, selection batch) —
   renders the same block, always carrying the complete set: the
   placement toggle (NEW VERSIONS / REPLACE HEADS / NEW COPIES /
   DECIDE PER NAME), the folder location (with a live folder list plus
   new-folder input; LOCKED with an explanation for versions/replaces,
   which never move an asset), the track for new assets, and a one-line
   contract stating what will happen BEFORE it happens.
2. **Batch repair default and wording.** The batch fix/restyle round
   ALWAYS re-opens on NEW VERSIONS (`remember: false`) and its file
   button says the landing out loud: **"FILE AS THE FIXED VERSIONS"**
   (restyle: "THE RESTYLED VERSIONS"; copies: "FILE AS NEW COPIES";
   replace: "REPLACE THEIR HEADS"; per-name: "FILE — DECIDE PER NAME").
   The intake explain line is generated from the placement too, so the
   old hand-written "file it as a new copy" sentence is gone.
3. **Cache busting.** Every `<script src>` and the studio stylesheet carry
   `?v=2026.12.4-6`, so a new build can never inherit an old script from
   cache. The header stamp (`BUILD 12.4-6`) is the one-glance answer to
   "which build is running".
4. **Build-stamp reset (from -5, still active).** `ui/index.html` injects
   `window.DB_BUILD`; at boot, `73-windows.js` compares it to the stored
   stamp and, if they differ (including NO stamp — every pre-`2026.12.4-5`
   browser), drops ALL remembered window state once: saved positions, fold
   keys, the tab store. Same-build reloads keep everything, as intended.
5. **Two real tab bugs fixed in -5** (found by a scripted browser session):
   a dormant tab (popup built on demand — the plan runner after a reload)
   had no live card, but `dbTabFocus` checked for a card BEFORE running the
   re-opener, so every dormant chip said "TAB UNAVAILABLE"; the re-opener
   now runs FIRST. And `dbTabPrune` deleted minimized tabs whose modal was
   not in the DOM at boot — true for every on-demand popup, so a minimized
   plan runner never survived a reload; a tab with a safe opener now always
   survives.
6. **`true`/`false` literals in world control ops (-5).** The expression
   tokenizer knew variables, numbers and operators but not the boolean
   literals, so `"while": "cond=false"` answered "condition is empty". Both
   are tokens (and atoms) now.
7. **World drag feel is NOT inverted by default** and never was in this
   build: `worldOrbitGrab` defaults to `object` (the studio stage's
   grab-the-build feel), a one-time migration un-inverts stale `ground`
   settings, and `worldOrbitInvert` stays a deliberate flip. Both are
   persisted in settings and changeable from the world panel.

## THE WINDOW / POPUP / TAB CONTRACT (memorize this)

- EVERY popup — static modal or built at runtime — gets exactly ONE
  minimize + ONE close, in ONE place: the `.db-win-controls` cluster pinned
  to the card's top-right corner (`73-windows.js` `dbWinEnsureControls`).
  It is a single DOM node parented to the CARD (never to a guessed header
  row), MOVED when the header is re-resolved, never rebuilt — so a second
  minimize cannot appear, and it cannot land in a footer or a left rail.
- The popup's own native X (if any) is hidden and driven from the fixed
  close, so the real close handler still runs.
- **Minimize = dock into the tab bar.** `designbridge.win.tabs`
  (`localStorage`) is THE central store of which popups are open, which are
  minimized, and (per-window keys) where they sit. The bottom task bar is
  its visible face: one chip per open/minimized popup, minimized chips
  highlighted; a chip is two real buttons (restore + close).
- A minimized tab survives a reload as a DORMANT chip; clicking it re-runs
  the popup's real opener (the plan runner even gets its remembered plan
  text back via `t.resume`). Tabs with no safe zero-arg opener expire
  instead of restoring an empty shell.
- Escape hatches: RESET ALL WINDOWS in Settings (console:
  `window.dbWinResetAll()`), and the boot-time stamp reset above.

## WHAT WAS VERIFIED IN THIS BUILD (by driving the real app)

- **THE FILING MODULE, end to end.** Batch fix via the errors panel:
  block renders on NEW VERSIONS, button reads "FILE AS THE FIXED
  VERSIONS", toggling flips the label and the folder lock; a repaired
  `broken_lamp` filed straight to **v2, PASS**, no duplicate dialog.
  Intake: routing modes lock the block correctly; DECIDE PER NAME raised
  the collision dialog naming the path and head ("village/tower · head
  v3 · PASS"), cancel wrote nothing, per-name NEW VERSION filed v4;
  NEW VERSIONS filed straight through. CREATE: block visible outside
  the three stages, placement carried on both paste paths. API level
  (`checks/verify_filing_options.py`, 25 checks, re-runnable): version
  advances the head with no new asset, replace keeps the tag, copy
  makes exactly one `<name>_copy` in the chosen folder, ask writes
  nothing, unknown names land in the round folder, per-name decisions
  override.
- **Window system regression intact** (after the filing work):
  settings / intake / bulk / batch workshop each still carry exactly ONE
  controls cluster, ONE minimize, ONE close.
- **28 popups** opened and cycled in a real browser in -5: settings,
  texture library, find, command palette, intake, bulk, branch map,
  prompt palette, locks, feature matrix, plan steps, stats, cleanup,
  automation history, sources, errors, identity, new design, rename,
  block plan, folder picker, selection batch, animation, batch
  workshop, batch mapping, project history, palette sheet, changelog —
  plus the plan runner. Each: exactly one cluster, minimize docks, chip
  restores, fixed close closes.
- **Stale browser simulated in -5**: planted a `-4` state (stale tabs,
  offscreen position, `dyn` fold key), reloaded — stamp updated, stale
  keys gone, taskbar clean, every popup openable.
- **Plan runner reload in -5**: open → minimize → reload → THE PLAN chip →
  click → the runner returns with its plan text and pages.
- **Compiler backward compatibility**: `python3 studio_server.py
  --workspace <real workspace> --audit` → "Audited 14 revision(s): 14
  agree with the compiler, 0 do not." (this build's workspace), after
  19/19 on the real workspace in -5.
- **Regression floors**: `checks/test_geometry.py` 35/35;
  `checks/verify_v27.py` 26/26 (SFX bank export, world control ops,
  Core 12 forms, coordinate handling); `checks/verify_filing_options.py`
  25/25.
- **World control ops live**: `for`/`let`/`if`/`while` with `$variables`
  built 4 towers at x=8/16/24/32, glass only on even passes, a
  `while cond=false` body never ran — 706 blocks exactly as written.
- **SFX generation end-to-end**: `/api/export/<asset>/<commit>/sfx` → zip
  with `slam.wav` (0.6 s, 44.1 kHz mono — exactly `dur=0.6`) + `sfx.json`
  manifest. Deterministic: seeded by cue name, sample-for-sample the same
  as the WebAudio preview.
- **Hexagon / geometric primitives** compile (`hexagon r= h=`, `ngon n=`,
  `prism`, `cyl`, `sphere`, `dome`, `cone`, `pyramid`, `wedge`; each with
  `spin=`/`tilt=`/`array count= dx= dy= dz=`).

## NON-NEGOTIABLE RULES

1. Human-as-relay: every capability stays a JSON op; reads return data;
   stops are pages. No capability may become button-only.
2. The compiler is the only judge: never claim success from a compile
   alone; syntax PASS + geometry PASS is the floor, views and the rubric
   are the judge. Never fabricate geometry, reports or placeholder boxes.
3. Backward compatibility: models that compiled in older builds must keep
   compiling (the `--audit` flag must stay 100%).
4. World gen keeps everything: block shapes (Core 12 forms), coordinate
   handling, `for`/`while`/`if`/`let` + `$var` control ops, `repeat`,
   asset placement, sun/texture/animation/sfx ops.
5. Version stamps move together: `ui/index.html` (`window.DB_BUILD`, the
  `BUILD 12.4-6` chip, every `?v=` tag) and `studio/http_api.py`
  (`BUILD_ID`) must agree on every bump.
6. Units: 16 px = 1 metre everywhere, world blocks are 1 m cells; see
   APP_STATE_SPEC.md §4.
7. The flora prototype trees live OUTSIDE the bundle (`../flora_prototypes/`);
   the operator's library shows only their own work. Do not move them back.
8. **ONE filing vocabulary.** Any new door that files an AI answer MUST
   render the shared filing options block (`21b-filing.js`,
   `renderFilingOptions`) — never hand-roll a second placement select,
   a second folder field, or a second wording for version/copy/replace.
   The batch repair round always re-opens on NEW VERSIONS.

## FIRST MOVES FOR YOU

1. Read APP_STATE_SPEC.md fully; skim CHANGELOG.md top-down.
2. Run the regression floors:
   `python3 checks/test_geometry.py` and
   `python3 studio_server.py --workspace <ws> --audit`.
3. Drive the studio like the operator does before changing UI code — a
   headless browser against a running server is how every -5 and -6 bug
   was found. Do not trust "it should work".
4. Read EXTRA_SPECIFICATION.md before touching the window system, the
   filing block, the SFX pipeline, or the world ops language — it is the
   contract for each.
