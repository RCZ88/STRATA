package bf.entity;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public final class ProjectileSpec {
   public String id = "";
   public float speed = 1.0F;
   public float gravityScale = 0.35F;
   public float drag = 0.99F;
   public float radius = 0.14F;
   public int lifeTicks = 100;
   public float damage = 3.0F;
   public int poiseDamage = 8;
   public float knockback = 0.2F;
   public int ricochetCount = 0;
   public float restitution = 0.0F;
   public int pierceCount = 0;
   public boolean stickToSurface = false;
   public float aoeRadius = 0.0F;
   public String element = "kinetic";
   public String trail = "none";
   private static final Map<String, ProjectileSpec> SPECS = load();

   public static ProjectileSpec get(String var0) {
      return SPECS.get(var0);
   }

   public static int count() {
      return SPECS.size();
   }

   public static boolean exists(String var0) {
      return SPECS.containsKey(var0);
   }

   private static Map<String, ProjectileSpec> load() {
      HashMap var0 = new HashMap();

      try {
         HashMap var9;
         try (InputStream var1 = ProjectileSpec.class.getResourceAsStream("/projectiles.json")) {
            if (var1 != null) {
               JsonObject var2 = (JsonObject)new Gson().fromJson(new String(var1.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);

               for (JsonElement var4 : var2.getAsJsonArray("projectiles")) {
                  ProjectileSpec var5 = (ProjectileSpec)new Gson().fromJson(var4, ProjectileSpec.class);
                  var0.put(var5.id, var5);
               }

               System.out.println("[projectiles] schema loaded: " + var0.size() + " specs (projectiles.json)");
               return var0;
            }

            var9 = var0;
         }

         return var9;
      } catch (Exception var8) {
         System.err.println("[projectiles] schema unavailable: " + var8);
         return var0;
      }
   }
}
