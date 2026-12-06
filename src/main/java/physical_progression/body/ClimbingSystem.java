package physical_progression.body;

import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import physical_progression.arm.ArmSystem;
import physical_progression.attachment.ModAttachments;
import physical_progression.config.ConditioningConfig;
import physical_progression.network.ModNetworking.ClientSnapshot;

public final class ClimbingSystem {
  private static final double EPSILON = 1e-5;
  private static final double MANTLE_REACH = 1.25;
  private static final double PULL_SPEED = 0.15;

  private static final class Intent {
    int until, paidTick = -100;
    boolean exhausted, ascending, mantling;
  }

  private static final java.util.Map<Player, Intent> INPUT =
      java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

  public static void request(Player p, boolean held) {
    request(p, held, held);
  }

  public static void request(Player p, boolean held, boolean ascending) {
    if (!held) {
      INPUT.remove(p);
      if (p instanceof ServerPlayer sp) {
        var b = sp.getData(ModAttachments.PLAYER).body;
        b.climbEngaged = false;
        b.climbExhausted = false;
      }
      return;
    }
    var input = INPUT.computeIfAbsent(p, k -> new Intent());
    input.ascending = ascending;
    input.until = p.tickCount + 15;
  }

  private static double wallRise(Player p, Intent input) {
    if (input == null || input.until < p.tickCount || input.exhausted || !eligible(p)) return 0;

    // Measure the exposed face, not just the height left to climb. The last block of
    // a tall wall has more wall below it, whereas a normal step has floor beside it.
    var forward = Vec3.directionFromRotation(0, p.getYRot());
    var box = p.getBoundingBox();
    var column = box.deflate(0.02, 0, 0.02).expandTowards(0, -1.01, 0);
    var probe = column.expandTowards(forward.x * 0.16, 0, forward.z * 0.16);
    double floor = column.minY;
    var faces = new ArrayList<AABB>();
    for (var shape : p.level().getBlockCollisions(p, probe)) {
      for (var part : shape.toAabbs()) {
        if (!part.intersects(probe)) continue;
        if (part.intersects(column)) {
          if (part.maxY <= box.minY + EPSILON) floor = Math.max(floor, part.maxY);
        } else faces.add(part);
      }
    }

    faces.sort(Comparator.comparingDouble(part -> part.minY));
    double bottom = floor, top = floor;
    for (var part : faces) {
      if (part.minY > top + EPSILON) {
        if (top > box.minY + EPSILON) break; // A gap separates this ledge from an overhang.
        bottom = part.minY;
      }
      top = Math.max(top, part.maxY);
    }
    return top - bottom > 1 + EPSILON && top > box.minY + EPSILON ? top - box.minY : 0;
  }

  private static void moveOnWall(Player p, Intent input, double speed, double rise) {
    var velocity = p.getDeltaMovement();
    if (input.ascending || input.mantling) {
      var forward = Vec3.directionFromRotation(0, p.getYRot());
      var box = p.getBoundingBox();
      // A tap finishes a reachable pull-up. Recheck both parts of the path every tick.
      double dx = forward.x * PULL_SPEED, dz = forward.z * PULL_SPEED;
      input.mantling =
          rise <= MANTLE_REACH
              && p.level().noCollision(p, box.expandTowards(0, rise, 0))
              && p.level().noCollision(p, box.move(0, rise, 0).expandTowards(dx, 0, dz));
      if (input.mantling && rise <= speed + EPSILON) {
        // Vanilla resolves vertical movement first, then carries the feet onto the ledge.
        p.setDeltaMovement(dx, Math.max(0.005, rise), dz);
        input.mantling = false;
        return;
      }
    }
    p.setDeltaMovement(velocity.x, input.ascending || input.mantling ? speed : 0, velocity.z);
  }

  private static boolean eligible(Player p) {
    return p.isAlive()
        && !p.isCreative()
        && !p.isSpectator()
        && !p.isPassenger()
        && !p.isFallFlying()
        && !p.getAbilities().flying
        && !p.isInWater();
  }

  public static boolean canClimb(Player p) {
    var input = INPUT.get(p);
    return wallRise(p, input) > 0 && hasGrip(p, input);
  }

  private static boolean hasGrip(Player p, Intent input) {
    if (p instanceof ServerPlayer sp) {
      var d = sp.getData(ModAttachments.PLAYER);
      if (d.movementSuppression > 0) return false;
      if (d.body.climbEngaged && input.paidTick >= p.tickCount - 1) return true;
      double global = ConditioningConfig.CLIMB_HOLD_COST.get() / 20,
          arm = ConditioningConfig.CLIMB_ARM_HOLD_COST.get() / 20;
      return d.stamina.current > 0
          && d.body.legs.current > 0
          && d.stamina.current + 1e-8 >= global
          && d.left.endurance.current > 0
          && d.right.endurance.current > 0
          && d.left.endurance.current + 1e-8
              >= arm * DerivedPerformance.armCostMultiplier(d, d.left)
          && d.right.endurance.current + 1e-8
              >= arm * DerivedPerformance.armCostMultiplier(d, d.right);
    }
    var d = p.getData(ClientSnapshot.TYPE);
    return !d.resources.getBooleanOr("movementSuppressed", false)
        && d.ready()
        && !d.resources.getBooleanOr("climbExhausted", false)
        && d.resource("stamina") > 0
        && d.resource("legs") > 0
        && d.resource("left") > 0
        && d.resource("right") > 0;
  }

  public static double speed(double ability) {
    return Math.min(
        ConditioningConfig.CLIMB_MAX_SPEED.get(),
        ConditioningConfig.CLIMB_SPEED.get()
            + Math.max(0, ability - 1) * ConditioningConfig.CLIMB_SPEED_GAIN.get());
  }

  public static void tick(Player p) {
    var input = INPUT.get(p);
    double rise = wallRise(p, input);
    if (p instanceof ServerPlayer sp) {
      var d = sp.getData(ModAttachments.PLAYER);
      d.body.climbEngaged = false;
      if (rise == 0 || !hasGrip(p, input)) {
        if (input != null) input.mantling = false;
        if (rise > 0 && d.movementSuppression == 0) input.exhausted = true;
        d.body.climbExhausted = input != null && input.exhausted;
        return;
      }
      d.body.climbEngaged = true;
      d.body.climbExhausted = false;
      if (input.paidTick != p.tickCount) {
        double spent = d.stamina.spend(ConditioningConfig.CLIMB_HOLD_COST.get() / 20);
        input.paidTick = p.tickCount;
        ArmSystem.act(
            sp,
            InteractionHand.MAIN_HAND,
            ConditioningConfig.CLIMB_ARM_HOLD_COST.get() / 20,
            1,
            true);
        ArmSystem.act(
            sp,
            InteractionHand.OFF_HAND,
            ConditioningConfig.CLIMB_ARM_HOLD_COST.get() / 20,
            1,
            true);
        BodyTrainingSystem.record(d, "climbing", spent, 0, 16);
        d.body.add(BodyAbility.GRIP, spent * 0.4);
        d.body.add(BodyAbility.CORE, spent * 0.1);
        d.body.add(BodyAbility.CLIMBING, spent * 0.2);
      }
    } else if (rise == 0 || !hasGrip(p, input)) {
      if (input != null) input.mantling = false;
      return;
    }
    double ability =
        p instanceof ServerPlayer sp
            ? sp.getData(ModAttachments.PLAYER).body.value(BodyAbility.CLIMBING)
            : p.getData(ClientSnapshot.TYPE).attribute("climbing");
    moveOnWall(p, input, speed(ability), rise);
    p.resetFallDistance();
  }
}
