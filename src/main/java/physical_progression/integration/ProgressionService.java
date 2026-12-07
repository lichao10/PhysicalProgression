package physical_progression.integration;

import static physical_progression.body.BodyAbility.*;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import physical_progression.api.PhysicalProgressionAPI;
import physical_progression.arm.ArmTrainingSystem;
import physical_progression.attachment.Capacity;
import physical_progression.attachment.ModAttachments;
import physical_progression.attachment.PlayerConditioningData;
import physical_progression.body.BodyTrainingSystem;

/** The per-Minecraft implementation of the shared server API. */
public final class ProgressionService extends PhysicalProgressionAPI {
  private ProgressionService() {}

  public static void initialize() {
    install(new ProgressionService());
  }

  private static PlayerConditioningData data(ServerPlayer p) {
    if (!Objects.requireNonNull(p).level().getServer().isSameThread())
      throw new IllegalStateException("Physical Progression requires the server thread");
    return p.getData(ModAttachments.PLAYER);
  }

  private static Resource snapshot(Capacity c) {
    return new Resource(c.current, c.maximum);
  }

  @Override
  public Resources getResources(ServerPlayer p) {
    var d = data(p);
    return new Resources(snapshot(d.stamina), snapshot(d.body.legs),
        snapshot(d.left.endurance), snapshot(d.right.endurance));
  }

  @Override
  public Attributes getAttributes(ServerPlayer p) {
    var d = data(p);
    var b = d.body;
    return new Attributes(b.value(CARDIO), b.value(LUNGS), b.value(LEG_STRENGTH),
        b.value(LEG_ENDURANCE), b.value(EXPLOSIVENESS), b.value(GRIP), b.value(CORE),
        b.value(RECOVERY), b.value(MOBILITY), b.value(CLIMBING), d.left.strength, d.right.strength);
  }

  @Override
  public TrainingState getTrainingState(ServerPlayer p) {
    var d = data(p);
    var b = d.body;
    boolean left = d.left.endurance.load > 0, right = d.right.endurance.load > 0;
    String activity = b.sessionLoad > 0 ? b.sessionActivity :
        b.breathActive ? "diving" : left && right ? "mixed_arms" : left ? "left_arm" : right ? "right_arm" : "rest";
    return new TrainingState(b.sessionLoad > 0 || b.breathActive || left || right, activity,
        b.sessionLoad, b.sessionTicks, b.sessionIdle, b.climbEngaged, b.climbExhausted);
  }

  @Override
  public Result tryConsume(ServerPlayer p, UUID id, ResourceCost cost) {
    return apply(p, Objects.requireNonNull(id), Objects.requireNonNull(cost), null);
  }

  @Override
  public Result recordTraining(ServerPlayer p, Training training) {
    return apply(p, training.id(), training.cost(), training);
  }

  private static boolean canPay(Capacity c, double amount) {
    return amount == 0 || (c.current >= amount && c.current - amount < c.current);
  }

  private static void spend(Capacity c, double cost) {
    if (cost == 0) return;
    c.spend(cost);
    c.recoveryTicks = 0;
  }

  private static Result apply(ServerPlayer p, UUID id, ResourceCost cost, Training training) {
    var d = data(p);
    var b = d.body;
    if (b.appliedOperations.contains(id)) return Result.DUPLICATE;
    // Equipment may mount the player. The vanilla movement tracker independently excludes riders.
    if (!p.isAlive() || p.isRemoved() || p.isCreative() || p.isSpectator()
        || p.isFallFlying() || p.getAbilities().flying) return Result.INELIGIBLE;
    if (!canPay(d.stamina, cost.stamina()) || !canPay(b.legs, cost.legs())
        || !canPay(d.left.endurance, cost.leftArm()) || !canPay(d.right.endurance, cost.rightArm()))
      return Result.INSUFFICIENT;
    spend(d.stamina, cost.stamina());
    spend(b.legs, cost.legs());
    spend(d.left.endurance, cost.leftArm());
    spend(d.right.endurance, cost.rightArm());
    if (cost.legs() > 0) b.legActive = 40;
    if (cost.leftArm() > 0) b.leftActive = 40;
    if (cost.rightArm() > 0) b.rightActive = 40;
    if (training != null) record(d, training);
    b.appliedOperations.add(id);
    if (b.appliedOperations.size() > RECENT_OPERATIONS) b.appliedOperations.removeFirst();
    return Result.APPLIED;
  }

  private static void record(PlayerConditioningData d, Training t) {
    var b = d.body;
    var c = t.cost();
    double arms = c.leftArm() + c.rightArm();
    double legs = Math.min(c.stamina(), c.legs());
    double upper = Math.min(c.stamina(), arms);
    if (c.leftArm() > 0) ArmTrainingSystem.record(d.left, c.leftArm(), t.resistance());
    if (c.rightArm() > 0) ArmTrainingSystem.record(d.right, c.rightArm(), t.resistance());
    // Reuse movement and arms category bits so mixed workouts follow normal recovery rules.
    BodyTrainingSystem.record(d, "exercise", c.stamina(), 0, (arms > 0 ? 8 : 0) | (legs > 0 ? 1 : 0));
    b.externalActivity = true;
    switch (t.exercise()) {
      case CARDIO -> {
        b.add(CARDIO, legs * 0.65);
        b.add(LEG_ENDURANCE, legs * 0.55);
      }
      case LOWER_BODY -> {
        b.add(LEG_STRENGTH, legs * 0.5);
        b.add(LEG_ENDURANCE, legs * 0.25);
        b.add(CORE, legs * 0.15);
      }
      case UPPER_BODY -> b.add(CORE, upper * 0.2);
      case PULL -> {
        b.add(GRIP, upper * 0.4);
        b.add(CORE, upper * 0.3);
      }
      case FULL_BODY -> {
        b.add(CARDIO, c.stamina() * 0.4);
        b.add(CORE, Math.min(legs, upper) * 0.3);
        b.add(LEG_ENDURANCE, legs * 0.35);
        b.add(GRIP, upper * 0.2);
      }
    }
  }
}
