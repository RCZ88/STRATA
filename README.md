# ⚡ STRATA — The Living Grid

> **Fire lets you see. Current keeps you safe. Every watt you draw is borrowed from the dark.**  
> A custom-engine voxel action-survival and industrial-reclamation game set on **Aurelia-IX**—a shelved planetary megastructure where structural physics, volumetric fluids, electrical grids, and physically based lighting fuse into a single survival loop.

[![Java 21](https://img.shields.io/badge/Java-21-ED8B00?style=flat&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![OpenGL 4.5](https://img.shields.io/badge/OpenGL-4.5%20Core-5586A4?style=flat&logo=opengl&logoColor=white)](https://www.opengl.org/)
[![LWJGL 3](https://img.shields.io/badge/LWJGL-3-1B1F23?style=flat&logo=java&logoColor=white)](https://www.lwjgl.org/)
[![NVIDIA RTX Roadmap](https://img.shields.io/badge/NVIDIA-RTX%20%2F%20DLSS%204%20Roadmap-76B900?style=flat&logo=nvidia&logoColor=white)](https://developer.nvidia.com/rtx)
[![SQLite](https://img.shields.io/badge/Save%20Engine-Atomic%20SQLite%20v6-003B57?style=flat&logo=sqlite&logoColor=white)](https://www.sqlite.org/)
[![Tests](https://img.shields.io/badge/Verification-563%2F563%20Gates%20Passing-2EA44F?style=flat)](#quick-start--verification)
[![Complexity: Advanced](https://img.shields.io/badge/Complexity-Advanced-red?style=flat)](#core-computer-science-physics--graphics-concepts)
[![CS: Real-Time Rendering & Physics](https://img.shields.io/badge/CS-Rendering%20%26%20Physics-blue?style=flat)](#the-math--physics-under-the-hood)

---

## 🌍 The World & Premise: *The Shelving*

Centuries ago, the **Loom-Keepers** hollowed and terraced the planet **Aurelia-IX** into concentric industrial shelves powered by an artificial core-sun. When their megastructure outgrew its core, they pierced **The Rift**—only to discover a brutal cosmic conservation law: **energy cannot be created, only borrowed against darkness.** Every megawatt siphoned precipitated an equal mass of **The Gloom**, a light-averse thermodynamic parasite that hunts heat, current, and ordered matter.

To halt the planetary margin call, the Sustainment Conclave triggered **The Shelving**: a deliberate emergency shutdown. Workers evacuated mid-shift, floodgates were choked, furnaces banked, canyons flooded as seals, and autonomous safeguards were left running to keep the machine **off**.

You arrive after your drop-vessel breaks apart in orbit—and begin restarting a planetary machine its makers turned off on purpose.

---

## ✨ Key Game Features

| Feature | Experience & Design Pillar |
| :--- | :--- |
| **💡 The Light Law & Night Debt** | Unpowered fire (torches, flares) emits light $\le 7$: it lets you see, but never makes you safe. Grid-powered lamps emit $12\text{--}15$, pushing back the Gloom and actively burning dark predators at light $\ge 12$. Meanwhile, your total grid wattage feeds **Night Debt**, drawing intensifying frontier **Gloom Tides**—forcing you to choose between caution and power. |
| **🏗️ Load-Bearing Voxel Physics** | Architecture is never weightless decoration. Cantilevered bridges accumulate real bending moments, masonry keystone arches multiply safe spans by $2.2\times$, and collapsed debris deals kinetic poise damage to anything underneath. |
| **🌊 Staged Hydro & Canyon Drawdown** | Natural spillways power hydroelectric turbines proportional to real hydrostatic head. Powering Stratum 3's Valve-Station physically drains a flooded canyon from $Y = 62$ down to $Y = 28$ in live, animated stages—revealing submerged factory floors and frozen last-shift ruins without reloading the world. |
| **⚔️ Combat-Factory Synergy** | Every enemy and boss has both a **Fight Answer** (tight $150\,\text{ms}$ parries, poise breaks, weakpoint drums) and a **Build Answer** (sabotaging camp transformer boxes to kill turrets and floodlights, luring overheated titans into shattered coolant pipes, or dropping Field Tether Stakes mid-battle). |
| **🏛️ Monumental Non-Earth Worldgen** | Zero Earth Perlin hills and zero cube-trees. Aurelia-IX is carved into **5 Concentric Strata** featuring tilted tectonic concrete slabs, quantized $6\,\text{m}$ hexagonal quarry benches, wind-carved slag fins, snapped $200\,\text{m}$ orbital rib-arches, and four reserved macro landmarks carved directly into the terrain. |
| **🎨 Bespoke PBR Texture & Shape Craft** | Authored through a custom **DesignBridge** declarative pipeline producing seamless $16 \times 16$ PBR albedo + normal/metallic/roughness maps, alpha-cutout industrial grates that pass real light and sound, and **Core-12 sub-voxel forms** (angled beams, braces, struts, flat foliage shelves). |
| **🔊 Reactive Spatial Acoustics** | Distance-attenuated 3D audio with voxel occlusion (solid concrete muffles sound while open steel grates let high frequencies through), dynamic reverb estimation, rising musical-fifth parry clangs, and machinery hums that pitch-shift with live current and turbine wattage. |

---

## 🗺️ The Five Concentric Strata of Aurelia-IX

Unlike random biome noise, Aurelia-IX is structured in **polar concentric strata** around World Origin so the player always sees monumental objectives on the skyline from Minute 1:

| Stratum | Radial & Vertical Band | Alien Landform Signature | Iconic Macro Landmark |
| :--- | :--- | :--- | :--- |
| **1. Overgrown Shelf** *(Act I)* | $r \in [0, 900)\,\text{m}$, $Y \in [60, 145]$ | Tilted $8^\circ\text{--}18^\circ$ tectonic concrete slabs, flooded spillway pools, cylindrical turbine wells | **The Great Sluice Dam** ($R = 64\,\text{m}$ ring wall, 3 repairable hydro turbines) |
| **2. Ashen Foundry Basin** *(Act II)* | $r \in [900, 2100)\,\text{m}$, $Y \in [35, 130]$ | Quantized $6\,\text{m}$ hexagonal quarry benches, $6:1$ anisotropic wind-carved slag fins, $40\,\text{m}$ canyon drop | **Excavator-09** ($120\,\text{m}$ collapsed bucket-wheel strip-miner) |
| **3. Abyssal Trench** *(Act III)* | Dual trench wedges, $r \in [1200, 2600)\,\text{m}$, $Y \in [4, 62]$ | Flooded reservoir canyons below sea level ($Y = 62$), drainable to dry seabed ($Y = 28$) | **Abyssal Sump-Cathedral** (flooded basalt nave & sealed bell-tower) |
| **4. Fractured Spire** *(Act IV)* | $r \in [2100, 3200)\,\text{m}$, $Y \in [150, 190]$ | Voronoi-lifted $7\,\text{m}$ stepped ceramic monoliths & sky-piercing orbital ribs visible from Minute 1 | **The Crown Tether Drum** (orbital spool & 4 optical mirror pillars) |
| **5. Rift Strata** *(Post-1.0)* | $r \ge 3200\,\text{m}$ | Razor-thin $\pm 30\,\text{m}$ dimensional shear faults & mutated megastructure fragments | **Rift Anchor Sanctums** (post-1.0 *Overclock* expansion) |

---

## 🖥️ Graphics Pipeline & NVIDIA RTX Vision

STRATA is built on a custom, physically calibrated **OpenGL 4.5 Core** deferred-assisted rendering pipeline designed to make matte brutalist ruins and luminous amber/cyan engineering read with cinematic clarity—and architected with a decoupled rendering backend to scale directly into **NVIDIA RTX** hardware features.

### Live Rendering Stack (OpenGL 4.5 Core)
* **Bounded-Energy PBR & AgX Tone Mapping:** Full metallic-roughness shading with **AgX** filmic tone mapping and calibrated day/night luminance gates, ensuring blinding furnace cores and deep Gloom shadows stay crisp without washing out or crushing to `#000000`.
* **Cascaded Shadows, GTAO & Opt-In Ray-Traced GI:** Three $2048^2$ Cascaded Shadow Maps (CSM) paired with half-resolution Ground-Truth Ambient Occlusion (GTAO), plus an opt-in compute **Global Illumination (`/gi`)** pass featuring plane-aware denoising and energy firefly clamping.
* **Screen-Space Water Reflections & Abyssal Optics:** Multi-octave wave normals, Schlick Fresnel grazing reflections ($F_0 = 0.02$), smooth $8\%$ viewport-edge SSR confidence fade blending into an analytical sky/sun probe (zero black screen-edge reflection tears), and **Beer-Lambert spectral depth extinction** where red wavelengths vanish within $\approx 6\,\text{m}$ into deep Prussian teal.
* **Dedicated Translucent Glass Reflection Pass:** Armored pressure domes, observation windows, and oscilloscope screens render in a dedicated sorted premultiplied-alpha pass with Schlick Fresnel ($F_0 = 0.04\text{--}0.18$), sky/environment reflection, sun GGX specular lobes, and live dynamic point-light specular glints from nearby lamps and electrical arcs.
* **Sub-Voxel Micro-Detail Without Geometry Bloat:**
  * **Distance-Faded Edge Chamfer Normals ($\mathbf{N}_s$):** Subtle bevel normal perturbation along voxel face borders catches grazing rim highlights up close and smoothly fades out by $18\text{--}28\,\text{m}$ to eliminate distant TAA shimmer.
  * **Kelvin Blackbody Thermal Glow:** Overloaded wires, molten grates, and slag vents radiate physically derived Planck blackbody color from $750\,\text{K}$ cherry-red through $4500\,\text{K}$ incandescent white.
  * **Thermodynamic Gloom Haze:** Per-stratum volumetric fog density scales up to $\approx 9\times$ in unreclaimed Gloom and visibly lifts by $70\%$ the moment a sector is reclaimed.

### NVIDIA RTX & Next-Gen Graphics Roadmap (Phase-2 Vulkan Backend)
STRATA's lighting contracts, packed PBR atlases, and decoupled renderer are built specifically for a **Phase-2 Vulkan / RTX** upgrade path targeting modern GeForce RTX GPUs:
* **Hardware Ray Tracing (`VK_KHR_ray_query`):** Native voxel ray traversal over sparse `Tree64` / Brickmap acceleration structures for real-time multi-bounce colored GI, pixel-accurate emissive shadows from every industrial fixture, and ray-traced water/glass reflections.
* **NVIDIA DLSS 4 Super Resolution & Ray Reconstruction:** AI-powered upscaling and neural denoising to keep ray-traced volumetric Gloom, shimmering catenary sparks, and reflective floodwaters razor-sharp at high frame rates (with AMD FSR 3.1/4.1 support alongside).
* **Parallax Occlusion Mapping (POM):** Height-mapped masonry raymarching ($8\text{--}24$ view-ray steps fading cleanly with distance) for physically recessed mortar seams, rusted steel plates, and floor grates.

---

## 🎨 Specialty Texture Craft & Anti-Minecraft Art Direction

Most voxel games look like flat-cube clones because they rely on uniform $1\,\text{m}$ blocks, bright flat textures, and puffy cube-trees. STRATA breaks that look with **five non-negotiable visual laws** and a dedicated **DesignBridge** asset pipeline:

1. **The Megastructure Horizon Rule:** Fractured $200\,\text{m}$ concrete dams, snapped orbital ribs, and skeletal cranes anchor the skyline in every region.
2. **Total Ban on Cube-Trees:** Flora is built from slanted buttress roots, $20^\circ$ wind-sheared trunks, flat stepped needle-plates, and hanging vine curtains.
3. **Structural Skeletons:** Exposed corner columns, $45^\circ$ trusses, recessed floor grates, pipe bundles, and sagging catenary cables eliminate flat box walls.
4. **Matte World vs. Luminous Engineering:** Desaturated matte terrain (`cast_concrete_brut`, `weathered_basalt`, `lush_moss_turf`) creates instant contrast against brushed brass machinery, warm sodium lamps (`#FFD9A0`), molten forge grates (`#FF6A1A`), cyan voltage cores (`#7AD7F0`), and indigo Gloom fractures (`#4A1C6B`).
5. **Architectural Integer Lighting (`0–15`) & Open Forms:** Static structures use deterministic voxel light propagation ($R_{\text{lit}} = (\text{light} - 8) - \Delta y$) paired with alpha-cutout open blocks (`industrial_floor_grate`, `barred_vent_screen`) that physically transmit light and sound through solid-collision steel mesh—keeping dynamic GPU light slots free for player lanterns, Field Tether Stakes, floodlight towers, and combat sparks.

### Packed PBR Material Contract
Every authored tile in STRATA's $16 \times 16$ atlas pairs an sRGB albedo texture (`<name>.png`) with a 1:1 UV-aligned PBR material map (`<name>_material.png`) or synthesized normal-height relief:

| Channel | Data Packed | Shading Role |
| :---: | :--- | :--- |
| **R & G** | Tangent-Space Normal $(n_x, n_y)$ | Reconstructs $n_z = \sqrt{\max(0, 1 - n_x^2 - n_y^2)}$ for crisp mortar, rivet, and wood-grain lighting |
| **B** | Metallic ($0.0\text{--}1.0$) | Separates dielectric stone, moss, and ceramic from conductive iron, copper, and brushed brass |
| **A** | Roughness ($0.0\text{--}1.0$) | Controls specular spread from matte moss ($0.92$) to gleaming brass ($0.32$) and pressure glass ($0.15$) |

---

## 🧩 System & World-Flow Architecture

```mermaid
graph TD
    subgraph Design["DesignBridge Asset Pipeline"]
        DBT[16x16 Seamless PBR Textures<br/>Albedo + Material Maps]
        DBM[Rigged Voxel Boxmodels<br/>Mobs, Bosses & Socketed Machines]
        DBS[Modular Ruins & Macro Prefabs<br/>Core-12 Shapes + Light 0-15]
    end

    subgraph World["Aurelia-IX Procedural World & State"]
        WG[Concentric 5-Strata Worldgen<br/>Slabs, Hex Benches, Rib SDFs]
        MS[Macro Site Reservation<br/>Hermite Terrain Carving]
        WL[(Authoritative SQLite v6<br/>World-State Ledger)]
        CS[Campaign & Sector Machine<br/>Reclamation, Night Debt & Drawdown]
    end

    subgraph Sim["20 TPS Deterministic Physics Solvers"]
        SP[Structural Integrity<br/>Bending Moment & Arch Thrust]
        FP[Hydrostatic Fluids &<br/>Staged Canyon Reservoirs]
        EP[Electrical Grid & Thermal ODE<br/>Hop-Loss, Breakers & Night Debt]
    end

    subgraph Render["OpenGL 4.5 PBR Renderer + Spatial Audio"]
        GL[CSM + GTAO + Opt-In GI<br/>SSR Water + Translucent Glass + AgX]
        AU[OpenAL 3D AudioBus<br/>Voxel Occlusion & Machinery Pitch]
    end

    DBT & DBM & DBS --> WG
    WG --> MS --> GL
    WL <--> CS
    CS --> WG
    CS --> SP & FP & EP
    SP & FP & EP --> WL
    SP & FP & EP --> GL & AU
    WL --> GL & AU

    style WL fill:#1E2E2B,stroke:#FFB830,color:#FFE4B5
    style GL fill:#0E1217,stroke:#1CE8FF,color:#EAE6DF
    style EP fill:#2E2421,stroke:#FF6A1A,color:#FFD9A0
```

---

## 📐 The Math & Physics Under the Hood

Every core gameplay moment in STRATA is driven by deterministic simulation math running on a decoupled $20\,\text{TPS}$ fixed-timestep loop with per-frame $\alpha$-interpolated rendering.

### 1. Structural Integrity & Kinetic Poise
* **Cantilever Bending Moment:** Unsupported horizontal spans accumulate torque about the nearest grounded column; exceeding material capacity $M_{\max}$ starts a $3.0\,\text{s}$ creak/crack warning window before detaching debris:
  $$M = \sum_{i} m_i \cdot d_i \le M_{\max}(\text{material})$$
* **Keystone Arch Thrust:** Stepped masonry/concrete spans locked by a central keystone convert bending tension into compressive abutment thrust, multiplying allowable clear span by $2.2\times$:
  $$L_{\text{arch}} = 2.2 \cdot L_{\text{beam}}$$
* **Kinetic Impact & Poise Break:** Falling collapses, orbital pod landings, and heavy strikes compute kinetic energy to shatter blocks and stagger bosses:
  $$E_{\text{impact}} = \frac{1}{2} m v^2$$

### 2. Hydrostatic Dam Power & Staged Reservoirs
* **Turbine Output:** Hydroelectric turbines measure real vertical hydrostatic head $h = \max(0, y_{\text{surf}} - y_{\text{in}})$ to generate live grid wattage:
  $$P_{\text{hydro}} = \eta \rho g Q h$$
  where $\eta \in [0.65, 0.92]$ is turbine efficiency, $\rho = 1000\,\text{kg/m}^3$, $g = 9.81\,\text{m/s}^2$, and $Q$ is volumetric flow rate.
* **Controlled Canyon Drawdown:** Large-scale sector drainage ($Y = 62 \to 50 \to 39 \to 28$) uses an authoritative animated water-plane controller synchronized between live chunk ticks and worldgen so newly explored chunks agree with the drained shoreline.

### 3. Electrical Grid, Thermal ODE & Night Debt
* **Grid Propagation & Conductor Heating:** Power propagates across relays with hop attenuation $P_{\text{delivered}} = P_{\text{source}}(1 - \lambda_{\text{hop}})^k$, while transformers and conduits integrate resistive Joule heating against convective cooling:
  $$\frac{dT}{dt} = \frac{I^2 R - h_{\text{cool}}(T - T_{\text{amb}})}{C_{\text{th}}}$$
  Sustained brownouts or thermal trips trigger a zero-damage **Auto-Breaker** (tactical pressure without deleting player architecture).
* **Night Debt Scaling:** Total delivered wattage scales frontier threat tiers via $\text{Debt} = (P_{\text{total}} / P_{\text{ref}}) \cdot \mu_{\text{philosophy}}$, feeding the live `RESIDUAL` oscilloscope waveform from Minute 1.

### 4. Water & Glass Optical Equations
* **Schlick Fresnel Reflectance:** Governs grazing reflections on both water ($F_0 = 0.02$) and architectural/pressure glass ($F_0 = 0.04\text{--}0.18$):
  $$F(\theta) = F_0 + (1 - F_0)\big(1 - \max(\mathbf{N} \cdot \mathbf{V}, 0)\big)^5$$
* **Beer-Lambert Spectral Extinction:** Attenuates refracted underwater light over optical path depth $d$ using per-channel absorption $\boldsymbol{\beta} = (0.42, 0.11, 0.06)\,\text{m}^{-1}$:
  $$\mathbf{C}'_{\text{refract}} = \mathbf{C}_{\text{refract}} \odot \exp(-\boldsymbol{\beta} d)$$
* **Kelvin Blackbody Emission:** Maps heated thermal blocks ($T \in [750\,\text{K}, 4500\,\text{K}]$) onto physically tinted radiance:
  $$L_{\text{emit}}(T) = k_{\text{scale}} \cdot \max\!\left(0, \frac{T - T_{\text{glow}}}{T_{\text{ref}}}\right)^{2.6} \cdot \mathbf{C}_{\text{Planck}}(T)$$

### 5. Alien Planetary Landform Synthesis
* **Hexagonal Quarry Benches & Anisotropic Wind Fins (Stratum 2):** Rotates coordinates into the planetary wind frame $(u, v)$ with $6:1$ directional stretch and quantizes elevation into $\Delta y = 6\,\text{m}$ industrial strip-mining cuts:
  $$h_{\text{bench}}(x, z) = 6 \cdot \left\lfloor \frac{h_{\text{legacy}} + \text{fbm}_2(u / 38,\, v / 230) \cdot 5}{6} + 0.5 \right\rfloor$$
* **Mega Rib-Arch Horizon SDFs & Rift Shear Faults:** Combines continuous arch-ring distance fields with $\pm 30\,\text{m}$ hyperbolic-tangent fault offsets ($h = h_{\text{legacy}} + 30 \tanh(30 f)$) and Hermite-blended macro-site carving skirts so landmarks never float or clip into cliffs.

---

## 🧠 Core Computer Science, Physics & Graphics Concepts

| Concept | Application in STRATA |
| :--- | :--- |
| **Signed Distance Fields (SDFs) & Anisotropic Warping** | Non-Earth megastructure terrain: snapped rib-arches, wind-carved slag fins, cylindrical sump pits, and Hermite-skirted landmark pads |
| **Physically Based Rendering (PBR) & AgX Tone Mapping** | Packed normal/metallic/roughness atlases, GGX specular, Schlick Fresnel reflections, Beer-Lambert water absorption, and luminance-calibrated post-processing |
| **Screen-Space Raymarching & Denoised Compute GI** | Edge-faded water SSR with analytical sky fallback, GTAO, and opt-in ray-traced global illumination |
| **Graph Solvers & Differential Equations** | BFS voxel light propagation, cantilever structural stability graphs, electrical hop-loss networks, and thermal ODE integration |
| **Deterministic State Machines & Atomic Persistence** | Single-transaction SQLite `v6` world + `WorldStateLedger` driving sector reclamation, boss permanence, animated water drawdown, and campaign milestones |
| **Declarative Procedural Asset Compilation** | DesignBridge grammar-to-asset pipeline generating watertight rigged `.boxmodel.json` entities, seamless PBR tiles, and light-verified structures |

---

## 🛠️ Technology & Engine Stack

| Layer | Technology / Standard |
| :--- | :--- |
| **Core Engine** | Custom Java 21 + LWJGL 3 (Zero third-party game engines) |
| **Graphics API** | OpenGL 4.5 Core (Phase-2 Vulkan + NVIDIA RTX / DLSS 4 roadmap) |
| **Audio** | OpenAL 3D Spatial Audio (`STBVorbis` `.ogg` streaming & voxel occlusion) |
| **Persistence** | Single-file atomic SQLite (`v6` schema: chunks + typed `WorldStateLedger`) |
| **Asset Pipeline** | DesignBridge (`texture` PBR tiles, `.boxmodel.json` rigged models, `.strata_prefab` landmarks) |
| **Verification** | Automated Headless Simulation Suite (`563` checks) + Offscreen Xvfb `GLBootTest` GPU luminance & shader gate |

---

## 🚀 Quick Start & Verification

### Prerequisites
* **Java 21 (JDK 21)**
* **OpenGL 4.5-capable GPU** (or `Xvfb` + Mesa `llvmpipe` for headless CI graphics testing)
* LWJGL 3 & `sqlite-jdbc` runtime libraries (included via Gradle / build script)

### Build & Run Verification Gates

```bash
# 1. Build the project
./scripts/build_strata.sh   # or ./gradlew build

# 2. Run the full headless physics, worldgen, ledger & asset test suite (563/563 checks)
java -cp build/classes:src/main/resources:<libs> bf.debug.HeadlessTest

# 3. Run the GPU OpenGL 4.5 boot, shader & luminance gate
Xvfb :99 &
DISPLAY=:99 java -cp build/classes:src/main/resources:<libs> GLBootTest
```

### Current Production Milestone Status
* ✅ **153+ Registered Blocks** & **37 Authored PNG Atlas Tiles** (all 12 Spec-12 natural/industrial stems + lighting/open-grate blocks shipped)
* ✅ **35 Rigged Boxmodels & 15 Machine Definitions** with deterministic bone-socket resolution
* ✅ **5 Concentric Alien Strata + 4 Stamped Macro Landmarks** (*Great Sluice Dam*, *Excavator-09*, *Abyssal Sump-Cathedral*, *Crown Tether Drum*)
* ✅ **Live Animated Sector Water Drawdown, Gloom Recession & Raider Camp Clearing**
* ✅ **563/563 `HeadlessTest` Checks Passing & `GLBootTest` Green** (0 GL errors, calibrated AgX & gloom clarity gates passing)

---

<div align="center">

**STRATA — Built from scratch with Java 21, OpenGL 4.5 & DesignBridge**  
*Light, Load, and Current.*

</div>