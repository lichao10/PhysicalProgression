package physical_progression.api;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server-side integration API. Call from the logical server thread after mod construction.
 * Read methods return immutable snapshots. Never accept costs or IDs directly from a client.
 */
public abstract class PhysicalProgressionAPI {
  public static final int API_VERSION = 1;
  public static final int RECENT_OPERATIONS = 128;
  private static volatile PhysicalProgressionAPI instance;

  protected PhysicalProgressionAPI() {}

  /** Used by the selected Minecraft implementation during startup. */
  protected static synchronized void install(PhysicalProgressionAPI service) {
    if (instance != null) throw new IllegalStateException("Physical Progression API already installed");
    instance = Objects.requireNonNull(service);
  }

  public static PhysicalProgressionAPI get() {
    var service = instance;
    if (service == null) throw new IllegalStateException("Physical Progression has not initialized");
    return service;
  }

  public record Resource(double current, double maximum) {}

  public record Resources(Resource stamina, Resource legs, Resource leftArm, Resource rightArm) {}

  public record Attributes(
      double cardio, double lungs, double legStrength, double legEndurance,
      double explosiveness, double grip, double core, double recovery,
      double mobility, double climbing, double leftArmStrength, double rightArmStrength) {}

  /** Load is the current whole-body session cost, before the normal recovery/XP settlement. */
  public record TrainingState(
      boolean active, String activity, double load, int ticks, int idleTicks,
      boolean climbing, boolean climbExhausted) {}

  /** Actual resource units to spend. Left and right refer to anatomical sides, not hands. */
  public record ResourceCost(double stamina, double legs, double leftArm, double rightArm) {
    public ResourceCost {
      check(stamina);
      check(legs);
      check(leftArm);
      check(rightArm);
      if (stamina == 0 && legs == 0 && leftArm == 0 && rightArm == 0)
        throw new IllegalArgumentException("At least one cost must be positive");
    }

    private static void check(double value) {
      if (!Double.isFinite(value) || value < 0 || value > 100_000)
        throw new IllegalArgumentException("Costs must be finite and in [0, 100000]");
    }
  }

  public enum Exercise { CARDIO, LOWER_BODY, UPPER_BODY, PULL, FULL_BODY }

  /** One validated server action. Resistance is a normalized multiplier, never raw kilograms. */
  public record Training(UUID id, Exercise exercise, ResourceCost cost, double resistance) {
    public Training {
      Objects.requireNonNull(id);
      Objects.requireNonNull(exercise);
      Objects.requireNonNull(cost);
      if (!Double.isFinite(resistance) || resistance < 0.1 || resistance > 8.0)
        throw new IllegalArgumentException("Resistance must be finite and in [0.1, 8]");
      boolean arms = cost.leftArm() > 0 || cost.rightArm() > 0;
      boolean supported = switch (exercise) {
        case CARDIO, LOWER_BODY -> cost.legs() > 0;
        case UPPER_BODY, PULL -> arms;
        case FULL_BODY -> arms && cost.legs() > 0;
      };
      if (cost.stamina() <= 0 || !supported)
        throw new IllegalArgumentException("Training requires stamina and the relevant limb costs");
    }
  }

  public enum Result { APPLIED, DUPLICATE, INSUFFICIENT, INELIGIBLE }

  public abstract Resources getResources(ServerPlayer player);
  public abstract Attributes getAttributes(ServerPlayer player);
  public abstract TrainingState getTrainingState(ServerPlayer player);

  /** Spend all four costs atomically, without adding a training stimulus. */
  public abstract Result tryConsume(ServerPlayer player, UUID id, ResourceCost cost);

  /**
   * Pay once and record one stimulus for normal session settlement. Do not also call tryConsume.
   * Both commands share the last 128 successful operation IDs per player across saves.
   */
  public abstract Result recordTraining(ServerPlayer player, Training training);
}
