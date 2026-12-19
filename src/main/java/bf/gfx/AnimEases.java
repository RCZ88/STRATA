package bf.gfx;

/**
 * R15 (S5): the studio ease grammar, implemented. One place, pure
 * functions - DesignBridge parses the names, evalClip applies them.
 * The names + shapes mirror the DesignBridge studio (_ease_* recipes)
 * so a clip authored in the studio eases IDENTICALLY in the engine.
 */
public enum AnimEases {
   LINEAR {
      float apply(float var0) {
         return var0;
      }
   },
   IN_QUAD {
      float apply(float var0) {
         return var0 * var0;
      }
   },
   OUT_QUAD {
      float apply(float var0) {
         return 1.0F - (1.0F - var0) * (1.0F - var0);
      }
   },
   IN_OUT_QUAD {
      float apply(float var0) {
         return var0 < 0.5F ? 2.0F * var0 * var0 : 1.0F - (float)Math.pow(-2.0F * var0 + 2.0F, 2.0F) / 2.0F;
      }
   },
   IN_CUBIC {
      float apply(float var0) {
         return var0 * var0 * var0;
      }
   },
   OUT_CUBIC {
      float apply(float var0) {
         return 1.0F - (float)Math.pow(1.0F - var0, 3.0F);
      }
   },
   IN_OUT_CUBIC {
      float apply(float var0) {
         return var0 < 0.5F ? 4.0F * var0 * var0 * var0 : 1.0F - (float)Math.pow(-2.0F * var0 + 2.0F, 3.0F) / 2.0F;
      }
   },
   IN_BACK {
      float apply(float var0) {
         float var1 = 1.70158F;
         return var0 * var0 * ((var1 + 1.0F) * var0 - var1);
      }
   },
   OUT_BACK {
      float apply(float var0) {
         float var1 = 1.70158F;
         return 1.0F + (var1 + 1.0F) * (float)Math.pow(var0 - 1.0F, 3.0F) + var1 * (var0 - 1.0F) * (var0 - 1.0F);
      }
   },
   IN_OUT_BACK {
      float apply(float var0) {
         float var1 = 1.70158F * 1.525F;
         return var0 < 0.5F
            ? ((float)Math.pow(2.0F * var0, 2.0F) * ((var1 + 1.0F) * 2.0F * var0 - var1)) / 2.0F
            : ((float)Math.pow(2.0F * var0 - 2.0F, 2.0F) * ((var1 + 1.0F) * (2.0F * var0 - 2.0F) + var1) + 2.0F) / 2.0F;
      }
   },
   OUT_ELASTIC {
      float apply(float var0) {
         if (var0 <= 0.0F) {
            return 0.0F;
         } else if (var0 >= 1.0F) {
            return 1.0F;
         } else {
            float var1 = (float)(2.0 * Math.PI / 3.0);
            return (float)Math.pow(2.0F, -10.0F * var0) * (float)Math.sin((var0 * 10.0F - 0.75F) * var1) + 1.0F;
         }
      }
   },
   IN_ELASTIC {
      float apply(float var0) {
         if (var0 <= 0.0F) {
            return 0.0F;
         } else if (var0 >= 1.0F) {
            return 1.0F;
         } else {
            float var1 = (float)(2.0 * Math.PI / 3.0);
            return -(float)Math.pow(2.0F, 10.0F * var0 - 10.0F) * (float)Math.sin((var0 * 10.0F - 0.75F) * var1);
         }
      }
   },
   STEP {
      float apply(float var0) {
         return var0 < 1.0F ? 0.0F : 1.0F;
      }
   },
   BOUNCE {
      float apply(float var0) {
         float var1 = 7.5625F;
         float var2 = 2.5F;
         if (var0 < 0.36F) {
            return var1 * var0 * var0;
         } else if (var0 < 0.7272F) {
            var0 -= 0.5454F;
            return var1 * var0 * var0 + 0.75F;
         } else if (var0 < 0.9090F) {
            var0 -= 0.8181F;
            return var1 * var0 * var0 + 0.9375F;
         } else {
            var0 -= 0.95454F;
            return var1 * var0 * var0 + 0.984375F;
         }
      }
   };

   abstract float apply(float var0);

   // ------------------------------------------------------------------
   // WO2 §13 step 1 / SEAM-A: the strata.ease/1 canonical vocabulary + the
   // legacy alias map. The shipped rigs author the SHORT studio forms
   // ('in', 'out', 'in_out' - 274 keys measured across the corpus) which
   // previously resolved to NOTHING and fell to linear with a per-key
   // warn: every attack, dodge, parry and hit-react played LINEAR (WO2
   // mandate evidence #1 - "no anticipation, no snap, no overshoot").
   // They are canon now:
   //   in     -> IN_CUBIC     (anticipation: slow start, snap out)
   //   out    -> OUT_CUBIC    (impact: fast start, settle - attack swings)
   //   in_out -> IN_OUT_CUBIC (smooth locomotion cycles)
   // Unknown tokens still fall to linear (the hot path stays safe) but the
   // parser LATCHES one loud warn per (clip, token) and the ingestion report
   // names every token it saw - silent fallback is BANNED (SEAM-A).
   // ------------------------------------------------------------------
   private static final java.util.Map<String, AnimEases> ALIASES = java.util.Map.of(
      "in", IN_CUBIC,
      "out", OUT_CUBIC,
      "in_out", IN_OUT_CUBIC
   );

   public static float apply(String var0, float var1) {
      AnimEases var2 = of(var0);
      return var2 == null ? var1 : var2.apply(var1);
   }

   public static AnimEases of(String var0) {
      if (var0 == null) {
         return null;
      } else {
         String var3 = var0.toLowerCase(java.util.Locale.ROOT);

         for (AnimEases var4 : values()) {
            if (var4.name().toLowerCase(java.util.Locale.ROOT).equals(var3)) {
               return var4;
            }
         }

         return ALIASES.get(var3);
      }
   }
}
