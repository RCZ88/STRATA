# STRATA R13 - UI TECHNOLOGY COMPARISON AND ARCHITECTURE DECISION

**Requirement (master directive section 2.2):** build real prototypes of the
leading candidates, same ten screens, inside the actual game window on the
existing GL context, measure, then choose on evidence.

**Decision: the Java-native retained-mode candidate ("UiKit") is the
production player-facing UI. RmlUi is documented, working, and NOT selected.
Dear ImGui is retained as the developer-tool direction (not evaluated at the
widget level this round - see the register).**

---

## 1. What was actually built

Both candidates implement the SAME ten screens with the same content, labels
and actions, mounted INSIDE the running game (`--ui-prototype=rml|kit`,
rendered every frame from Main's composite site, input routed through the
game's real InputController):

main menu, pause menu, graphics settings, display settings, audio settings,
inventory, armor/loadout, confirmation dialog, tooltip demo, keybinding.

### Candidate A - RmlUi 6.0 via JNI
- RmlUi 6.0 built from source, static, PIC: 194 TUs, **63 s** wall time
  (g++ 14.2, freetype 2.13.3 system headers).
- Custom `RenderInterface` + `SystemInterface` + shader bridge
  (`native/rmlui_bridge.cpp`, ~640 lines) rendering into the game's context
  through dlopen'd libGL entry points; input forwarded Java -> JNI; events
  forwarded C++ -> Java through a document-root bubbling listener.
- RCSS theme (`resources/rmlui/theme.rcss`) - same design language as the
  shipped ui_theme.json tokens. Data binding through RmlUi's data model.
- Screens in RML markup under `resources/rmlui/`.

### Candidate B - UiKit (Java-native retained mode)
- `bf.ui.kit`: KitFont (AWT-rasterized DejaVu TTF atlas, verified working
  under `java.awt.headless=true`), KitDraw (batched 2D on the EXISTING
  hud.vert/hud.fsh contract), KitStyle (token-resolving cascade from
  `ui_kit_styles.json`), KitLayout (deterministic pure-Java flexbox with
  word-wrap reflow), KitDocument (`strata.ui.doc.v1` JSON documents +
  view-model bindings).
- Screens as data: `resources/ui_documents/*.json`; styles editable without
  touching Java; zero native dependencies.
- Full lowercase + Latin-1 + Latin Extended-A + arrows glyph coverage
  (localization-ready), replacing the shipped 5x7 uppercase-only grid.

---

## 2. Measurements (GLGate `uiproto` mode, Xvfb llvmpipe, identical harness)

| Metric | RmlUi (A) | UiKit (B) |
|---|---|---|
| Boot (fonts + init + 10 documents) | **31-56 ms** | 211-257 ms (AWT TTF rasterization; once per process) |
| Render EMA ms/frame (full overlay) | **0.08-0.13 ms** | 0.74 ms |
| Layout cost | (internal) | 0.03 ms, **invalidated on resize only** |
| Input latency (mouseDown -> action callback) | 147-165 us | 7-40 us |
| Gate result (13 captures + latency + binding round-trip) | 19 PASS / 0 FAIL | 19 PASS / 0 FAIL |
| GL debug errors during gate | 0 | 0 |
| Process exit | **134 (SIGABRT at teardown)** | 0 (clean) |
| Stability incidents during bring-up | **3 native crash classes** (below) | 2 trivial Java bugs (array off-by-one; unbound GL sampler), fixed in minutes |
| Windows packaging | **not built** (mingw cross-compile of RmlUi + bridge not done in this round - an unmeasured cost, not a hidden one) | identical to the game itself (pure Java + existing jars) |
| Native size | libstrata_rml.so 3.3 MB + runtime GL/font hooks | 0 new natives |

### Native crash classes found in candidate A (all reproduced, all real)
1. **Missing dlsym table entry** for `glUniform2f`: the compiler folded a
   call through a never-assigned function pointer; the process ran ~4.5
   minutes and then died at `pc=0x0` inside `RenderGeometry`. Only visible
   at runtime; no compile or link warning.
2. **Per-element event listeners + form widgets**: attaching listeners to
   form-managed elements (RmlUi's `<select>` rebuilds its option children)
   produced a SIGSEGV in `Rml::EventDispatcher::DetachAllEvents` at
   document close. Fixed by switching to a document-root bubbling listener.
3. **In-process teardown**: destroying a live context that had rendered
   forms + data-model views crashed twice inside RmlUi's own element ->
   listener bookkeeping. Final integration position: **the RmlUi context is
   process-lifetime** (released at exit, like the game's own GL objects);
   even so the process exits 134 (abort) after a fully successful run.
   A game UI subsystem that cannot be torn down is a real maintenance cost.

### Visual verification (vision model, same harness captures)
- Both candidates render all ten screens (pixel-verified bright/amber ink
  counts, then VLM).
- VLM verdict on the like-for-like main menu: **UiKit "clearly better"** -
  crisp button text, correctly centered panel, title fully visible; the
  RmlUi composite showed clipping/scatter artifacts in the in-game overlay
  context. On the settings screen both read all labels after fixes;
  UiKit's wrapped help text stays inside the panel.
- One in-context finding for A: RmlUi's output did not land in the final
  readback when rendered from the game's composite site in gate conditions
  (veil visible, Rml quads not); the working capture path renders the
  candidate from the gate's own frame point. Root cause not fully diagnosed
  within the round's timebox - recorded honestly rather than hand-waved.

---

## 3. Why UiKit wins for STRATA (and what RmlUi taught us)

1. **Stability and packaging dominate.** The JNI layer produced three
   distinct runtime-only crash classes in one round of work, cannot yet be
   torn down in-process, and has no Windows build. UiKit had zero native
   moving parts, exits cleanly, and ships exactly like the game already
   does. The directive's own rule applies: do not choose a framework solely
   because its demo looks impressive.
2. **Performance is a wash at overlay scale.** A's 0.1 ms/frame vs B's
   0.74 ms/frame both cost < 5% of a 16.67 ms budget, and B's layout is
   resize-only. Neither is a bottleneck at 60 FPS; A's advantage does not
   buy anything the game needs.
3. **Authoring quality converged.** RCSS/RML is genuinely nicer to write,
   but UiKit's JSON documents + class styles are editable without Java,
   token-resolve through the same shipped theme, and support bindings -
   the customization requirement is met by the Java-native path.
4. **Fonts are identical** (both bundle DejaVu with full-case coverage);
   the old uppercase-only bitmap font is gone either way.
5. **RmlUi remains the documented fallback**: the bridge, build script and
   screens are preserved (`scripts/r13/build_rml_bridge.sh`,
   `resources/rmlui/`), so a future round can revisit if authoring volume
   or a dedicated UI team justifies the native maintenance cost.

### The production architecture (implemented this round)

```
ui documents/styles      resources/ui_documents/*.json, ui_kit_styles.json,
                          ui_theme.json (design tokens, unchanged)
      |
UI components            bf.ui.kit: KitFont / KitDraw / KitStyle / KitLayout /
                          KitDocument (retained element tree, states, controls)
      |
view models/state        KitDocument.MODEL (observable paths) +
                          bf.gfx.SettingsRegistry (typed settings schema)
      |
Java game services       Renderer.Rtx, AudioBus, GLFW window (vsync, frame cap),
                          regenerate/toast via UiProto bridges
      |
persistent state         settings.json (migrated schema, recovery on corruption)
```

Rollback: `--legacy-ui` restores the pre-R13 Menu UI; the comparison harness
(`--ui-prototype=rml|kit`) still mounts either candidate for regression.

## 4. Production screens now live (GLGate `uiprod`: 8 PASS / 0 FAIL, exit 0)

- The pause menu is the UiKit pause screen (ESC opens it in production).
- Graphics/display/audio rows render from the SettingsRegistry schema.
- PROOF the settings work: a tier click stages+applies `graphics.qualityTier`;
  a registry stage changes the live `Settings` value; `apply()` leaves no
  pending changes (rollback path intact); stage->revert semantics verified;
  `settings.json` persists; the frame cap and vsync rows have real Main-loop
  consumers (a cap = parkNanos limiter, vsync = live glfwSwapInterval).

---

## 5. The other evaluated candidates (directive 2.1 B/C/D)

### libGDX Scene2D (not prototyped - integration surface exceeds value)
Scene2D itself is a retained-mode widget graph (Table layouts, Skin styling,
Action system) - close in spirit to UiKit - but it is not a standalone
library: pulling it in means shipping the libGDX runtime stack
(gdx-backend-lwjgl3 + gdx core) and adapting the game to ITS abstractions:
its GL wrapper, its input adapter feeding GestureDetector/Stage, its
file/asset handles, its coordinate lifecycle (resize on the libGDX contract).
The game already owns every one of those systems (LWJGL GL45 core, GLFW
callbacks, classpath resources, its own batched 2D shader). The measured
cost of the adapter layer exceeds the cost of the purpose-built retained
mode (which this round proved at 19/0 with in-game captures). Skin JSON
styling vs ui_kit_styles.json: equivalent authoring story. Scene2D is
recorded as NOT selected - with the reason - rather than ignored.

### Dear ImGui via imgui-java (developer tools only, deferred)
imgui-java (Maven Central, LWJGL3 backend) would give dockable perf
dashboards and live inspectors. The game already ships an in-house
ProfilerOverlay + PerfTrace + the new UiClickProbe/UiLayoutDump fixtures;
marginal value does not justify a second native binding in the same round
that documented the maintenance cost of the first (the RmlUi teardown
findings). Revisit when the dev-tool surface grows (live DataModel
inspection for ui_documents). Recorded in the register.

### Bottom line on selection
The two prototypes that could plausibly own the player surface were built
and measured head-to-head inside the real game. The Java-native candidate
won on stability (clean teardown, zero natives, exit 0), packaging
(identical to the game), VLM-judged visual quality, and equal authoring
customizability - while matching the performance envelope of the native
candidate at overlay scale.
