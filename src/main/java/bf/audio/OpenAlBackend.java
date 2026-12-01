package bf.audio;

import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALCCapabilities;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.openal.AL10.*;
import static org.lwjgl.openal.ALC10.*;

/**
 * STRATA G1.5: the REAL OpenAL output backend for {@link AudioBus}.
 *
 * Opens an OpenAL Soft device + context at startup, synthesizes every
 * registered clip through {@link Synth} into AL buffers, and plays spatial
 * events through a round-robin source pool with manual distance attenuation
 * + occlusion gain (the distance model is AL_NONE so the bus's own computed
 * gain stays authoritative). The diffraction centroid becomes the source
 * position when the direct ray is blocked, so sounds localize to the doorway
 * they leak through.
 *
 * Failure of ANY AL step degrades to one log line + the SilentBackend - the
 * game runs exactly as before (headless sandboxes, machines without audio).
 */
public final class OpenAlBackend implements AudioBus.Backend {

    private long device;
    private long context;
    private boolean ok;

    private final Map<String, Integer> buffers = new HashMap<>();

    private int[] sources = new int[MAX_SOURCES];
    private int cursor;

    /** Listener mirror (the game pushes it per-frame). */
    private double lx, ly, lz;

    /** Diagnostics for tests + /sounddebug. */
    public int playsDispatched, buffersCreated;
    public volatile String deviceName = "uninitialized";

    private static final int MAX_SOURCES = 28;

    /** Tries default device -> "OpenAL Soft" -> null-device. Returns success. */
    public synchronized boolean init() {
        if (ok) return true;
        try {
            device = alcOpenDevice((ByteBuffer) null);
            if (device == 0L) device = alcOpenDevice(ascii("OpenAL Soft"));
            if (device == 0L) device = alcOpenDevice(ascii("null"));   // OpenAL Soft null output
            if (device == 0L) return fail("no OpenAL device");
            ALCCapabilities dcaps = ALC.createCapabilities(device);
            context = alcCreateContext(device, (IntBuffer) null);
            if (context == 0L || !alcMakeContextCurrent(context)) return fail("context");
            AL.createCapabilities(dcaps);
            alDistanceModel(AL10.AL_NONE);     // the bus already computes gain
            IntBuffer srcBuf = org.lwjgl.system.MemoryUtil.memAllocInt(MAX_SOURCES);
            try {
                alGenSources(srcBuf);
                srcBuf.get(0, sources);
            } finally {
                org.lwjgl.system.MemoryUtil.memFree(srcBuf);
            }
            // listener defaults: position is pushed per-frame by the game
            alListener3f(AL_POSITION, 0f, 0f, 0f);
            alListenerf(AL_GAIN, 1f);
            deviceName = queryDeviceName();
            ok = true;
            System.out.println("[audio] OpenAL ready: " + deviceName
                    + " (sources=" + MAX_SOURCES + ", renderer=" + alGetString(AL_RENDERER) + ")");
            return true;
        } catch (Throwable t) {
            return fail(String.valueOf(t));
        }
    }

    private boolean fail(String why) {
        System.out.println("[audio] OpenAL unavailable (" + why + ") - audio stays silent this session");
        shutdown();
        return false;
    }

    private static ByteBuffer ascii(String s) {
        ByteBuffer b = ByteBuffer.allocateDirect(s.length() + 1);
        for (int i = 0; i < s.length(); i++) b.put((byte) s.charAt(i));
        b.put((byte) 0);
        b.flip();
        return b;
    }

    private String queryDeviceName() {
        try {
            String r = alcGetString(device, org.lwjgl.openal.ALC11.ALC_ALL_DEVICES_SPECIFIER);
            if (r == null || r.isEmpty()) r = alcGetString(device, ALC_DEVICE_SPECIFIER);
            return r == null || r.isEmpty() ? "default device" : r;
        } catch (Throwable t) {
            return "default device";
        }
    }

    public boolean ok() { return ok; }

    /** Lazily synthesizes + uploads one clip; 0 when AL is down. */
    private synchronized int bufferFor(String sample) {
        Integer got = buffers.get(sample);
        if (got != null) return got;
        if (!ok) return 0;
        try {
            short[] pcm = Synth.render(sample);
            int buf = alGenBuffers();
            ShortBuffer data = org.lwjgl.system.MemoryUtil.memAllocShort(pcm.length);
            try {
                data.put(pcm).flip();
                alBufferData(buf, AL10.AL_FORMAT_MONO16, data, Synth.RATE);
            } finally {
                org.lwjgl.system.MemoryUtil.memFree(data);
            }
            buffers.put(sample, buf);
            buffersCreated++;
            return buf;
        } catch (Throwable t) {
            System.out.println("[audio] buffer '" + sample + "' failed: " + t);
            return 0;
        }
    }

    // ------------------------------------------------------------------ AudioBus.Backend

    @Override
    public void play(String sample, double x, double y, double z,
                     float pitch, float gain,
                     float occlusionSum, int reverbSlot,
                     Double centroidX, Double centroidY, Double centroidZ,
                     boolean underwater) {
        if (!ok) return;
        int buf = bufferFor(sample);
        if (buf == 0) return;
        try {
            // source position: the diffraction centroid when the direct ray is
            // blocked (the sound leaks from the doorway, not the wall)
            double px = x, py = y, pz = z;
            if (centroidX != null && centroidY != null && centroidZ != null) {
                px = centroidX; py = centroidY; pz = centroidZ;
            }
            // round-robin source; stop any in-flight playback on it
            int src = sources[cursor];
            cursor = (cursor + 1) % MAX_SOURCES;
            alSourceStop(src);
            alSourcei(src, AL_BUFFER, buf);
            // manual distance attenuation (AL_NONE model) + occlusion muffle -
            // the bus's gain already carries pitch-randomization, gainMult and
            // the underwater stand-in
            double dx = px - lx, dy = py - ly, dz = pz - lz;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double att = 1.0 / (1.0 + dist * 0.16);
            double occ = Math.exp(-Math.max(0f, occlusionSum) * 0.45);
            alSourcei(src, AL_SOURCE_RELATIVE, AL10.AL_FALSE);
            alSource3f(src, AL_POSITION, (float) px, (float) py, (float) pz);
            alSourcef(src, AL_PITCH, Math.max(0.05f, Math.min(4f, pitch)));
            alSourcef(src, AL_GAIN, (float) Math.min(1.0, gain * att * occ));
            alSourcePlay(src);
            playsDispatched++;
        } catch (Throwable t) {
            // one bad event must never take the game down
        }
    }

    /** Per-frame listener push (position). */
    public synchronized void updateListener(double x, double y, double z) {
        if (!ok) return;
        lx = x; ly = y; lz = z;
        try {
            alListener3f(AL_POSITION, (float) x, (float) y, (float) z);
        } catch (Throwable ignored) { }
    }

    /** G1.5 MASTER VOLUME: the settings slider lands here (alListenerf). */
    public synchronized void setMaster(float v) {
        if (!ok) return;
        try {
            alListenerf(AL_GAIN, Math.max(0f, Math.min(1f, v)));
        } catch (Throwable ignored) { }
    }

    public synchronized void shutdown() {
        try {
            if (sources.length > 0 && ok) {
                for (int s : sources) alSourceStop(s);
                IntBuffer sb = org.lwjgl.system.MemoryUtil.memAllocInt(sources.length);
                try { sb.put(0, sources); alDeleteSources(sb); }
                finally { org.lwjgl.system.MemoryUtil.memFree(sb); }
            }
            if (!buffers.isEmpty()) {
                for (int b : buffers.values()) alDeleteBuffers(b);
            }
            buffers.clear();
            if (context != 0L) {
                alcMakeContextCurrent(0L);
                alcDestroyContext(context);
                context = 0L;
            }
            if (device != 0L) {
                alcCloseDevice(device);
                device = 0L;
            }
        } catch (Throwable ignored) {
        } finally {
            ok = false;
        }
    }

    /** Number of currently playing sources (diagnostics/tests). */
    public int playingCount() {
        if (!ok) return 0;
        int n = 0;
        for (int s : sources) {
            if (alGetSourcei(s, AL_SOURCE_STATE) == AL10.AL_PLAYING) n++;
        }
        return n;
    }
}
