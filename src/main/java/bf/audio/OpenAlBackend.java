package bf.audio;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.HashMap;
import java.util.Map;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.system.MemoryUtil;

public final class OpenAlBackend implements AudioBus.Backend {
   private long device;
   private long context;
   private boolean ok;
   private final Map<String, Integer> buffers = new HashMap<>();
   private int[] sources = new int[28];
   private int cursor;
   private double lx;
   private double ly;
   private double lz;
   public int playsDispatched;
   public int buffersCreated;
   public volatile String deviceName = "uninitialized";
   private static final int MAX_SOURCES = 28;
   /** v5.6.2: source index 27 is reserved for the looping weather ambience bed */
   private static final int ONE_SHOT_SOURCES = 27;
   private static final int WEATHER_SOURCE = 27;

   public synchronized boolean init() {
      if (this.ok) {
         return true;
      } else {
         try {
            this.device = ALC10.alcOpenDevice((ByteBuffer)null);
            if (this.device == 0L) {
               this.device = ALC10.alcOpenDevice(ascii("OpenAL Soft"));
            }

            if (this.device == 0L) {
               this.device = ALC10.alcOpenDevice(ascii("null"));
            }

            if (this.device == 0L) {
               return this.fail("no OpenAL device");
            } else {
               ALCCapabilities var1 = ALC.createCapabilities(this.device);
               this.context = ALC10.alcCreateContext(this.device, (IntBuffer)null);
               if (this.context != 0L && ALC10.alcMakeContextCurrent(this.context)) {
                  AL.createCapabilities(var1);
                  AL10.alDistanceModel(0);
                  IntBuffer var2 = MemoryUtil.memAllocInt(28);

                  try {
                     AL10.alGenSources(var2);
                     var2.get(0, this.sources);
                  } finally {
                     MemoryUtil.memFree(var2);
                  }

                  AL10.alListener3f(4100, 0.0F, 0.0F, 0.0F);
                  AL10.alListenerf(4106, 1.0F);
                  this.deviceName = this.queryDeviceName();
                  this.ok = true;
                  System.out.println("[audio] OpenAL ready: " + this.deviceName + " (sources=28, renderer=" + AL10.alGetString(45059) + ")");
                  return true;
               } else {
                  return this.fail("context");
               }
            }
         } catch (Throwable var7) {
            return this.fail(String.valueOf(var7));
         }
      }
   }

   private boolean fail(String var1) {
      System.out.println("[audio] OpenAL unavailable (" + var1 + ") - audio stays silent this session");
      this.shutdown();
      return false;
   }

   private static ByteBuffer ascii(String var0) {
      ByteBuffer var1 = ByteBuffer.allocateDirect(var0.length() + 1);

      for (int var2 = 0; var2 < var0.length(); var2++) {
         var1.put((byte)var0.charAt(var2));
      }

      var1.put((byte)0);
      var1.flip();
      return var1;
   }

   private String queryDeviceName() {
      try {
         String var1 = ALC10.alcGetString(this.device, 4115);
         if (var1 == null || var1.isEmpty()) {
            var1 = ALC10.alcGetString(this.device, 4101);
         }

         return var1 != null && !var1.isEmpty() ? var1 : "default device";
      } catch (Throwable var2) {
         return "default device";
      }
   }

   public boolean ok() {
      return this.ok;
   }

   private synchronized int bufferFor(String var1) {
      Integer var2 = this.buffers.get(var1);
      if (var2 != null) {
         return var2;
      } else if (!this.ok) {
         return 0;
      } else {
         try {
            short[] var3 = Synth.render(var1);
            int var4 = AL10.alGenBuffers();
            ShortBuffer var5 = MemoryUtil.memAllocShort(var3.length);

            try {
               var5.put(var3).flip();
               AL10.alBufferData(var4, 4353, var5, 22050);
            } finally {
               MemoryUtil.memFree(var5);
            }

            this.buffers.put(var1, var4);
            this.buffersCreated++;
            return var4;
         } catch (Throwable var10) {
            System.out.println("[audio] buffer '" + var1 + "' failed: " + var10);
            return 0;
         }
      }
   }

   @Override
   public void play(
      String var1,
      double var2,
      double var4,
      double var6,
      float var8,
      float var9,
      float var10,
      int var11,
      Double var12,
      Double var13,
      Double var14,
      boolean var15
   ) {
      if (this.ok) {
         int var16 = this.bufferFor(var1);
         if (var16 != 0) {
            try {
               double var17 = var2;
               double var19 = var4;
               double var21 = var6;
               if (var12 != null && var13 != null && var14 != null) {
                  var17 = var12;
                  var19 = var13;
                  var21 = var14;
               }

               int var23 = this.sources[this.cursor];
               this.cursor = (this.cursor + 1) % ONE_SHOT_SOURCES;
               AL10.alSourceStop(var23);
               AL10.alSourcei(var23, 4105, var16);
               double var24 = var17 - this.lx;
               double var26 = var19 - this.ly;
               double var28 = var21 - this.lz;
               double var30 = Math.sqrt(var24 * var24 + var26 * var26 + var28 * var28);
               double var32 = 1.0 / (1.0 + var30 * 0.16);
               double var34 = Math.exp((double)(-Math.max(0.0F, var10)) * 0.45);
               AL10.alSourcei(var23, 514, 0);
               AL10.alSource3f(var23, 4100, (float)var17, (float)var19, (float)var21);
               AL10.alSourcef(var23, 4099, Math.max(0.05F, Math.min(4.0F, var8)));
               AL10.alSourcef(var23, 4106, (float)Math.min(1.0, (double)var9 * var32 * var34));
               AL10.alSourcePlay(var23);
               this.playsDispatched++;
            } catch (Throwable var36) {
            }
         }
      }
   }

   @Override
   public synchronized void updateListener(double var1, double var3, double var5) {
      if (this.ok) {
         this.lx = var1;
         this.ly = var3;
         this.lz = var5;

         try {
            AL10.alListener3f(4100, (float)var1, (float)var3, (float)var5);
         } catch (Throwable var8) {
         }
      }
   }

   @Override
   public synchronized void setMaster(float var1) {
      if (this.ok) {
         try {
            AL10.alListenerf(4106, Math.max(0.0F, Math.min(1.0F, var1)));
         } catch (Throwable var3) {
         }
      }
   }

   /** v5.6.2: looping weather bed on the reserved source; null id stops it. */
   @Override
   public synchronized void setWeatherLoop(String var1, float var2) {
      if (this.ok) {
         try {
            int var3 = this.sources[WEATHER_SOURCE];
            if (var1 == null || var2 <= 0.005F) {
               AL10.alSourceStop(var3);
            } else {
               int var4 = this.bufferFor(var1);
               if (var4 != 0) {
                  if (AL10.alGetSourcei(var3, 4105) != var4) {
                     AL10.alSourceStop(var3);
                     AL10.alSourcei(var3, 4105, var4);
                     AL10.alSourcei(var3, 4103, 1);
                     AL10.alSourcei(var3, 514, 1);
                     AL10.alSource3f(var3, 4100, 0.0F, 0.0F, 0.0F);
                     AL10.alSourcef(var3, 4099, 1.0F);
                     AL10.alSourcePlay(var3);
                  }

                  AL10.alSourcef(var3, 4106, Math.max(0.0F, Math.min(1.0F, var2)));
               }
            }
         } catch (Throwable var5) {
         }
      }
   }

   public synchronized void shutdown() {
      try {
         if (this.sources.length > 0 && this.ok) {
            for (int var4 : this.sources) {
               AL10.alSourceStop(var4);
            }

            IntBuffer var16 = MemoryUtil.memAllocInt(this.sources.length);

            try {
               var16.put(0, this.sources);
               AL10.alDeleteSources(var16);
            } finally {
               MemoryUtil.memFree(var16);
            }
         }

         if (!this.buffers.isEmpty()) {
            for (int var18 : this.buffers.values()) {
               AL10.alDeleteBuffers(var18);
            }
         }

         this.buffers.clear();
         if (this.context != 0L) {
            ALC10.alcMakeContextCurrent(0L);
            ALC10.alcDestroyContext(this.context);
            this.context = 0L;
         }

         if (this.device != 0L) {
            ALC10.alcCloseDevice(this.device);
            this.device = 0L;
         }
      } catch (Throwable var14) {
      } finally {
         this.ok = false;
      }
   }

   public int playingCount() {
      if (!this.ok) {
         return 0;
      } else {
         int var1 = 0;

         for (int var5 : this.sources) {
            if (AL10.alGetSourcei(var5, 4112) == 4114) {
               var1++;
            }
         }

         return var1;
      }
   }
}
