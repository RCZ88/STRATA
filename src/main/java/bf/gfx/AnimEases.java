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
   SMOOTH {
      /** W1 canonical 'smooth': the classic smoothstep 3t^2 - 2t^3. Not in
       * the shipped corpus (zero behavior change); exact at 0/0.5/1. */
      float apply(float var0) {
         return var0 * var0 * (3.0F - 2.0F * var0);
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
   // W1 EASE CONTRACT (engine round 2026-12): the canonical token
   // vocabulary + the deterministic legacy alias map. Canonical tokens:
   //   linear smooth ease_in ease_out ease_in_out back_in back_out
   //   back_in_out elastic_in elastic_out step bounce
   // Legacy studio aliases resolve through the SAME constants (the shipped
   // corpus authors the SHORT forms - 538 measured keys: in_out 351 /
   // out 134 / in 22 / in_back 18 / out_back 13 - so the smooth forms
   // KEEP their established cubic curves and no asset changes behavior):
   //   in->ease_in  out->ease_out  in_out->ease_in_out
   //   in_back->back_in  out_back->back_out  in_out_back->back_in_out
   //   in_elastic->elastic_in  out_elastic->elastic_out
   // Unknown tokens still eval linear on the hot path, but the PARSER
   // latches one loud warn per (clip, bone, token) - silent fallback is
   // BANNED (SEAM-A / WO2 13-1). Zero asset byte changes.
   // ------------------------------------------------------------------
   private static final java.util.Map<String, AnimEases> ALIASES = java.util.Map.ofEntries(
      // canonical tokens -> their curves
      java.util.Map.entry("ease_in", IN_CUBIC),
      java.util.Map.entry("ease_out", OUT_CUBIC),
      java.util.Map.entry("ease_in_out", IN_OUT_CUBIC),
      java.util.Map.entry("back_in", IN_BACK),
      java.util.Map.entry("back_out", OUT_BACK),
      java.util.Map.entry("back_in_out", IN_OUT_BACK),
      java.util.Map.entry("elastic_in", IN_ELASTIC),
      java.util.Map.entry("elastic_out", OUT_ELASTIC),
      // deterministic legacy aliases -> the identical constants
      java.util.Map.entry("in", IN_CUBIC),
      java.util.Map.entry("out", OUT_CUBIC),
      java.util.Map.entry("in_out", IN_OUT_CUBIC),
      java.util.Map.entry("in_back", IN_BACK),
      java.util.Map.entry("out_back", OUT_BACK),
      java.util.Map.entry("in_out_back", IN_OUT_BACK),
      java.util.Map.entry("in_elastic", IN_ELASTIC),
      java.util.Map.entry("out_elastic", OUT_ELASTIC)
   );

   /** W1: the ONE resolution table - enum names (lowercased) + the alias
    * map, built once at class init so the hot eval path allocates NOTHING
    * (L7; the old values()+toLowerCase loop allocated per eval call). */
   private static final java.util.Map<String, AnimEases> RESOLVED = buildResolved();

   private static java.util.Map<String, AnimEases> buildResolved() {
      java.util.HashMap<String, AnimEases> var0 = new java.util.HashMap<>();
      for (AnimEases var1 : values()) {
         var0.putIfAbsent(var1.name().toLowerCase(java.util.Locale.ROOT), var1);
      }
      var0.putAll(ALIASES);
      return java.util.Collections.unmodifiableMap(var0);
   }

   public static float apply(String var0, float var1) {
      AnimEases var2 = of(var0);
      return var2 == null ? var1 : var2.apply(var1);
   }

   public static AnimEases of(String var0) {
      if (var0 == null) {
         return null;
      }
      // fast path: the corpus tokens are lowercase ASCII - zero allocation
      AnimEases var1 = RESOLVED.get(var0);
      if (var1 != null) {
         return var1;
      }
      // rare path: mixed-case token - ASCII-lower into one small buffer
      char[] var2 = new char[var0.length()];
      for (int var3 = 0; var3 < var0.length(); var3++) {
         char var4 = var0.charAt(var3);
         var2[var3] = var4 >= 'A' && var4 <= 'Z' ? (char)(var4 + 32) : var4;
      }
      return RESOLVED.get(new String(var2));
   }
}
