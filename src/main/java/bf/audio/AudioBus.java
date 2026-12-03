package bf.audio;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * STRATA Phase 8: the sound EVENT ROUTING bus of the Sound Physics
 * architecture - anti-repetition pools, pitch/gain randomization, underwater
 * + enclosure ambience state and the CA-water flow coupling - all computed
 * physics-side and handed to a pluggable Backend.
 *
 * The shipped default backend is SILENT: the local LWJGL jar set carries no
 * org.lwjgl:lwjgl-openal artifact, so the OpenAL Soft EFX/HRTF output layer
 * is a drop-in Backend implementation away (see PHASE8_HANDOFF.md for the
 * exact wiring: 4 EAXReverb aux slots + AL_FILTER_LOWPASS muffling + HRTF).
 * Everything the backend needs (occlusion sums, reverb slot, centroid,
 * flow-speed audio) is computed here, real and headless-testable.
 */
public final class AudioBus {

    /** Pluggable audio output layer. */
    public interface Backend {
        /** Plays one spatial sound event with the computed acoustic parameters. */
        void play(String sample, double x, double y, double z,
                  float pitch, float gain,
                  float occlusionSum, int reverbSlot,
                  Double centroidX, Double centroidY, Double centroidZ,
                  boolean underwater);

        /** G1.5: per-frame listener position push (spatialization). */
        default void updateListener(double x, double y, double z) { }

        /** G1.5: master volume lands here (OpenAL listener gain). */
        default void setMaster(float v) { }
    }

    /** No-op backend (default until lwjgl-openal joins the dependency set). */
    public static final class SilentBackend implements Backend {
        public int played;
        @Override public void play(String sample, double x, double y, double z,
                                   float pitch, float gain, float occlusionSum, int reverbSlot,
                                   Double cx, Double cy, Double cz, boolean underwater) {
            played++;
        }
    }

    /** One sound event kind: round-robin clip pool + variance bounds. */
    private static final class SoundKind {
        final String[] clips;
        int next;
        String last;
        SoundKind(String... clips) { this.clips = clips; }
    }

    private final Map<String, SoundKind> kinds = new HashMap<>();
    private Backend backend = new SilentBackend();
    public boolean debug;
    /** PART 3: master volume 0..1 for the settings AUDIO tab (default 100%).
     *  G1.5: applied at the OUTPUT layer (OpenAL listener gain) so it costs
     *  nothing per-event; the bus no longer multiplies it into every event. */
    public volatile float masterGain = 1f;
    /** G1.5: bus-side dispatch counter (same number the old silent backend
     *  counted; nonzero buffer plays are proven by the synth checks). */
    public int dispatched;

    public void setBackend(Backend b) { if (b != null) backend = b; }
    public Backend backend() { return backend; }
    public int eventsPlayed() { return dispatched; }

    /** Registers a clip pool for one sound event (anti-repetition round-robin). */
    public void register(String event, String... clips) {
        kinds.put(event, new SoundKind(clips));
    }

    /**
     * Fires one spatial sound event: randomized pitch (0.92..1.08) + gain
     *     (±10%), never the same raw clip twice in a row, and the acoustic
     *     parameters computed by {@link Acoustics} (direct occlusion DDA,
     *     reverb slot, diffraction centroid) handed to the backend.
     *  Sprint 3A: an UNDERWATER listener muffle path - the CPU-side stand-in
     *     for the EFX low-pass filter (pitch and gain dip + the underwater flag
     *     already rides the backend contract, so the OpenAL drop-in inherits
     *     the same behavior).
     */
    public void play(bf.world.World w, String event, double x, double y, double z) {
        play(w, event, x, y, z, 1f);
    }

    /**
     * Fires one spatial sound event with an explicit gain multiplier
     * (kinetic impacts scale with log(1 + E_impact), creaks escalate 0.6..1.4).
     */
    public void play(bf.world.World w, String event, double x, double y, double z, float gainMult) {
        // ---- G5.4: WATER SFX RATE LIMITING ----
        // 8x8x8 m spatial buckets with a 350 ms per-bucket cooldown + a global
        // max of 3 concurrent water voices: a flooded basin or a long waterfall
        // can no longer machine-gun splash/footstep_water cues every frame.
        if (isWaterEvent(event) && !waterSfxAllowed(event, x, y, z)) return;
        SoundKind k = kinds.get(event);
        String sample = event;
        if (k != null && k.clips.length > 0) {
            if (k.clips.length > 1 && k.clips[(k.next) % k.clips.length].equals(k.last)) k.next++;
            sample = k.clips[k.next++ % k.clips.length];
            k.last = sample;
        }
        var p = Acoustics.probe(w, x, y, z, listenerX, listenerY, listenerZ);
        boolean underwater = underwaterListener;
        float pitch = 0.92f + (float) ThreadLocalRandom.current().nextDouble() * 0.16f;
        float gain = 0.90f + (float) ThreadLocalRandom.current().nextDouble() * 0.20f;
        // ---- Sprint 3A: underwater low-pass muffle (listener submerged) ----
        if (underwater) {
            pitch *= 0.82f;          // low-pass stand-in: duller + softer
            gain *= 0.55f;
        }
        gain *= gainMult;
        Double cX = p.directBlocked ? p.centroidX : null;
        Double cY = p.directBlocked ? p.centroidY : null;
        Double cZ = p.directBlocked ? p.centroidZ : null;
        dispatched++;
        backend.play(sample, x, y, z, pitch, gain, p.directOcclusion, p.slot, cX, cY, cZ, underwater);
    }

    // ---- G5.4: water SFX rate limiting state ----
    /** Last play time (ms) per 8x8x8 m bucket key. */
    private final HashMap<Long, Long> waterSfxBucketCd = new HashMap<>();
    /** Recent water voice start times (ms) - max 3 concurrent within the window. */
    private final java.util.ArrayDeque<Long> waterVoiceTimes = new java.util.ArrayDeque<>();
    /** Telemetry: water cues dropped by the limiter (tests + /sounddebug). */
    public int waterSfxDropped;

    private static boolean isWaterEvent(String event) {
        String e = event == null ? "" : event.toLowerCase();
        return e.contains("splash") || e.contains("footstep_water") || e.equals("water");
    }

    /** Bucket cooldown (350 ms) + global water polyphony cap (3 voices). */
    private boolean waterSfxAllowed(String event, double x, double y, double z) {
        long now = System.currentTimeMillis();
        long bucket = ((long) Math.floor(x / 8) << 40) ^ ((long) Math.floor(y / 8) << 20) ^ (long) Math.floor(z / 8);
        Long last = waterSfxBucketCd.get(bucket);
        if (last != null && now - last < 350) { waterSfxDropped++; return false; }
        while (!waterVoiceTimes.isEmpty() && now - waterVoiceTimes.peekFirst() > 350) waterVoiceTimes.pollFirst();
        if (waterVoiceTimes.size() >= 3) { waterSfxDropped++; return false; }
        waterSfxBucketCd.put(bucket, now);
        waterVoiceTimes.addLast(now);
        return true;
    }

    // ---- listener + environmental state (set by the game loop each frame) ----
    public double listenerX, listenerY, listenerZ;
    public boolean underwaterListener;

    /** Live ambient stems crossfade state (surface wind / room / cavern /
     *  drips) computed from sky visibility + depth around the listener. */
    public float[] ambientMix = new float[4];

    public void updateListener(bf.world.World w, double x, double y, double z) {
        listenerX = x; listenerY = y; listenerZ = z;
        backend.updateListener(x, y, z);   // G1.5: positional output layer
        backend.setMaster(masterGain);     // G1.5: master volume -> listener gain
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        int in = w.getBlock(bx, by, bz);
        underwaterListener = in > 0 && bf.game.Blocks.liquid(in);
        int sky = w.getSky(bx, by + 1, bz);
        boolean open = sky >= 12;
        // seamless crossfade targets (updated ~4 Hz by the caller)
        ambientMix[0] = open ? 1f : 0f;              // surface wind
        ambientMix[1] = (!open && by > 40) ? 1f : 0f;   // interior room tone
        ambientMix[2] = by < 40 ? 1f : 0f;             // subterranean drone
        ambientMix[3] = by < 30 ? 0.6f : 0f;           // cavern water drips
    }

    /** Phase 8 CA water audio coupling: nearest flow speed around the player
     *  scaled to a 0..1 rushing intensity (calm lapping -> waterfall roar). */
    public float waterRush(bf.world.World w) {
        float best = 0;
        int bx = (int) Math.floor(listenerX), by = (int) Math.floor(listenerY), bz = (int) Math.floor(listenerZ);
        for (int dx = -4; dx <= 4; dx += 2)
            for (int dy = -3; dy <= 3; dy += 2)
                for (int dz = -4; dz <= 4; dz += 2) {
                    float s = w.fluid.getFlowSpeed(bx + dx, by + dy, bz + dz);
                    best = Math.max(best, s);
                }
        return Math.min(1f, best / 7f);
    }

    /** Debug overlay lines for /sounddebug. */
    public List<String> debugLines(bf.world.World w) {
        List<String> out = new ArrayList<>(Acoustics.debugReport(w, listenerX, listenerY, listenerZ));
        out.add("  bus: eventsPlayed=" + eventsPlayed() + " kinds=" + kinds.size()
                + " underwater=" + underwaterListener);
        out.add("  water rush=" + String.format("%.2f", waterRush(w)));
        out.add("  ambient: wind=" + ambientMix[0] + " room=" + ambientMix[1]
                + " drone=" + ambientMix[2] + " drips=" + ambientMix[3]);
        return out;
    }
}
