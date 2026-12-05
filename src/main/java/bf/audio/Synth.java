package bf.audio;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

public final class Synth {
   public static final int RATE = 22050;
   private static final Map<String, short[]> CACHE = new HashMap<>();

   public static short[] render(String var0) {
      synchronized (CACHE) {
         short[] var2 = CACHE.get(var0);
         if (var2 != null) {
            return var2;
         } else {
            short[] var3 = synthesize(var0);
            if (var3 == null || var3.length == 0) {
               var3 = synthesize("fallback:" + var0);
            }

            CACHE.put(var0, var3);
            return var3;
         }
      }
   }

   public static void reset() {
      synchronized (CACHE) {
         CACHE.clear();
      }
   }

   private static short[] synthesize(String var0) {
      Random var1 = new Random((long)hash(var0));
      switch (var0) {
         case "footstep_stone":
            return noiseBurst(var1, 0.07, 900.0, 0.55, 0.9);
         case "footstep_dirt":
            return noiseBurst(var1, 0.115, 380.0, 0.42, 0.5);
         case "footstep_metal":
            return clank(var1, 0.13, 1200.0, 0.6, 3);
         case "footstep_grate":
            short[] var10 = clank(var1, 0.055, 1500.0, 0.35, 2);
            short[] var14 = clank(var1, 0.05, 1750.0, 0.3, 2);
            short[] var15 = clank(var1, 0.07, 1350.0, 0.3, 2);
            return concat(var10, var14, var15);
         case "footstep_water":
            return waterChurn(var1, 0.15, 0.9, 0);
         case "footstep_moss":
            return noiseBurst(var1, 0.095, 260.0, 0.38, 0.4);
         case "footstep_sand":
            return noiseBurst(var1, 0.13, 1200.0, 0.22, 1.4);
         case "water_splash":
            return waterChurn(var1, 0.34, 1.0, 1);
         case "jump_land":
            return thud(var1, 0.12, 95.0, 0.9);
         case "block_place":
            return thud(var1, 0.085, 175.0, 0.8);
         case "block_break":
            return crunch(var1, 0.19);
         case "inventory_click":
            return tick(1900.0, 0.02, 0.7);
         case "hotbar_switch":
            return tick(1150.0, 0.03, 0.5);
         case "ui_click":
            return tick(1500.0, 0.022, 0.65);
         case "ui_back":
            return tick(950.0, 0.03, 0.45);
         case "ui_error":
            return tick(520.0, 0.055, 0.55);
         case "weapon_swing":
            return whoosh(var1, 0.165, 2600.0, 700.0, 0.55);
         case "weapon_swing_heavy":
            return whoosh(var1, 0.26, 1800.0, 380.0, 0.75);
         case "hit_impact":
            return impact(var1, 0.13, 130.0, 0.95);
         case "parry_clang":
            return clang(var1, 0.33);
         case "heavy_slam":
            return slam(var1, 0.56);
         case "quest_step":
            return chime(0.36);
         case "creak_1":
            return creak(var1, 0.48, 0.7);
         case "creak_2":
            return creak(var1, 0.56, 0.95);
         case "creak_3":
            return creak(var1, 0.42, 0.55);
         case "collapse_rumble":
            return rumble(var1, 0.82);
         case "breaker_thunk":
            return clank(var1, 0.09, 620.0, 0.7, 2);
         case "breaker_clack":
            return clank(var1, 0.065, 900.0, 0.5, 2);
         case "turret_lock_click":
            return tick(2400.0, 0.028, 0.6);
         case "turret_fire_shot":
            return impact(var1, 0.085, 190.0, 0.85);
         case "tether_hum_loop":
            return hum(2.0, 0.5);
         case "magboot_step_clank":
            return clank(var1, 0.1, 800.0, 0.8, 4);
         case "crit_ping":
            return clang(var1, 0.24);
         case "overcrit_arc":
            short[] var9 = clang(var1, 0.3);
            short[] var13 = impact(var1, 0.22, 62.0, 1.0);
            return mix(var9, var13);
         case "enhance_chime":
            short[] var8 = clank(var1, 0.12, 480.0, 0.6, 2);
            short[] var12 = chime(0.42);
            return mix(var8, var12);
         case "reforge_relay":
            short[] var7 = clank(var1, 0.08, 1100.0, 0.55, 3);
            short[] var11 = clank(var1, 0.14, 700.0, 0.8, 2);
            return mix(var7, var11);
         case "lathe_lock_buzz":
            return tick(420.0, 0.18, 0.5);
         case "bubble_pop_small":
            return bubblePop(var1, 0.0012F, 0.8F);
         case "bubble_pop_med":
            return bubblePop(var1, 0.004F, 0.9F);
         case "bubble_pop_deep":
            return bubblePop(var1, 0.012F, 1.0F);
         case "water_stroke":
            short[] var4 = bubblePop(var1, 0.009F, 0.7F);
            short[] var5 = bubblePop(var1, 0.003F, 0.6F);
            short[] var6 = waterChurn(var1, 0.16, 0.5, 0);
            return mix(mix(var4, var5), var6);
         // v5.6.2 weather: 6 s seamlessly-looping rain bed (integer LFO cycles so
         // the loop point is inaudible), thunder + wind one-shots
         case "rain_loop":
            return rainLoop(var1, 6.0);
         case "thunder_close":
            return mix(slam(var1, 1.6), crack(var1));
         case "thunder_far":
            return rumble(var1, 2.4);
         case "wind_gust":
            return whoosh(var1, 1.7, 900.0, 240.0, 0.6);
         default:
            return blip(hash(var0));
      }
   }

   private static short[] rainLoop(Random var0, double var1) {
      int var3 = n(var1);
      short[] var4 = alloc(var3);
      double var5 = 0.0;
      double var7 = 0.0;
      double var9 = 0.0;

      for (int var11 = 0; var11 < var3; var11++) {
         double var12 = (double)var11 / 22050.0;
         // 3 full LFO cycles over the buffer -> amplitude matches at both ends
         double var14 = 0.72 + 0.28 * Math.sin((Math.PI * 2) * 3.0 * var12 / var1);
         double var16 = var0.nextDouble() * 2.0 - 1.0;
         // hiss band (broadband -> slight LP) + body band (deep LP)
         var5 += 0.24 * (var16 - var5);
         var7 += 0.035 * (var5 - var7);
         var9 += 0.012 * (var7 - var9);
         double var18 = var5 - var7 * 1.6;
         double var20 = (var18 * 0.4 + var9 * 2.2) * var14 * 0.8;
         // sparse droplet ticks riding the bed
         if (var0.nextInt(97) == 0) {
            var20 += (var0.nextDouble() * 2.0 - 1.0) * 0.16;
         }

         var4[var11] = clamp16(var20);
      }

      return var4;
   }

   private static short[] crack(Random var0) {
      int var2 = n(0.5);
      short[] var3 = alloc(var2);
      double var4 = 0.0;
      double var6 = 0.0;

      for (int var8 = 0; var8 < var2; var8++) {
         double var10 = (double)var8 / 22050.0;
         double var12 = Math.exp(-var10 * 7.0);
         double var14 = var0.nextDouble() * 2.0 - 1.0;
         var4 += 0.55 * (var14 - var4);
         var6 += 0.05 * (var4 - var6);
         double var16 = (var4 - var6 * 0.8) * 2.2 * var12;
         var3[var8] = clamp16(var16);
      }

      return var3;
   }

   private static short[] bubblePop(Random var0, float var1, float var2) {
      float var3 = Math.min(14000.0F, 3.0F / Math.max(4.0E-4F, var1));
      float var4 = 0.08F + 0.15F * Math.min(1.0F, var1 * 60.0F);
      float var5 = Math.max(14.0F, 0.043F * var3 + 0.0014F * (float)Math.pow((double)var3, 1.5));
      double var6 = Math.min(0.3, Math.max(0.03, (double)(1.2F / var5)));
      int var8 = Math.max(1, n(var6));
      short[] var9 = alloc(var8);
      double var10 = 0.0;
      double var12 = (double)var2 * (0.7 + 0.3 * var0.nextDouble());

      for (int var14 = 0; var14 < var8; var14++) {
         double var15 = (double)var14 / 22050.0;
         float var17 = var3 * (1.0F + var4 * (float)var15);
         var10 += (Math.PI * 2) * (double)var17 / 22050.0;
         var12 *= Math.exp((double)(-var5 / 22050.0F));
         if (var12 < 1.0E-4) {
            break;
         }

         var9[var14] = (short)((int)(Math.max(-1.0, Math.min(1.0, Math.sin(var10) * var12)) * 32767.0));
      }

      return var9;
   }

   private static short[] mix(short[] var0, short[] var1) {
      int var2 = Math.max(var0.length, var1.length);
      short[] var3 = new short[var2];

      for (int var4 = 0; var4 < var2; var4++) {
         int var5 = (var4 < var0.length ? var0[var4] : 0) + (var4 < var1.length ? var1[var4] : 0);
         var3[var4] = (short)Math.max(-32767, Math.min(32767, var5));
      }

      return var3;
   }

   private static int hash(String var0) {
      long var1 = 1125899906842597L;

      for (int var3 = 0; var3 < var0.length(); var3++) {
         var1 = 31L * var1 + (long)var0.charAt(var3);
      }

      return (int)(var1 & 2147483647L);
   }

   private static int n(double var0) {
      return (int)(var0 * 22050.0);
   }

   private static short[] alloc(int var0) {
      return new short[var0];
   }

   private static short[] noiseBurst(Random var0, double var1, double var3, double var5, double var7) {
      int var9 = Math.max(1, n(var1));
      short[] var10 = alloc(var9);
      double var11 = 1.0 - Math.exp((-Math.PI * 2) * var3 / 22050.0);
      double var13 = 0.0;

      for (int var15 = 0; var15 < var9; var15++) {
         double var16 = (double)var15 / (double)var9;
         double var18 = Math.pow(1.0 - var16, var7) * (1.0 - Math.exp((double)(-var15) / 44.1));
         double var20 = var0.nextDouble() * 2.0 - 1.0;
         var13 += var11 * (var20 - var13);
         var10[var15] = clamp16(var13 * var18 * var5);
      }

      return var10;
   }

   private static short[] clank(Random var0, double var1, double var3, double var5, int var7) {
      int var8 = Math.max(1, n(var1));
      short[] var9 = alloc(var8);
      double[] var10 = new double[var7];
      double[] var11 = new double[var7];

      for (int var12 = 0; var12 < var7; var12++) {
         var10[var12] = var3 * (1.0 + 0.31 * (double)var12 + 0.07 * var0.nextDouble());
         var11[var12] = 1.0 / (1.0 + (double)var12 * 1.4);
      }

      for (int var21 = 0; var21 < var8; var21++) {
         double var13 = (double)var21 / 22050.0;
         double var15 = Math.exp(-var13 * 14.0);
         double var17 = 0.0;

         for (int var19 = 0; var19 < var7; var19++) {
            var17 += Math.sin((Math.PI * 2) * var10[var19] * var13) * var11[var19];
         }

         double var22 = var21 < n(0.004) ? (var0.nextDouble() * 2.0 - 1.0) * 0.7 : 0.0;
         var9[var21] = clamp16((var17 / (double)var7 * 2.4 * var15 + var22) * var5);
      }

      return var9;
   }

   private static short[] waterChurn(Random var0, double var1, double var3, int var5) {
      int var6 = Math.max(1, n(var1));
      short[] var7 = alloc(var6);
      double var8 = 0.0;

      for (int var10 = 0; var10 < var6; var10++) {
         double var11 = (double)var10 / (double)var6;
         double var13 = 0.6 + 0.4 * Math.sin((Math.PI * 2) * (7.0 + 5.0 * var11) * var11);
         double var15 = Math.pow(1.0 - var11, 1.1) * (1.0 - Math.exp((double)(-var10) / 66.15));
         double var17 = var0.nextDouble() * 2.0 - 1.0;
         var8 += (1.0 - Math.exp(-0.19946620022792336)) * (var17 - var8);
         var7[var10] = clamp16(var8 * var13 * var15 * var3);
      }

      for (int var20 = 0; var20 < var5; var20++) {
         int var21 = (int)((double)var6 * var0.nextDouble() * 0.7);
         double var12 = 500.0 + 900.0 * var0.nextDouble();
         int var14 = n(0.05);

         for (int var22 = 0; var22 + var21 < var6 && var22 < var14; var22++) {
            double var16 = (double)var22 / 22050.0;
            double var18 = 1.0 + 3.0 * (double)var22 / (double)var14;
            var7[var21 + var22] = clamp16(
               (double)var7[var21 + var22] * 0.6 + Math.sin((Math.PI * 2) * var12 * var18 * var16) * 0.35 * (1.0 - (double)var22 / (double)var14)
            );
         }
      }

      return var7;
   }

   private static short[] thud(Random var0, double var1, double var3, double var5) {
      int var7 = Math.max(1, n(var1));
      short[] var8 = alloc(var7);

      for (int var9 = 0; var9 < var7; var9++) {
         double var10 = (double)var9 / 22050.0;
         double var12 = Math.exp(-var10 * 22.0);
         double var14 = var3 * (1.0 - 0.35 * var10 / var1);
         double var16 = Math.sin((Math.PI * 2) * var14 * var10) * 1.4 * var12;
         if (var9 < n(0.006)) {
            var16 += (var0.nextDouble() * 2.0 - 1.0) * 0.5 * (1.0 - (double)var9 / (double)Math.max(1, n(0.006)));
         }

         var8[var9] = clamp16(var16 * var5);
      }

      return var8;
   }

   private static short[] crunch(Random var0, double var1) {
      int var3 = Math.max(1, n(var1));
      short[] var4 = alloc(var3);
      double var5 = 0.0;

      for (int var7 = 0; var7 < var3; var7++) {
         double var8 = (double)var7 / (double)var3;
         double var10 = 2200.0 * (1.0 - 0.75 * var8) + 180.0;
         double var12 = 1.0 - Math.exp((-Math.PI * 2) * var10 / 22050.0);
         double var14 = Math.pow(1.0 - var8, 0.9);
         double var16 = var0.nextDouble() * 2.0 - 1.0;
         var5 += var12 * (var16 - var5);
         var4[var7] = clamp16(var5 * var14 * 1.1);
      }

      return var4;
   }

   private static short[] tick(double var0, double var2, double var4) {
      int var6 = Math.max(1, n(var2));
      short[] var7 = alloc(var6);

      for (int var8 = 0; var8 < var6; var8++) {
         double var9 = (double)var8 / 22050.0;
         double var11 = Math.exp(-var9 * 90.0) * (1.0 - Math.exp(-var9 * 2000.0));
         var7[var8] = clamp16(Math.sin((Math.PI * 2) * var0 * var9) * var11 * var4);
      }

      return var7;
   }

   private static short[] whoosh(Random var0, double var1, double var3, double var5, double var7) {
      int var9 = Math.max(1, n(var1));
      short[] var10 = alloc(var9);
      double var11 = 0.0;
      double var13 = 0.0;

      for (int var15 = 0; var15 < var9; var15++) {
         double var16 = (double)var15 / (double)var9;
         double var18 = var3 + (var5 - var3) * var16;
         double var20 = 1.0 - Math.exp((-Math.PI * 2) * var18 / 22050.0);
         double var22 = var0.nextDouble() * 2.0 - 1.0;
         var13 += var20 * (var22 - var13);
         var11 += var20 * (var13 - var11);
         double var24 = Math.sin(Math.PI * var16);
         var10[var15] = clamp16(var11 * var24 * 2.2 * var7);
      }

      return var10;
   }

   private static short[] impact(Random var0, double var1, double var3, double var5) {
      int var7 = Math.max(1, n(var1));
      short[] var8 = alloc(var7);
      double var9 = 0.0;

      for (int var11 = 0; var11 < var7; var11++) {
         double var12 = (double)var11 / 22050.0;
         double var14 = Math.exp(-var12 * 26.0);
         double var16 = Math.sin((Math.PI * 2) * var3 * (1.0 - 0.2 * var12) * var12) * 1.5 * var14;
         double var18 = 0.0;
         if (var11 < n(0.01)) {
            double var20 = var0.nextDouble() * 2.0 - 1.0;
            var9 += (1.0 - Math.exp(-0.7408744579894296)) * (var20 - var9);
            var18 = var9 * (1.0 - (double)var11 / (double)Math.max(1, n(0.01))) * 0.9;
         }

         var8[var11] = clamp16((var16 + var18) * var5);
      }

      return var8;
   }

   private static short[] clang(Random var0, double var1) {
      int var3 = Math.max(1, n(var1));
      short[] var4 = alloc(var3);
      double[] var5 = new double[]{2000.0, 3137.0, 4702.0, 6210.0};

      for (int var6 = 0; var6 < var3; var6++) {
         double var7 = (double)var6 / 22050.0;
         double var9 = Math.exp(-var7 * 9.0);
         double var11 = 0.0;

         for (int var13 = 0; var13 < var5.length; var13++) {
            var11 += Math.sin((Math.PI * 2) * var5[var13] * (1.0 + 0.002 * Math.sin(var7 * 33.0)) * var7) / (1.0 + (double)var13 * 1.1);
         }

         double var15 = var6 < n(0.005) ? (var0.nextDouble() * 2.0 - 1.0) * 0.8 : 0.0;
         var4[var6] = clamp16((var11 * 1.5 * var9 + var15) * 0.9);
      }

      return var4;
   }

   private static short[] slam(Random var0, double var1) {
      int var3 = Math.max(1, n(var1));
      short[] var4 = alloc(var3);
      double var5 = 0.0;

      for (int var7 = 0; var7 < var3; var7++) {
         double var8 = (double)var7 / 22050.0;
         double var10 = Math.exp(-var8 * 5.5);
         double var12 = Math.sin((Math.PI * 2) * (58.0 - 18.0 * var8 / var1) * var8) * 1.6 * var10;
         double var14 = var0.nextDouble() * 2.0 - 1.0;
         var5 += (1.0 - Math.exp(-0.09688358296784849)) * (var14 - var5);
         double var16 = var5 * Math.pow(Math.max(0.0, 1.0 - var8 / var1), 2.2) * 0.55;
         var4[var7] = clamp16((var12 + var16) * 0.95);
      }

      return var4;
   }

   private static short[] chime(double var0) {
      int var2 = Math.max(1, n(var0));
      short[] var3 = alloc(var2);
      int var4 = var2 / 2;

      for (int var5 = 0; var5 < var2; var5++) {
         double var6 = (double)var5 / 22050.0;
         boolean var8 = var5 >= var4;
         double var9 = var8 ? 1318.5 : 880.0;
         double var11 = var8 ? (double)(var5 - var4) / 22050.0 : var6;
         double var13 = Math.exp(-var11 * 6.0) * (var8 ? 0.75 : 1.0);
         double var15 = Math.sin((Math.PI * 2) * var9 * var11) + 0.35 * Math.sin((Math.PI * 2) * var9 * 2.0 * var11);
         var3[var5] = clamp16(var15 * var13 * 0.55);
      }

      return var3;
   }

   private static short[] creak(Random var0, double var1, double var3) {
      int var5 = Math.max(1, n(var1));
      short[] var6 = alloc(var5);

      for (int var7 = 0; var7 < var5; var7++) {
         double var8 = (double)var7 / 22050.0;
         double var10 = 1.0 + 0.02 * Math.sin((Math.PI * 18) * var8) * (var0.nextDouble() * 0.15 + 0.9);
         double var12 = 190.0 * var10;
         double var14 = Math.min(1.0, (double)var7 / (double)Math.max(1, n(0.02))) * Math.pow(1.0 - var8 / var1, 0.6);
         double var16 = var12 * var8 % 1.0;
         double var18 = var16 < 0.5 ? var16 * 2.0 - 1.0 : 1.0 - (var16 - 0.5) * 4.0;
         var6[var7] = clamp16(var18 * var14 * 0.22 * var3);
      }

      return var6;
   }

   private static short[] rumble(Random var0, double var1) {
      int var3 = Math.max(1, n(var1));
      short[] var4 = alloc(var3);
      double var5 = 0.0;

      for (int var7 = 0; var7 < var3; var7++) {
         double var8 = (double)var7 / (double)var3;
         double var10 = Math.sin(Math.PI * Math.min(1.0, var8 * 1.6)) * Math.pow(1.0 - var8, 0.5);
         double var12 = var0.nextDouble() * 2.0 - 1.0;
         var5 = (var5 + 0.02 * var12) / 1.02;
         var4[var7] = clamp16(var5 * 9.0 * var10 * 0.8);
      }

      return var4;
   }

   private static short[] hum(double var0, double var2) {
      int var4 = Math.max(1, n(var0));
      short[] var5 = alloc(var4);

      for (int var6 = 0; var6 < var4; var6++) {
         double var7 = (double)var6 / 22050.0;
         double var9 = Math.sin(615.7521601035994 * var7) + 0.4 * Math.sin(1231.5043202071988 * var7) + 0.18 * Math.sin(1847.2564803107985 * var7);
         var5[var6] = clamp16(var9 * var2 * 0.5);
      }

      return var5;
   }

   private static short[] blip(int var0) {
      Random var1 = new Random((long)var0);
      double var2 = (double)(620 + var0 % 900);
      int var4 = n(0.08);
      short[] var5 = alloc(var4);

      for (int var6 = 0; var6 < var4; var6++) {
         double var7 = (double)var6 / 22050.0;
         double var9 = Math.exp(-var7 * 34.0);
         var5[var6] = clamp16((Math.sin((Math.PI * 2) * var2 * var7) + (var1.nextDouble() * 2.0 - 1.0) * 0.15) * var9 * 0.5);
      }

      return var5;
   }

   private static short[] concat(short[]... var0) {
      int var1 = 0;

      for (short[] var5 : var0) {
         var1 += var5.length;
      }

      short[] var8 = alloc(var1);
      int var9 = 0;

      for (short[] var7 : var0) {
         System.arraycopy(var7, 0, var8, var9, var7.length);
         var9 += var7.length;
      }

      return var8;
   }

   private static short clamp16(double var0) {
      if (var0 > 1.0) {
         var0 = 1.0;
      } else if (var0 < -1.0) {
         var0 = -1.0;
      }

      return (short)((int)Math.round(var0 * 32767.0));
   }
}
