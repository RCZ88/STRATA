package bf.entity;

import bf.game.ItemRegistry;
import bf.gfx.DesignBridge;
import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;

public class Valkor extends Mob {
   private static final int STALK = 0;
   private static final int TELEGRAPH = 1;
   private static final int CHARGE = 2;
   private static final int RECOVER = 3;
   public boolean telegraph;
   public boolean charging;
   public boolean shuttersOpen;
   public boolean stunned;
   public boolean slammedThisTick;
   public long slamSeq;
   public boolean lootDropped;
   public long foundryKey = -1L;
   public Valkor.Phase phase = Valkor.Phase.IDLE;
   private int actionState = 0;
   private int actionTimer;
   private int chargeCd = 80;
   private int stunTicks;
   private final Rng bossRng;
   public static final float RENDER_SCALE = 0.5F;
   private static Map<String, DesignBridge.Clip> boundClips;
   private static Set<String> boundBones = Set.of();
   public final Map<String, float[]> livePose = new HashMap<>();
   private final Map<String, float[]> primaryPose = new HashMap<>();
   private final Map<String, float[]> overlayPose = new HashMap<>();
   private String activeClip = "";
   private float clipTime;

   public Valkor(double var1, double var3, double var5) {
      super(Mob.Kind.VALKOR, var1, var3, var5);
      this.bossRng = new Rng(3120914157L ^ (long)Double.hashCode(var1) ^ (long)Double.hashCode(var5));
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.age++;
      this.alive = !this.dead;
      this.snapshotPose();
      if (this.hurtFlash > 0) {
         this.hurtFlash--;
      }

      if (this.attackCd > 0) {
         this.attackCd--;
      }

      if (this.hitCd > 0) {
         this.hitCd--;
      }

      if (this.staggerTicks > 0) {
         this.staggerTicks--;
      }

      if (this.poise < this.maxPoise) {
         this.poise = Math.min(this.maxPoise, this.poise + 0.25F);
      }

      this.slammedThisTick = false;
      if (this.dead) {
         this.phase = Valkor.Phase.DEAD;
         this.stunned = false;
         this.alive = false;
      } else {
         double var9 = var2 - this.x;
         double var11 = var6 - this.z;
         double var13 = var9 * var9 + var11 * var11;
         if (this.phase == Valkor.Phase.IDLE && this.playerVulnerable && var13 < 1600.0) {
            this.phase = Valkor.Phase.PHASE_1;
         }

         if (this.phase == Valkor.Phase.PHASE_1 && this.health <= this.maxHealth * 0.5F) {
            this.phase = Valkor.Phase.PHASE_2;
            this.shuttersOpen = true;
         }

         if (this.stunTicks > 0) {
            this.stunTicks--;
            this.stunned = this.stunTicks > 0;
         } else {
            this.stunned = false;
            if (this.phase == Valkor.Phase.PHASE_2 && this.feetInWater(var1)) {
               this.stunTicks = 120;
               this.stunned = true;
               this.actionState = 0;
            }
         }

         double var15 = 0.0;
         this.telegraph = false;
         this.charging = false;
         if (this.stunTicks <= 0 && (this.phase == Valkor.Phase.PHASE_1 || this.phase == Valkor.Phase.PHASE_2)) {
            boolean var17 = this.phase == Valkor.Phase.PHASE_2;
            switch (this.actionState) {
               case 1:
                  this.telegraph = true;
                  if (--this.actionTimer <= 0) {
                     this.actionState = 2;
                     this.actionTimer = 20;
                     this.yaw = (float)Math.atan2(var9, -var11);
                  }
                  break;
               case 2:
                  this.charging = true;
                  var15 = (double)(this.moveSpeed * 3.0F);
                  if (var13 < 9.0) {
                     this.actionTimer = 0;
                  } else if (--this.actionTimer > 0) {
                     break;
                  }

                  if (var13 < 16.0) {
                     this.slam(var1);
                  }

                  this.actionState = 3;
                  this.actionTimer = 16;
                  break;
               case 3:
                  if (--this.actionTimer <= 0) {
                     this.actionState = 0;
                     this.chargeCd = var17 ? 70 + this.bossRng.nextInt(31) : 100 + this.bossRng.nextInt(41);
                  }
                  break;
               default:
                  if (var13 > 4.840000000000001) {
                     this.yaw = (float)Math.atan2(var9, -var11);
                     var15 = (double)(this.moveSpeed * (var17 ? 1.15F : 1.0F));
                  }

                  if (--this.chargeCd <= 0 && var13 < 900.0) {
                     this.actionState = 1;
                     this.actionTimer = 30;
                  }

                  if (!var17 && this.bossRng.chance(0.008)) {
                     var15 = 0.0;
                  }
            }
         }

         double var27 = Math.sin((double)this.yaw);
         double var19 = Math.cos((double)this.yaw);
         this.vx = this.vx + (var27 * var15 - this.vx) * 0.25;
         this.vz = this.vz + (-var19 * var15 - this.vz) * 0.25;
         int var21 = var1.getBlock((int)Math.floor(this.x), (int)Math.floor(this.y + 0.3), (int)Math.floor(this.z));
         if (var21 == 9) {
            this.vy = Math.max(this.vy - 0.027999999999999997, -0.08);
            this.vx *= 0.96;
            this.vz *= 0.96;
         } else {
            this.vy = Math.max(this.vy - 0.08, -3.6);
         }

         boolean var22 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
         if (var22 && this.onGround && this.staggerTicks <= 0 && this.stunTicks <= 0) {
            int var23 = (int)Math.floor(this.x + Math.signum(this.vx) * 0.7);
            int var24 = (int)Math.floor(this.z + Math.signum(this.vz) * 0.7);
            int var25 = (int)Math.floor(this.y);
            boolean var26 = var1.isSolidAt(var23, var25, var24) || var1.isSolidAt(var23, var25 + 1, var24);
            if (var26 && !var1.isSolidAt(var23, var25 + 2, var24)) {
               this.vy = 0.42;
            }
         }

         Physics.MoveResult var28 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, false);
         this.x = var28.x;
         this.y = var28.y;
         this.z = var28.z;
         if (var28.hitX) {
            this.vx = 0.0;
         }

         if (var28.hitZ) {
            this.vz = 0.0;
         }

         if (var28.hitY) {
            this.vy = 0.0;
         }

         this.onGround = var28.onGround;
         // v5.8 UNSTICK: self-heal embedded spawns (rate-limited by (age & 7))
         this.unstickTick(var1);
         double var29 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
         if (var29 > 0.005) {
            this.walkAnim += var29 * 5.0;
         }

         if (this.y < -4.0) {
            this.dead = true;
         }

         this.alive = !this.dead;
      }
   }

   private boolean feetInWater(World var1) {
      int var2 = (int)Math.floor(this.y + 0.3);
      return var1.getBlock((int)Math.floor(this.x), var2, (int)Math.floor(this.z)) == 9
         || var1.getBlock((int)Math.floor(this.x + 0.55), var2, (int)Math.floor(this.z - 0.55)) == 9
         || var1.getBlock((int)Math.floor(this.x - 0.55), var2, (int)Math.floor(this.z + 0.55)) == 9;
   }

   private void slam(World var1) {
      this.slammedThisTick = true;
      this.slamSeq++;
      this.damagePillars(var1);
   }

   public int slamDamage() {
      return this.phase == Valkor.Phase.PHASE_2 ? (int)Math.round(15.600000000000001) : 12;
   }

   private void damagePillars(World var1) {
      int var2 = (int)Math.floor(this.x);
      int var3 = (int)Math.floor(this.y);
      int var4 = (int)Math.floor(this.z);
      ArrayList var5 = new ArrayList();

      for (int var6 = -6; var6 <= 6; var6++) {
         for (int var7 = -6; var7 <= 6; var7++) {
            for (int var8 = 0; var8 <= 6; var8++) {
               int var9 = var1.getBlock(var2 + var6, var3 + var8, var4 + var7);
               if (var9 == 35 || var9 == 107) {
                  var5.add(new int[]{var2 + var6, var3 + var8, var4 + var7});
               }
            }
         }
      }

      if (!var5.isEmpty()) {
         int var10 = 1 + (this.bossRng.nextInt(2) == 0 ? 1 : 0);

         for (int var11 = 0; var11 < var10 && !var5.isEmpty(); var11++) {
            int var12 = this.bossRng.nextInt(var5.size());
            int[] var13 = (int[])var5.remove(var12);
            var1.setBlock(var13[0], var13[1], var13[2], 0, true);
         }
      }
   }

   @Override
   public int tryAttack(double var1, double var3, double var5) {
      return this.stunned ? 0 : super.tryAttack(var1, var3, var5);
   }

   @Override
   public void hurt(double var1, double var3, double var5, double var7) {
      if (!this.dead && this.hitCd <= 0) {
         if (this.stunned) {
            var1 *= 1.5;
         } else if (this.shuttersOpen) {
            var1 *= 1.35;
         }

         super.hurt(var1, var3, var5, var7);
      }
   }

   public void hurtCore(double var1, double var3, double var5) {
      this.hurt(var1, var3, var5);
   }

   public void dropLoot(EntityManager var1) {
      if (!this.lootDropped && this.dead && var1 != null) {
         this.lootDropped = true;
         int var2 = ItemRegistry.get().resolve("ferric_billet");
         int var3 = ItemRegistry.get().resolve("cupric_billet");
         int var4 = ItemRegistry.get().resolve("archive_tablet");
         var1.spawnDrop(this.x, this.y + 1.4, this.z, var2, 4);
         var1.spawnDrop(this.x + 0.8, this.y + 1.4, this.z + 0.5, var3, 4);
         var1.spawnDrop(this.x - 0.8, this.y + 1.4, this.z - 0.5, var4, 1);
      }
   }

   public static void bindModel(DesignBridge.Model var0) {
      boundClips = var0 == null ? null : var0.clips;
      boundBones = var0 == null ? Set.of() : var0.bones.keySet();
   }

   public static boolean bindOk() {
      return boundClips != null && !boundClips.isEmpty();
   }

   public Map<String, float[]> pose(float var1) {
      boolean var2 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      String var3 = this.stunned
         ? "thermal_stun"
         : (
            this.actionState == 1
               ? "slam_telegraph"
               : (!var2 && this.phase != Valkor.Phase.PHASE_1 && this.phase != Valkor.Phase.PHASE_2 ? "prowl_stride" : "prowl_stride")
         );
      if (!var3.equals(this.activeClip)) {
         this.activeClip = var3;
         this.clipTime = 0.0F;
      }

      if (boundClips != null && !boundClips.isEmpty()) {
         DesignBridge.Clip var4 = boundClips.get(this.activeClip);
         if (var4 != null) {
            float var5 = this.activeClip.equals("prowl_stride") ? (this.charging ? 3.0F : (var2 ? 1.0F : 0.3F)) : 1.0F;
            this.clipTime += var1 * var5;
         }
      }

      this.primaryPose.clear();
      this.overlayPose.clear();
      DesignBridge.Clip var13 = boundClips == null ? null : boundClips.get(this.activeClip);
      if (var13 != null) {
         DesignBridge.evalClip(var13, this.clipTime, this.primaryPose);
      }

      boolean var14 = this.phase == Valkor.Phase.PHASE_2 && !this.stunned && this.actionState != 1;
      if (var14) {
         DesignBridge.Clip var6 = boundClips.get("phase2_overdrive");
         if (var6 != null) {
            DesignBridge.evalClip(var6, this.clipTime, this.overlayPose);

            for (Entry var8 : this.overlayPose.entrySet()) {
               float[] var9 = this.primaryPose.get(var8.getKey());
               if (var9 == null) {
                  var9 = new float[6];
                  this.primaryPose.put((String)var8.getKey(), var9);
               }

               for (int var10 = 0; var10 < 6; var10++) {
                  var9[var10] += ((float[])var8.getValue())[var10];
               }
            }
         }
      }

      if (!boundBones.isEmpty()) {
         float var15 = 1.0F - (float)Math.exp((double)(-var1 * 12.0F));

         for (String var17 : boundBones) {
            float[] var18 = this.primaryPose.get(var17);
            float[] var19 = this.livePose.computeIfAbsent(var17, var0 -> new float[6]);

            for (int var11 = 0; var11 < 6; var11++) {
               float var12 = var18 == null ? 0.0F : var18[var11];
               var19[var11] += (var12 - var19[var11]) * var15;
            }
         }
      }

      return this.livePose;
   }

   public float emisMult() {
      if (this.stunned) {
         return 0.3F;
      } else if (this.telegraph) {
         return 1.1F;
      } else {
         return this.phase == Valkor.Phase.PHASE_2 ? 2.6F : 0.45F;
      }
   }

   public static enum Phase {
      IDLE,
      PHASE_1,
      PHASE_2,
      DEAD;
   }
}
