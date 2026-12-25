# Technical Context Dump

Source inspected: `src/main/java`, `src/main/resources`, `native`, and `build.gradle`.

## 1. Java and graphics stack

- Java: Gradle toolchain `JavaLanguageVersion.of(21)` in `build.gradle`.
- Build: Gradle, application main class `bf.Main`; wrapper: `gradlew`.
- Libraries: LWJGL BOM `3.3.4`; `lwjgl`, `lwjgl-glfw`, `lwjgl-opengl`, `lwjgl-openal`, `lwjgl-yoga`; JOML `1.10.5`; Gson `2.11.0`; SQLite JDBC `3.46.1.3`; Brigadier `1.0.18`.
- OpenGL: `#version 450 core` in `src/main/resources/shaders/chunk.vert`, `water.vert`, and `water.frag`. Java uses LWJGL `org.lwjgl.opengl.GL45C`.
- Window setup: `src/main/java/bf/Main.java:339-367` sets GLFW context major `4`, minor `5`, profile `GLFW_OPENGL_CORE_PROFILE` (`139272,204801`), forward-compatible (`139270,1`), debug context (`139271,1`), then calls `GLFW.glfwCreateWindow(...)`, `glfwMakeContextCurrent`, and GL capability creation. VSync is `GLFW.glfwSwapInterval(Settings.get().bool("vsync") ? 1 : 0)` at `Main.java:377`; it is also reapplied at lines 972, 1490, and 2684. DPI/framebuffer handling uses `glfwGetFramebufferSize` in `InputController.java:2501`; RmlUi receives `dpiRatio` through `RmlUi.nInit(int width, int height, float dpiRatio, String dataDir)`.
- Main frame order, from `Renderer.render(...)` and trace labels: CSM shadow pass (`D`), opaque geometry/prepass (`E`), GTAO (`F`), ray-tracing pass (`G`), scene composition, translucent geometry, particles, water (`H`), hand (`I`), TAA (`J`), EASU upscale (`K`, conditional), RCAS sharpen (`L`), adaptation/bloom (`M/N`), post/tone pass to the default framebuffer. UI is called afterward by `Main.java:2459-2516` (`Hud.render`, damage/name tags, `Ui.renderVeil`, `Ui.render`, controls, console), followed by swap.
- Render resolutions: `Renderer.resize(...)` at `Renderer.java:6292-6317` sets window `fboW x fboH`; internal `sceneW x sceneH` is `fboW/fboH * render scale`; RT is `scene/rtScale`; bloom is `scene/2`; GTAO is `scene/gtaoScale`. Exact scale values are settings-driven, not fixed.
- FBO texture formats in `Renderer.java:6363-6416`: scene/copy/up/sharp/TAA color use internal format `34842` (`GL_RGBA16F`); depth uses `33190` (`GL_DEPTH_COMPONENT32F`); scene normal uses `34843` (`GL_RGB16F`); shadow array uses depth format `33190`. TAA, EASU, and RCAS are separate FBOs at internal or window resolution as above.

## 2. World, chunk, and water data model

- `src/main/java/bf/world/Chunk.java`, class `bf.world.Chunk`: `SX=16`, `SY=256`, `SZ=16`, `SIZE=65536`. Index is `idx(int x,int y,int z) { return y << 8 | z << 4 | x; }`.
- Storage is flat arrays, not a palette or octree: `byte[] blocks`, `flow`, `skyLight`, `blockLight`, `stress`, `power`, optional `short[] shapeData`, optional `byte[] fracHeight`, plus column arrays `height`, `biome`, and `noFeature`.
- Blocks are one world coordinate unit per cell in the mesher (`cx * 16`, `cz * 16`, vertices at integer cell coordinates). A separate metric conversion is not defined in these files; the code comments and water constants describe metres as equivalent to world units. Explicit declaration “1 block = 1.0m”: **Not implemented**.
- Water is represented as a normal block ID whose registry definition has `liquid=true`, plus per-cell `flow` (`Chunk.getFlow/setFlow`) and optional fractional height (`fracHeight`, 1–8 steps; bit `16` means pinned/full). `Mesher.buildBlock(BlockView,Chunk)` dispatches liquid cells to `liquidCells(...)`.
- Fluid simulation: `bf.world.FluidSystem`, class `FluidSystem`, uses a `PriorityQueue<long[]> fluidQ`, `LongOpenHashSet fluidScheduled`, and `long fluidTick`; it is a cellular queue, not a separate chunk fluid layer. `isLiquid(int x,int y,int z)` exists at `FluidSystem.java:519`.
- Meshing is face/cell emission with occlusion checks, not greedy meshing. `Mesher.buildBlock(BlockView,Chunk)` emits four buffers: solid, cutout/cross/flat, translucent, and liquid. `BlockView` supplies border queries (`getBlock`, `shapeAt`, `fracStepsAt`, `getSky`, `getBlk`, etc.) using world coordinates; `Mesher.coveredByNeighbor(...)` and `sideCover(...)` query neighbors. Neighbor chunk lookup implementation is in `World`/`ChunkManager`; no sparse-octree border structure exists.
- Water has its own liquid buffer and GPU layout (`VertexFormat.applyLiquidLayout()`), but no separately named water VAO class; it is drawn from each mesh snapshot’s liquid section.
- Coordinate system: source uses X/Z horizontal and Y vertical (`Chunk.idx`, `FACE_N`, and shader positions); therefore Y-up is implemented. A formal handedness declaration is **Not implemented**. World time is `double` in `World.dayTime`/render interpolation; render delta is `float` (`Renderer.render(..., float var3, double var4, ...)`), while GLFW clock reads are `double`.

## 3. Texture and sampler pipeline

- Terrain textures are a `GL_TEXTURE_2D_ARRAY`: `Renderer.java:741` calls `glTexStorage3D(35866, 1, 33190, s, s, 3)` for a 3-layer array in the shown texture path; the terrain atlas is referenced by `renderer.atlas` and sampled as `sampler2DArray`.
- `src/main/java/bf/gfx/Atlas.java` owns atlas loading/layer lookup. The inspected Java source does not use STB or another Java image decoder for the terrain path; decoder identity for all source PNGs: **Not implemented / not stated**.
- Atlas mipmap generation: **Not implemented** in the inspected atlas path. `KitDraw.java:79-80` sets array texture `MIN_FILTER=GL_LINEAR`, `MAG_FILTER=GL_LINEAR`. `KitFont.java:232-235` sets 2D font texture min/mag linear and wrap S/T clamp-to-edge. Terrain `MAX_LEVEL`, anisotropy, and sampler objects: **Not implemented** (no confirmed assignments found).
- Terrain vertex layout is in `VertexFormat.java`: 13 floats, 52-byte stride, attributes `[vec3 position, vec2 uv, float layer, vec3 normal, float sky, float blockLight, float AO, float emissive]`, offsets `[0,12,20,24,36,40,44,48]`, all `GL_FLOAT`.
- Shader sampling (`src/main/resources/shaders/chunk.frag`):

  ```glsl
  vec4 sampleAtlas(vec2 uv) {
      return texture(tex, vec3(uv, vLayer));
  }
  ```

- Water vertex layout (`VertexFormat.LIQUID_FLOATS=9`, `LIQUID_STRIDE=36`): attribute 0 `vec3 aPos` offset 0; 1 `float aSky` offset 12; 2 `float aBlk` offset 16; 3 `float aEmis` offset 20; 4 `float aLvl` offset 24; 5 `float aFlowX` offset 28; 6 `float aFlowZ` offset 32. All are `GL_FLOAT`.

## 4. Existing water rendering and physics

- Shaders: full sources are `src/main/resources/shaders/water.vert` and `water.frag`, both GLSL 4.50 core. The vertex shader evaluates either an eight-wave Gerstner field (`uWfDir[8]`, `uWfK[8]`, `uWfAmp[8]`, `uWfPhase[8]`, `uWfMaster`) or region curl waves (`uCurlAmp`, `uCurlWaveLen`, `uCurlFreq`), and writes `vWfSlope`, `vWfY`, flow, lighting, and position varyings.
- The fragment shader samples opaque scene color/depth/RT (`uScene`, `uDepth`, `uRT`), computes geometric/analytic normals, screen-space reflections (`ssr(...)`), procedural noise/fbm, fog, shadows, and water atlas layers (`sampler2DArray uWaterAtlas`). Foam/refraction/reflection-related code is present in `water.frag`; a separate foam mesh/pass is **Not implemented**.
- Java uniform upload is direct through `Shader.set(...)` in `Renderer.java:3198-3305`; examples include `waterShader.set("uVP", this.vp)`, `set("uScene",0)`, `set("uDepth",1)`, `set1fv("uWfK",...)`, and `set("uCurlAmp",...)`. Shared UBOs are declared in shaders: `GameplayStateUBO` binding 0 and `DynamicLightsUBO` binding 1; `ShaderUniformManager` supplies the shared game-state UBO.
- CPU water authority: `bf.water.WaveField` evaluates wave height/slope and is used by `bf.water.WaterPhysics`; `bf.water.WaterRuntime` owns the active runtime state and `WaterPhysics.BuoyancyResult`. `WaterPhysics` implements buoyant acceleration, damping, swim thrust, and current drift. Exact boat entity/class: **Not implemented**. Player water traversal/oxygen is in `WaterOxygenAndTraversal` and `WaterRuntime`; a player-specific `queryWaterHeight(...)` method was not found.

## 5. UI and icon system

- There are two UI paths. Production UI is custom Java UI (`bf.ui.Ui`, `bf.ui.prod.Screens`, `bf.ui.layout.FlexLayout`, Yoga-backed through `org.lwjgl:lwjgl-yoga`) plus custom 2D drawing. A prototype RmlUi path exists through JNI: `bf.ui.prototype.RmlHost`, `bf.ui.rml.RmlUi`, and `native/rmlui_bridge.cpp`.
- RmlUi resources are `.rml` markup and `.rcss` styles under `src/main/resources/rmlui` and `src/main/resources/rmlui_prod`; `RmlHost.boot(...)` stages documents and `theme.rcss`, calls `nInit`, then `nLoadDocument`. Native bridge methods include `nLoadFont`, `nLoadDocument`, `nUpdate`, `nRender`, and input methods. Exact native `LoadTexture`/`RenderGeometry` symbol names: **Not implemented** in the Java bridge; native rendering is encapsulated in `native/rmlui_bridge.cpp`.
- The production icon markup is `<img class="slot-icon" data-attr-src="r.s3"/>`, for example `src/main/resources/rmlui_prod/inventory.rml:50`, with `.slot-icon` rules in `src/main/resources/rmlui_prod/strata.rcss:552`. Data binding is populated by `bf.ui.rml.RmlUi` (icon resolution around methods/logic at lines 453–498 and model diff at 793 onward); paths are pushed through `nSet`, `nSetRows`, and related native methods.
- The non-Rml custom icon path uses the shared terrain array texture. `bf.ui.kit.KitDraw` binds the array texture on texture unit 1; its code explicitly documents the live tile atlas and sets array min/mag filtering to linear. `bf.gfx.Hud` also binds `renderer.atlas` as `GL_TEXTURE_2D_ARRAY` in the backup/source lineage.
- A specific currently broken white-icon element, its exact markup/style/data-binding defect: **Not established by source inspection**. White texture assets exist (for example `rmlui_prod/tex/items/concrete_white.png`), but the repository evidence inspected does not identify a single broken white-icon element or prove a white-icon bug.

