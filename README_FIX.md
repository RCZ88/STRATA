# FIX: "cannot find symbol: timeFrozen / timeScale / weather" (58 errors)

## Root cause

Your project has the **v5.6.3 patch files** (`HeadlessTest.java`, `CommandDispatcher.java`,
`BlockRegistry.java`, `Atlas.java`, `Keybinds.java`, `Player.java`, `BootProbe.java`)
but the rest of the tree predates **v5.6.2**. The v5.6.3 patch was built to be applied
**on top of the v5.6.2 full build** — it only ships 7 files and assumes everything else
is already at v5.6.2.

The v5.6.2 feature those errors come from is the **weather + day-cycle control system**:

```java
// World.java (v5.6.2 additions - MISSING in your copy)
public boolean timeFrozen;                                  // /time freeze
public float timeScale = 1.0F;                              // /time speed <mult>
public final WeatherSystem weather = new WeatherSystem(this); // /weather ...
```

Your `HeadlessTest.java` and `CommandDispatcher.java` reference those three members,
hence all 58 errors.

## The fix

Extract this zip **over the root of your IntelliJ project**
(`/home/clementzhao/IdeaProjects/MinecraftClone`) so the `src/` folders merge,
then rebuild. It drops in the 12 files your base is missing:

| File | What it adds |
|---|---|
| `bf/world/WeatherSystem.java` | NEW class: clear/rain/storm state machine, intensity ramp, thunder scheduler, save/restore |
| `bf/world/World.java` | the 3 fields above (only change vs your copy) |
| `bf/Main.java` | ticks weather 20 TPS, drains thunder/announcements, weather ambience, `timeFrozen`/`timeScale` day-cycle math, weather restore on save load |
| `bf/gfx/Renderer.java` | rain streak shader pass, storm sky darkening, fog boost, lightning flash |
| `bf/gfx/Hud.java` | weather HUD wiring |
| `bf/audio/AudioBus.java` | `setWeatherAmbient()` rain/storm loop layer |
| `bf/audio/OpenAlBackend.java` | OpenAL side of the weather ambience |
| `bf/audio/Synth.java` | rain loop + thunder bank synthesis |
| `bf/ui/BrigadierCommands.java` | `/weather` + `/time` autocomplete |
| `bf/world/save/SaveManager.java` | weather state persists in save meta |
| `resources/shaders/rain.frag` + `rain.vert` | NEW rain shaders |

`build/classes/` copies of the same files are included so the no-javac
"shipped classes" launch path stays in sync. A full recompile (IntelliJ or
`javac`) ignores them.

## If you only want the 58 errors gone (not recommended)

The bare minimum is `bf/world/WeatherSystem.java` (new file) plus adding these
lines to `World.java` right after `public double dayTime = 0.25;`:

```java
   // v5.6.2: /time freeze + /time speed <mult> session controls (1.0 = vanilla
   // 20-minute day at 20 TPS; frozen stops the sun/moon but not the simulation)
   public boolean timeFrozen;
   public float timeScale = 1.0F;
   // v5.6.2: gameplay weather (rain/storm cycle) - presentation only
   public final WeatherSystem weather = new WeatherSystem(this);
```

BUT without `Main.java` in place nothing reads those fields: `/time freeze`
would not stop the sun, `/weather storm` would never tick, and there would be
no rain visuals or sounds. Use the full 12-file overlay.

## Verified before shipping

- Full source tree (your v5.6.3 patch files + these 12 files) compiled with
  **JDK 21**: 0 errors, 0 warnings that matter.
- `HeadlessTest`: **1165 passed, 0 failed**, including every check your errors
  pointed at:

```
PASS  v5.6.2 /time freeze pins the day cycle (world.timeFrozen)
PASS  v5.6.2 /time speed 3 -> timeScale = 3x
PASS  v5.6.2 /time unfreeze resumes the cycle (freeze + speed are independent)
PASS  v5.6.2 /weather storm 2 -> STORM pinned for 2400 ticks (2 min)
PASS  v5.6.2 /weather clear forever -> CLEAR held (auto-cycle suspended)
PASS  v5.6.2 /weather cycle on re-enables the auto cycle
PASS  v5.6.2 /weather rain (no duration) pins 10 min by default
PASS  weather: new world starts CLEAR with intensity 0
PASS  weather: 800 ticks of RAIN ramps intensity above 0.9
PASS  weather: rain darken/fog factors engage with intensity
PASS  weather: rainAmount follows intensity while raining
PASS  weather: manual pin stores exact tick budget
PASS  weather: a storm eventually flashes lightning (bounded 300 s)
PASS  weather: lightning pairs with a thunder sound event
PASS  weather: clearing decays intensity back toward 0
PASS  weather: same seed -> identical auto-cycle rollout (deterministic presentation)
PASS  weather: restore() rebuilds state from save meta
PASS  weather: synth renders the rain loop + thunder banks without failing
```

## Note

If you also have a stray `bf/gfx/AssetValidator.java` in your tree, delete it —
it is an unfinished sandbox-only utility that never shipped and does not compile.
