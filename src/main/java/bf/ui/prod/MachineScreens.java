package bf.ui.prod;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.ItemRegistry;
import bf.ui.Ui;
import bf.ui.kit.KitApp;
import bf.ui.kit.KitDocument;
import bf.world.ElectricalSystem;
import bf.world.MachineEntity;
import bf.world.ProcessRunner;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * R22 MACHINE WORKSPACE CONTROLLER (the "machine" document).
 *
 * Binds the machine workspace exactly the way {@link Screens} binds its
 * screens: every value written into KitDocument.MODEL comes from the REAL
 * engine state and nothing else. Sources of truth:
 *
 *   - ElectricalSystem.MachineDef (the machines.json table): key, watts
 *     rating, hint text, recipes. 29 defs; the three legacy hydro/fluid
 *     screens (waterwheel_gen / waterwheel_generator / fluid_pump_refinery)
 *     have authored workspaces but no machines.json def.
 *   - ElectricalSystem.MachineState (the 0-alloc hot buffers): inKey/inCount
 *     (input buffer), outKey/outCount (output buffer), progress + the active
 *     Recipe (the running program), per-cell power.
 *   - MachineEntity (v5.9.1 canonical BlockEntity - the cold path the class
 *     doc explicitly hands to the UI): tier (Mk I-IV), tempC + overheatTicks
 *     (furnaces, 20..1400 C), overloadTicks (arc machines, 60-tick shutdown).
 *   - ElectricalSystem grid telemetry: powerSat (live network saturation,
 *     the figure machines and the HUD read), brownout, isCellEnergized,
 *     isSource, the hydro head-pressure supply formula, campTransformerWatts.
 *
 * HONESTY LAW (R22): the current engine state is read/auto-driven. There is
 * no interactive power toggle, recipe dropdown, overclock slider, port
 * cycler or custom-name persistence behind this screen, so NONE are
 * published as controls and the machine.rml document renders none. The
 * workspace is telemetry + program state only; the port and hardware drawers
 * render their honest STANDBY. Never bound (the engine does not expose them
 * - the legacy HUD fed hard zeroes): fluid flow, pressure, tanks, research
 * trees, stash contents, recipes the machine does not have.
 */
public final class MachineScreens {
    private MachineScreens() {
    }

    // =========================================================================
    // registry: the 32 authored machine workspaces
    // (ui_screens/machine_<key>.ui.json, one per machine key)
    // =========================================================================

    /**
     * Every authored machine workspace screen id ("machine_" + machine key),
     * sorted. NOTE: the legacy ui.json "screenId" FIELDS reuse ids across
     * machines (mach_aether_reactor -> machine_dynamo_core etc. - the screenId
     * reuse trap the design package documents); the per-machine screen
     * identity is the machine_<key>.ui.json document itself, so the id space
     * here is exactly one id per machine key.
     */
    public static final String[] SCREEN_IDS = {
        "machine_arc_brazier",
        "machine_arc_calibration_lathe",
        "machine_blast_furnace",
        "machine_camp_sentry_turret",
        "machine_camp_transformer_box",
        "machine_capacitor_bank",
        "machine_catenary_power_pylon",
        "machine_conveyor_belt",
        "machine_dynamo_core",
        "machine_field_tether_stake",
        "machine_floodlight_tower",
        "machine_fluid_pump_refinery",
        "machine_mach_aether_reactor",
        "machine_mach_assembler",
        "machine_mach_battery_bank",
        "machine_mach_blast_furnace",
        "machine_mach_floodlight_pylon",
        "machine_mach_fluid_pump_refinery",
        "machine_mach_hv_relay_transformer",
        "machine_mach_jaw_crusher",
        "machine_mach_optical_relay_solar",
        "machine_mach_protocol_stash",
        "machine_mach_research_terminal",
        "machine_mach_robotics_bay",
        "machine_mach_rotary_drill",
        "machine_mach_steam_geothermal",
        "machine_mach_waterwheel_gen",
        "machine_ore_crusher",
        "machine_oscilloscope_field_console",
        "machine_thermal_smelter",
        "machine_waterwheel_gen",
        "machine_waterwheel_generator",
    };

    /** machine key -> authored workspace screen id. */
    private static final Map<String, String> SCREEN_BY_KEY = new HashMap<>();

    static {
        for (String id : SCREEN_IDS) {
            SCREEN_BY_KEY.put(id.substring("machine_".length()), id);
        }
    }

    // R28 W1 F9: the dead public screenId lookup was removed (zero callers
    // across the tree - the W1 audit's dead-API finding). SCREEN_BY_KEY stays:
    // bind()'s registration check (SCREEN_BY_KEY.containsKey) is live.

    // ---- per-workspace state ---------------------------------------------------
    private static String currentKey = "";
    /** signature of the last published machine.metrics row list. */
    private static String metricsSig = "";
    /** machine key -> block id (BlockRegistry lookups are not free). */
    private static final Map<String, Integer> BLOCK_ID_BY_KEY = new HashMap<>();

    /** The machine key of the open workspace ("" when closed). */
    public static String currentMachine() {
        return currentKey;
    }

    /** The game opens a machine workspace: track WHICH machine is on screen.
     * The host still owns document show/hide (the "machine" doc); this only
     * records the workspace identity and drops the cached row signature. */
    public static void open(String machineKey) {
        String key = machineKey == null ? "" : machineKey;
        if (!key.equals(currentKey)) {
            currentKey = key;
            metricsSig = "";
        }
    }

    /** The workspace closed: stop tracking a machine (telemetry stops updating). */
    public static void close() {
        if (!currentKey.isEmpty() || !metricsSig.isEmpty()) {
            currentKey = "";
            metricsSig = "";
        }
    }

    // ---- view-model helper (change-detected writes only) ----------------------
    private static void setIfChanged(String path, Object v) {
        Object cur = KitDocument.MODEL.get(path);
        String s = String.valueOf(v);
        if (cur == null || !s.equals(String.valueOf(cur))) {
            KitDocument.MODEL.set(path, v);
        }
    }

    // =========================================================================
    // per-frame bind (the host calls this while the machine document is open)
    // =========================================================================

    /**
     * Refreshes every "machine.*" model path from the live engine state.
     * Allocation-light: scalars go through the change-detected guard and the
     * metric row list is rebuilt only when its signature string changes.
     */
    public static void bind(String machineKey) {
        String key = machineKey == null ? "" : machineKey;
        open(key);
        boolean registered = SCREEN_BY_KEY.containsKey(key);

        setIfChanged("machine.key", key);
        // the engine state is read/auto-driven: there are no interactive
        // machine controls behind this document (honesty law, see class doc)
        setIfChanged("machine.readOnly", 1);

        Live v = registered ? resolve(key) : new Live();
        ElectricalSystem.MachineDef def = v.def;
        ElectricalSystem.MachineState state = v.state;
        MachineEntity entity = v.entity;

        // identity: the authoritative block display name (the same resolver
        // the legacy machine HUD used); the key verbatim when there is none
        setIfChanged("machine.title", titleOf(key));

        // status: real engine states only. NO POWER / BROWNOUT / RUNNING /
        // IDLE map the powered-cell, grid-brownout and active-recipe state;
        // OVERHEAT / ARC OVERLOAD are the canonical BlockEntity shutdowns
        // (furnace >1400 C, 60-tick arc surge); STANDBY means no live
        // telemetry for this workspace. (The legacy HUD passed a quirked
        // boolean into setStatusCode and showed BROWNOUT for powered idle
        // machines - not replicated.)
        String status;
        if (!registered) {
            status = "UNREGISTERED";
        } else if (entity != null && entity.overheatTicks > 0) {
            status = "OVERHEAT";
        } else if (entity != null && entity.overloadTicks > 0) {
            status = "ARC OVERLOAD";
        } else if (!v.livePos) {
            status = "STANDBY";
        } else if (!v.powered) {
            status = "NO POWER";
        } else if (v.grid.brownout) {
            status = "BROWNOUT";
        } else if (state != null && state.active != null) {
            status = "RUNNING";
        } else {
            status = "IDLE";
        }
        setIfChanged("machine.statusLabel", status);
        setIfChanged("machine.hasPower", v.livePos && v.powered ? 1 : 0);

        // watts: the def rating for loads; for LIVE sources the actual supply
        // figure the grid solver uses (camp transformer watts / head x
        // wattsPerHead for hydro) instead of the def's zero
        boolean source = v.livePos && v.grid != null && v.grid.isSource(v.blockId);
        float watts = liveWatts(v, def, source);
        String wattsShort = String.format(Locale.ROOT, "%.0f W", (double) watts);
        setIfChanged("machine.wattsLabel", wattsShort);

        // grid saturation 0..1: the live network ratio (powerSat =
        // min(1, delivered/demand) - the per-network brownout figure)
        float gridRatio = v.grid != null ? v.grid.powerSat : 0.0F;
        setIfChanged("machine.gridRatio", gridRatio);

        // the running program + cycle progress from the hot buffers
        String recipe = "NO PROGRAM";
        float progress01 = 0.0F;
        if (state != null && state.active != null) {
            ElectricalSystem.Recipe r = state.active;
            recipe = itemKeyLabel(r.inKey) + (r.inCount > 1 ? " x" + r.inCount : "")
                + " -> " + itemKeyLabel(r.outKey) + (r.outCount > 1 ? " x" + r.outCount : "");
            progress01 = Math.clamp((float) state.progress / (float) Math.max(1, r.ticks), 0.0F, 1.0F);
        }
        setIfChanged("machine.recipe", recipe);
        setIfChanged("machine.progress01", progress01);

        // in/out buffers (item name + count, "EMPTY" when nothing buffered)
        setIfChanged("machine.slotIn", slotLabel(state, true));
        setIfChanged("machine.slotOut", slotLabel(state, false));

        // furnace thermals: only machines the ProcessRunner actually heats
        // (blast_furnace / mach_blast_furnace / thermal_smelter) expose a
        // temperature; every other machine stays cleared
        boolean furnace = ProcessRunner.isFurnace(key);
        float heat01 = 0.0F;
        String tempLabel = "";
        if (furnace && entity != null) {
            heat01 = ProcessRunner.furnaceHeatFraction(entity);
            tempLabel = (int) Math.round(entity.tempC) + " C";
        }
        setIfChanged("machine.tempLabel", tempLabel);
        setIfChanged("machine.heat01", heat01);

        // night-debt contribution (the machine's kW draw - the same figure the
        // legacy night-debt badge showed); sources and zero-draw machines hide it
        setIfChanged("machine.nightDebtLabel",
            def != null && def.watts > 0
                ? String.format(Locale.ROOT, "%.1f kW DEBT", def.watts / 1000.0)
                : "");

        // the def's hint / TODO(bible) text
        setIfChanged("machine.notes", def != null ? def.hint : "");

        // ---- metric instruments (rebuilt only when a displayed value changes) --
        String gridShort = String.format(Locale.ROOT, "%.2f", (double) gridRatio);
        String thermalShort = furnace && entity != null
            ? String.format(Locale.ROOT, "%.2f", (double) heat01) : "";
        String tierShort = entity != null && entity.isCanon() ? "MK " + entity.tier : "";
        String sig = (registered ? "R|" : "U|") + key + '|' + wattsShort + '|'
            + gridShort + '|' + thermalShort + '|' + tierShort;
        if (!sig.equals(metricsSig)) {
            metricsSig = sig;
            List<Map<String, Object>> rows = new ArrayList<>(4);
            if (!registered) {
                rows.add(row("STATUS", "UNREGISTERED WORKSPACE", "UNREGISTERED WORKSPACE"));
            } else {
                rows.add(row(wattsRowLabel(key), Float.valueOf(watts), wattsShort));
                rows.add(row("GRID LOAD", Float.valueOf(gridRatio), gridShort));
                if (!thermalShort.isEmpty()) {
                    rows.add(row("THERMAL", Float.valueOf(heat01), thermalShort));
                }
                if (!tierShort.isEmpty()) {
                    rows.add(row("TIER", tierShort, tierShort));
                }
            }
            KitDocument.MODEL.set("machine.metrics", rows);
        }
    }

    // =========================================================================
    // live-state resolution (all sources are the real engine objects)
    // =========================================================================

    /** The engine state slices a workspace binds from. Every field may be
     * null / false when there is no live world or no machine at the tracked
     * position - the bind pass then publishes its honest STANDBY. */
    private static final class Live {
        bf.world.World world;
        ElectricalSystem grid;
        ElectricalSystem.MachineDef def;
        ElectricalSystem.MachineState state;
        MachineEntity entity;
        boolean livePos;
        boolean powered;
        int blockId;
        int x;
        int y;
        int z;
    }

    private static Live resolve(String key) {
        Live v = new Live();
        KitApp.Services s = Ui.services();
        if (s == null) return v;
        bf.entity.Player p = s.player();
        if (p == null) return v;
        bf.world.World w = p.world();
        if (w == null || w.electrical == null) return v;
        v.world = w;
        v.grid = w.electrical;
        v.def = v.grid.machineDefs().get(key);
        bf.game.GameState st = s.state();
        if (st == null) return v;
        v.x = st.machineX;
        v.y = st.machineY;
        v.z = st.machineZ;
        int wantId = blockIdOf(key);
        v.blockId = w.getBlock(v.x, v.y, v.z);
        v.livePos = wantId > 0 && v.blockId == wantId;
        if (v.livePos) {
            v.state = v.grid.machineState.get(ElectricalSystem.key(v.x, v.y, v.z));
            v.powered = v.grid.isCellEnergized(v.x, v.y, v.z);
            if (v.def != null) {
                // the canonical BlockEntity - the cold path MachineEntity's
                // own doc hands to the UI (tiers, temp, shutdowns)
                v.entity = v.grid.machineEntityAt(v.x, v.y, v.z);
            }
        }
        return v;
    }

    /** The machine's live watt figure: the def rating for loads; for live
     * sources the exact supply term the grid solver uses. */
    private static float liveWatts(Live v, ElectricalSystem.MachineDef def, boolean source) {
        if (source && v.grid != null) {
            if (v.blockId == v.grid.campTransformerId) {
                return v.grid.campTransformerWatts;
            }
            int head = v.world.fluid.getHeadPressure(v.x, v.y + 1, v.z);
            return head > 0 ? head * v.grid.wattsPerHead : 0.0F;
        }
        return def != null ? def.watts : 0;
    }

    // =========================================================================
    // label helpers
    // =========================================================================

    /** watts row label: sources report OUTPUT, relays report line flow
     * (FLOW / LINE), everything else reports its DRAW (design identity). */
    private static final Set<String> OUTPUT_LABEL_KEYS = Set.of(
        "dynamo_core", "camp_transformer_box", "mach_waterwheel_gen",
        "waterwheel_gen", "waterwheel_generator", "mach_steam_geothermal",
        "mach_optical_relay_solar", "mach_aether_reactor");

    private static String wattsRowLabel(String key) {
        if ("catenary_power_pylon".equals(key)) return "FLOW";
        if ("mach_hv_relay_transformer".equals(key)) return "LINE";
        return OUTPUT_LABEL_KEYS.contains(key) ? "OUTPUT" : "DRAW";
    }

    /** the authoritative block display name (the legacy machine HUD resolver);
     * the key verbatim when the registry has no such block. */
    private static String titleOf(String key) {
        int id = blockIdOf(key);
        if (id > 0) {
            String n = Blocks.name(id);
            if (n != null && !n.isEmpty() && !"?".equals(n)) {
                return n.toUpperCase(Locale.ROOT);
            }
        }
        return key;
    }

    private static int blockIdOf(String key) {
        Integer cached = BLOCK_ID_BY_KEY.get(key);
        if (cached != null) return cached;
        int id;
        try {
            id = BlockRegistry.get().id(key);
        } catch (Throwable t) {
            return 0; // registries not booted (headless harness) - do not cache
        }
        BLOCK_ID_BY_KEY.put(key, id);
        return id;
    }

    /** item display name for a registry key (mirrors the legacy HUD resolver);
     * falls back to the humanized key when the item is not registered. */
    private static String itemKeyName(String key) {
        if (key == null || key.isEmpty()) return "?";
        int id = ItemRegistry.get().resolve(key);
        return id > 0 ? ItemRegistry.get().name(id) : key.replace('_', ' ');
    }

    private static String itemKeyLabel(String key) {
        return itemKeyName(key).toUpperCase(Locale.ROOT);
    }

    private static String slotLabel(ElectricalSystem.MachineState state, boolean in) {
        if (state == null) return "EMPTY";
        if (in) {
            return state.inCount > 0 ? itemKeyName(state.inKey) + " x" + state.inCount : "EMPTY";
        }
        return state.outCount > 0 ? itemKeyName(state.outKey) + " x" + state.outCount : "EMPTY";
    }

    // =========================================================================
    // metric row packing
    // =========================================================================

    /**
     * One metric instrument row. The RmlUi host packs list rows with
     * s0 = label, s1 = count|short|qty|key and f0 = progress|value|dur, so the
     * row carries the display string in "short" (-> s1, what machine.rml binds
     * into st-metric-value) and the numeric figure in "value" (-> f0) with
     * "label" (-> s0) as the microlabel.
     */
    private static Map<String, Object> row(String label, Object value, String shortText) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", label);
        m.put("value", value);
        m.put("short", shortText);
        return m;
    }
}
