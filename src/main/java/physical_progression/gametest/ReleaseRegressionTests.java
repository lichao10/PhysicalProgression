package physical_progression.gametest;

import static physical_progression.body.BodyAbility.*;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.*;
import physical_progression.api.PhysicalProgressionAPI;
import physical_progression.api.PhysicalProgressionAPI.Exercise;
import physical_progression.api.PhysicalProgressionAPI.ResourceCost;
import physical_progression.api.PhysicalProgressionAPI.Result;
import physical_progression.api.PhysicalProgressionAPI.Training;
import physical_progression.arm.*;
import physical_progression.attachment.*;
import physical_progression.body.*;
import physical_progression.body.ClimbingSystem.Grip;
import physical_progression.network.*;
import physical_progression.stamina.*;

public final class ReleaseRegressionTests {
  private static class TestPlayer extends ServerPlayer {
    boolean water;

    TestPlayer(GameTestHelper h) {
      super(
          h.getLevel().getServer(),
          h.getLevel(),
          new GameProfile(UUID.randomUUID(), "release-test"),
          ClientInformation.createDefault());
      setGameMode(GameType.SURVIVAL);
      setPos(h.absolutePos(new BlockPos(1, 2, 1)).getCenter());
    }

    @Override
    public boolean isInWater() {
      return water;
    }

    @Override
    public boolean isUnderWater() {
      return water;
    }
  }

  private static void tick(TestPlayer p) {
    p.tickCount++;
    var d = p.getData(ModAttachments.PLAYER);
    StaminaSystem.tick(p, d);
    ArmSystem.tick(p);
  }

  private static void wall(TestPlayer p, int height) {
    var base = p.blockPosition();
    for (int i = 0; i < height; i++)
      p.level().setBlockAndUpdate(base.east().above(i), Blocks.STONE.defaultBlockState());
    p.setYRot(-90);
    p.setPos(base.getX() + 0.65, p.getY(), base.getZ() + 0.5);
  }

  private static TestPlayer ledgePlayer(GameTestHelper h) {
    var p = new TestPlayer(h);
    // Build above the template's barrier roof so the player starts in clear air.
    p.setPos(p.getX(), p.getY() + 3, p.getZ());
    return p;
  }

  private static void gripStep(TestPlayer p, Grip grip) {
    ClimbingSystem.request(p, grip);
    ClimbingSystem.tick(p);
    p.move(MoverType.SELF, p.getDeltaMovement());
    tick(p);
    // The standalone player does not run vanilla travel between simulated ticks.
    var v = p.getDeltaMovement();
    p.setDeltaMovement(v.x * 0.91, (v.y - 0.08) * 0.98, v.z * 0.91);
  }

  @ConditioningGameTest(template = "empty")
  public static void wallJumpAndManualGrip(GameTestHelper h) {
    var p = ledgePlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    wall(p, 5);
    double y = p.getY();
    p.setDeltaMovement(0, 0.42, 0);
    gripStep(p, Grip.OFF);
    h.assertTrue(
        !p.onClimbable() && Math.abs(p.getY() - y - 0.42) < 1e-5,
        net.minecraft.network.chat.Component.literal("jump alone keeps full impulse at a wall"));
    y = p.getY();
    double stamina = d.stamina.current, left = d.left.endurance.current;
    for (int i = 0; i < 10; i++) gripStep(p, Grip.HANGING);
    h.assertTrue(
        Math.abs(p.getY() - y) < 1e-5
            && d.body.climbEngaged
            && d.stamina.current < stamina
            && d.left.endurance.current < left,
        net.minecraft.network.chat.Component.literal("hanging in place pays hold costs"));
    gripStep(p, Grip.OFF);
    h.assertTrue(
        !p.onClimbable() && p.getY() < y,
        net.minecraft.network.chat.Component.literal("releasing grip lets the player fall"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void singleStepNeverGrips(GameTestHelper h) {
    var p = ledgePlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    var base = p.blockPosition();
    wall(p, 1);
    double stamina = d.stamina.current, arm = d.left.endurance.current;
    for (boolean grounded : new boolean[] {false, true}) {
      if (grounded) {
        // The step is part of solid terrain, with more stone under both player and wall.
        p.level().setBlockAndUpdate(base.below(), Blocks.STONE.defaultBlockState());
        p.level().setBlockAndUpdate(base.east().below(), Blocks.STONE.defaultBlockState());
      }
      for (double offset : new double[] {0, 0.42, 0.95}) {
        p.setPos(p.getX(), base.getY() + offset, p.getZ());
        for (var grip : Grip.values()) {
          p.tickCount++;
          p.setDeltaMovement(0, 0.42, 0);
          p.fallDistance = 2;
          ClimbingSystem.request(p, grip);
          ClimbingSystem.tick(p);
          h.assertTrue(
              !p.onClimbable()
                  && !d.body.climbEngaged
                  && !d.body.climbExhausted
                  && p.getDeltaMovement().y == 0.42
                  && p.fallDistance == 2
                  && d.stamina.current == stamina
                  && d.left.endurance.current == arm,
              net.minecraft.network.chat.Component.literal("a one-block step never takes grip"));
        }
      }
    }
    h.succeed();
  }

  private static void checkLanding(GameTestHelper h, TestPlayer p, double top) {
    int edge = p.blockPosition().getX() + 1;
    for (int i = 0; i < 40; i++) {
      gripStep(p, Grip.CLIMBING);
      if (p.getY() >= top && p.getBoundingBox().maxX > edge) break;
    }
    ClimbingSystem.request(p, Grip.OFF);
    p.move(MoverType.SELF, new net.minecraft.world.phys.Vec3(0, -0.5, 0));
    h.assertTrue(
        p.onGround()
            && Math.abs(p.getY() - top) < 1e-5
            && p.level().noCollision(p, p.getBoundingBox()),
        net.minecraft.network.chat.Component.literal("mantle finds footing without walking"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void climbOntoWallTop(GameTestHelper h) {
    var p = ledgePlayer(h);
    wall(p, 3);
    checkLanding(h, p, p.blockPosition().getY() + 3);
  }

  @ConditioningGameTest(template = "empty")
  public static void climbOntoSlab(GameTestHelper h) {
    var p = ledgePlayer(h);
    var base = p.blockPosition();
    wall(p, 1);
    p.level().setBlockAndUpdate(base.east().above(), Blocks.STONE_SLAB.defaultBlockState());
    p.setPos(p.getX(), base.getY() + 0.25, p.getZ());
    checkLanding(h, p, base.getY() + 1.5);
  }

  @ConditioningGameTest(template = "empty")
  public static void hangAndLookAwayBeforeLanding(GameTestHelper h) {
    var p = ledgePlayer(h);
    wall(p, 2);
    double top = p.blockPosition().getY() + 2;
    p.setPos(p.getX(), top - 0.75, p.getZ());
    gripStep(p, Grip.CLIMBING);
    var position = p.position();
    gripStep(p, Grip.HANGING);
    p.setYRot(90);
    for (int i = 0; i < 20; i++) gripStep(p, Grip.HANGING);
    h.assertTrue(
        p.onClimbable() && p.position().distanceTo(position) < 1e-5 && p.getYRot() == 90,
        net.minecraft.network.chat.Component.literal(
            "hanging interrupts a pull-up immediately and allows looking away"));
    checkLanding(h, p, top);
  }

  @ConditioningGameTest(template = "empty")
  public static void removedWallReleasesHang(GameTestHelper h) {
    var p = ledgePlayer(h);
    var base = p.blockPosition();
    wall(p, 4);
    gripStep(p, Grip.CLIMBING);
    gripStep(p, Grip.HANGING);
    double y = p.getY();
    for (int i = 0; i < 4; i++)
      p.level().setBlockAndUpdate(base.east().above(i), Blocks.AIR.defaultBlockState());
    gripStep(p, Grip.HANGING);
    h.assertTrue(
        !p.onClimbable() && !p.getData(ModAttachments.PLAYER).body.climbEngaged && p.getY() < y,
        net.minecraft.network.chat.Component.literal("a removed wall cannot support a hang"));
    h.succeed();
  }

  private static void checkHangCost(GameTestHelper h, double climb, double hang, String resource) {
    h.assertTrue(
        climb > 0 && Math.abs(hang / climb - 0.75) < 0.01,
        net.minecraft.network.chat.Component.literal(
            resource + " hanging cost should be 75% of climbing: " + hang + " / " + climb));
  }

  @ConditioningGameTest(template = "empty")
  public static void hangCostsThreeQuartersOfClimbing(GameTestHelper h) {
    var p = ledgePlayer(h);
    wall(p, 5);
    tick(p); // Establish the movement baseline so ascent includes the per-block cost.
    var d = p.getData(ModAttachments.PLAYER);
    double stamina = d.stamina.current, legs = d.body.legs.current;
    double left = d.left.endurance.current, right = d.right.endurance.current;
    gripStep(p, Grip.CLIMBING);
    double afterClimb = d.stamina.current, legsAfter = d.body.legs.current;
    double leftAfter = d.left.endurance.current, rightAfter = d.right.endurance.current;
    double distance = d.body.sessionClimbDistance;
    gripStep(p, Grip.HANGING);
    checkHangCost(h, stamina - afterClimb, afterClimb - d.stamina.current, "stamina");
    checkHangCost(h, legs - legsAfter, legsAfter - d.body.legs.current, "legs");
    checkHangCost(h, left - leftAfter, leftAfter - d.left.endurance.current, "left arm");
    checkHangCost(h, right - rightAfter, rightAfter - d.right.endurance.current, "right arm");
    h.assertTrue(
        distance > 0 && d.body.sessionClimbDistance == distance && d.body.activity.equals("hanging"),
        net.minecraft.network.chat.Component.literal("hanging adds no climbing distance"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void controlledWallSlide(GameTestHelper h) {
    var p = ledgePlayer(h);
    wall(p, 7);
    p.setPos(p.getX(), p.getY() + 3, p.getZ());
    gripStep(p, Grip.CLIMBING);
    gripStep(p, Grip.HANGING);
    p.setYRot(90);
    var start = p.position();
    for (int i = 1; i <= 20; i++) {
      gripStep(p, Grip.SLIDING);
      h.assertTrue(
          p.onClimbable() && p.position().distanceTo(start.add(0, -0.05 * i, 0)) < 1e-5,
          net.minecraft.network.chat.Component.literal(
              "controlled descent follows the original wall at one block per second"));
    }
    double y = p.getY();
    gripStep(p, Grip.HANGING);
    h.assertTrue(
        p.onClimbable() && Math.abs(p.getY() - y) < 1e-5,
        net.minecraft.network.chat.Component.literal("hanging stops a slide immediately"));
    gripStep(p, Grip.CLIMBING);
    h.assertTrue(
        p.getY() > y,
        net.minecraft.network.chat.Component.literal("can resume climbing after sliding"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void exhaustedSlideFallsFreely(GameTestHelper h) {
    var p = ledgePlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    wall(p, 7);
    p.setPos(p.getX(), p.getY() + 3, p.getZ());
    gripStep(p, Grip.CLIMBING);
    gripStep(p, Grip.SLIDING);
    double y = p.getY();
    d.stamina.current = 0;
    p.fallDistance = 2;
    gripStep(p, Grip.SLIDING);
    double drop = y - p.getY();
    h.assertTrue(
        d.body.climbExhausted
            && !d.body.climbEngaged
            && !p.onClimbable()
            && drop > 0.05
            && p.fallDistance >= 2,
        net.minecraft.network.chat.Component.literal(
            "exhaustion releases slide without cancelling fall distance"));
    y = p.getY();
    gripStep(p, Grip.SLIDING);
    h.assertTrue(
        !p.onClimbable() && y - p.getY() > drop,
        net.minecraft.network.chat.Component.literal("gravity accelerates the unassisted fall"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void blockedMantleNeedsHeadroom(GameTestHelper h) {
    var p = ledgePlayer(h);
    var base = p.blockPosition();
    wall(p, 2);
    p.setPos(p.getX(), base.getY() + 1.5, p.getZ());
    p.level().setBlockAndUpdate(base.east().above(3), Blocks.STONE.defaultBlockState());
    gripStep(p, Grip.HANGING);
    h.assertTrue(
        p.onClimbable(), net.minecraft.network.chat.Component.literal("can hang below the overhang"));
    for (int i = 0; i < 15; i++) {
      gripStep(p, Grip.CLIMBING);
      h.assertTrue(
          p.getBoundingBox().maxX <= base.getX() + 1 + 1e-5
              && p.level().noCollision(p, p.getBoundingBox()),
          net.minecraft.network.chat.Component.literal("cannot mantle through a low overhang"));
    }
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void paidCeilingHoldAndExhaustion(GameTestHelper h) {
    var p = new TestPlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    var base = p.blockPosition();
    wall(p, 5);
    p.setPos(p.getX(), base.getY() + 0.2, p.getZ());
    p.level().setBlockAndUpdate(base.above(2), Blocks.STONE.defaultBlockState());
    double y = p.getY();
    tick(p);
    for (int i = 0; i < 100; i++) {
      ClimbingSystem.request(p, true);
      ClimbingSystem.tick(p);
      p.move(MoverType.SELF, p.getDeltaMovement());
      tick(p);
    }
    h.assertTrue(
        Math.abs(p.getY() - y) < 1e-5,
        net.minecraft.network.chat.Component.literal("ceiling blocks displacement"));
    h.assertTrue(
        d.stamina.current < 46 && d.left.endurance.current < 24 && d.right.endurance.current < 24,
        net.minecraft.network.chat.Component.literal(
            "stationary grip pays every tick without recovering"));
    h.assertTrue(
        d.body.activity.equals("hanging"),
        net.minecraft.network.chat.Component.literal("blocked grip is visibly hanging"));
    d.left.endurance.current = 0;
    ClimbingSystem.tick(p);
    h.assertTrue(
        !p.onClimbable() && d.body.climbExhausted,
        net.minecraft.network.chat.Component.literal("exhaustion releases grip"));
    d.left.endurance.current = 30;
    d.stamina.current = 50;
    p.fallDistance = 6;
    ClimbingSystem.tick(p);
    h.assertTrue(
        p.fallDistance == 6 && !p.onClimbable(),
        net.minecraft.network.chat.Component.literal(
            "held key cannot reattach after exhaustion or cancel a fall"));
    ClimbingSystem.request(p, false);
    ClimbingSystem.request(p, true);
    h.assertTrue(
        p.onClimbable(),
        net.minecraft.network.chat.Component.literal("release key explicitly re-arms grip"));
    h.succeed();
  }

  private static double walk(GameTestHelper h, int ticks) {
    var p = new TestPlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    tick(p);
    for (int i = 0; i < ticks; i++) {
      p.setPos(p.getX() + 0.215, p.getY(), p.getZ());
      tick(p);
    }
    for (int i = 0; i < 60; i++) tick(p);
    double xp = 0;
    for (var entry : d.body.history) xp += entry.getDoubleOr("cardioXp", 0.0);
    com.mojang.logging.LogUtils.getLogger()
        .info(
            "RELEASE_REGRESSION walk ticks={} cardioXp={} records={}",
            ticks,
            xp,
            d.body.history.size());
    return xp;
  }

  @ConditioningGameTest(template = "empty")
  public static void longerWalkKeepsCompletedRewards(GameTestHelper h) {
    double shortXp = walk(h, 700), longXp = walk(h, 3600);
    h.assertTrue(
        shortXp > 0 && longXp > shortXp * 3,
        net.minecraft.network.chat.Component.literal(
            "long walking retains earlier rewards and continues improving"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void oneClimbOneDetailedRecord(GameTestHelper h) {
    var p = new TestPlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    wall(p, 25);
    tick(p);
    for (int i = 0; i < 100; i++) {
      ClimbingSystem.request(p, true);
      ClimbingSystem.tick(p);
      p.move(MoverType.SELF, p.getDeltaMovement());
      tick(p);
    }
    ClimbingSystem.request(p, false);
    p.setDeltaMovement(0, 0, 0);
    for (int i = 0; i < 60; i++) tick(p);
    var last = d.body.lastSession;
    h.assertTrue(
        d.body.history.size() == 1 && last.getStringOr("activity", "").equals("climbing"),
        net.minecraft.network.chat.Component.literal("one coordinated climb creates one record"));
    h.assertTrue(
        last.getDoubleOr("climbingXp", 0.0) > 0
            && last.contains("leftCost")
            && last.contains("rightCost"),
        net.minecraft.network.chat.Component.literal("record contains body and both arm details"));
    h.assertTrue(
        last.contains("outcome") && last.contains("reason") && last.contains("finishedAt"),
        net.minecraft.network.chat.Component.literal("record explains outcome and completion"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void stationaryDiveAndToolsHaveLiveFeedback(GameTestHelper h) {
    var p = new TestPlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    p.water = true;
    p.setAirSupply(300);
    tick(p);
    for (int i = 1; i <= 150; i++) {
      p.setAirSupply(300 - i);
      tick(p);
    }
    var snapshot = BodySnapshots.resources(p, d);
    h.assertTrue(
        snapshot.getBooleanOr("lungTraining", false)
            && snapshot.getStringOr("sessionActivity", "").equals("diving")
            && snapshot.getIntOr("sessionTicks", 0) >= 150
            && Math.abs(snapshot.getDoubleOr("intensity", 0.0) - 0.5) < 1e-5,
        net.minecraft.network.chat.Component.literal(
            "stationary breathing reports real time and intensity"));
    p.water = false;
    d.body.breathActive = false;
    ArmSystem.act(p, net.minecraft.world.InteractionHand.MAIN_HAND, 2, 2, true);
    tick(p);
    snapshot = BodySnapshots.resources(p, d);
    h.assertTrue(
        snapshot.getStringOr("sessionActivity", "").equals("right_arm")
            && snapshot.getDoubleOr("sessionCost", 0.0) > 0,
        net.minecraft.network.chat.Component.literal("tool-only activity is shown live"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void passiveWaterDriftDoesNotTrainMovement(GameTestHelper h) {
    var p = new TestPlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    p.water = true;
    p.setAirSupply(300);
    MovementTracker.requestInput(p, false);
    tick(p);
    for (int i = 0; i < 100; i++) {
      p.setPos(p.getX() + 0.1, p.getY(), p.getZ());
      tick(p);
    }
    h.assertTrue(
        d.body.sessionLoad == 0 && d.body.pending.getOrDefault(CARDIO, 0.0) == 0,
        net.minecraft.network.chat.Component.literal(
            "water displacement without input produces no locomotion training"));
    for (int i = 0; i < 50; i++) {
      MovementTracker.requestInput(p, true);
      p.setPos(p.getX() + 0.2, p.getY(), p.getZ());
      tick(p);
    }
    h.assertTrue(
        d.body.sessionLoad > 0 && d.body.pending.getOrDefault(CARDIO, 0.0) > 0,
        net.minecraft.network.chat.Component.literal("active swimming produces real training"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void cancelledBreathCannotPayAfterReplenishing(GameTestHelper h) {
    var p = new TestPlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    p.water = true;
    p.setAirSupply(300);
    tick(p);
    for (int i = 1; i <= 150; i++) {
      p.setAirSupply(300 - i);
      tick(p);
    }
    d.body.diveDamaged = d.body.breathInvalid = true;
    p.water = false;
    p.setAirSupply(300);
    tick(p);
    h.assertTrue(
        d.body.abilities.get(LUNGS).xp == 0
            && d.body.lastSession.getStringOr("outcome", "").equals("drowning"),
        net.minecraft.network.chat.Component.literal(
            "cancelled breath never awards XP after surface reset"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void diagonalClimbAndInputCodec(GameTestHelper h) {
    var p = new TestPlayer(h);
    wall(p, 5);
    p.setYRot(-45);
    ClimbingSystem.request(p, true);
    h.assertTrue(
        p.onClimbable(),
        net.minecraft.network.chat.Component.literal("diagonal facing can grip the wall"));
    var buf =
        new net.minecraft.network.RegistryFriendlyByteBuf(
            io.netty.buffer.Unpooled.buffer(), h.getLevel().registryAccess());
    try {
      for (var grip : Grip.values()) {
        for (boolean moving : new boolean[] {false, true}) {
          var input = new ClimbInputPayload(grip, moving);
          ClimbInputPayload.STREAM_CODEC.encode(buf, input);
          h.assertTrue(
              ClimbInputPayload.STREAM_CODEC.decode(buf).equals(input),
              net.minecraft.network.chat.Component.literal(
                  "intent codec preserves grip mode and independent movement input"));
        }
      }
    } finally {
      buf.release();
    }
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void visibleFirstAdaptationAndV3Migration(GameTestHelper h) {
    var d = new PlayerConditioningData();
    d.body.abilities.get(LUNGS).grant(100, LUNGS);
    d.body.abilities.get(CLIMBING).grant(100, CLIMBING);
    h.assertTrue(
        DerivedPerformance.breathBonus(d.body) >= 8,
        net.minecraft.network.chat.Component.literal(
            "first lung adaptation adds a visible air duration"));
    h.assertTrue(
        ClimbingSystem.speed(d.body.value(CLIMBING)) >= ClimbingSystem.speed(1) * 1.024,
        net.minecraft.network.chat.Component.literal("first climbing adaptation is measurable"));
    var tag = d.serializeNBT(h.getLevel().registryAccess());
    tag.putInt("version", 3);
    var body = tag.getCompoundOrEmpty("body");
    body.remove("sessionPeakFatigue");
    body.remove("sessionRecovered");
    body.remove("breathInvalid");
    var copy = new PlayerConditioningData();
    copy.deserializeNBT(h.getLevel().registryAccess(), tag);
    h.assertTrue(
        copy.body.value(LUNGS) == d.body.value(LUNGS) && copy.body.sessionPeakFatigue == 0,
        net.minecraft.network.chat.Component.literal(
            "version 3 save retains adaptations and supplies new defaults"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void recoveryFeedbackUsesValidTraining(GameTestHelper h) {
    var d = new PlayerConditioningData();
    var valid = BodyTrainingSystem.feedback(d.body, "sprinting", 40, 160, 0.8);
    valid.putDouble("cardioXp", 10);
    d.body.complete(valid);
    var light = BodyTrainingSystem.feedback(d.body, "walking", 1, 10, 0.02);
    light.putString("outcome", "too_light");
    d.body.complete(light);
    d.body.recoveryCredit = 10;
    d.body.trainingKinds = 3;
    BodyTrainingSystem.recovered(d);
    h.assertTrue(
        d.body.lastSession.getDoubleOr("recoveryXp", 0.0) == 0
            && d.body.lastSession.getStringOr("outcome", "").equals("too_light"),
        net.minecraft.network.chat.Component.literal(
            "low-load activity does not claim earlier recovery reward"));
    h.assertTrue(
        d.body.history.getLast().getDoubleOr("recoveryXp", 0.0) == 10,
        net.minecraft.network.chat.Component.literal(
            "cumulative recovery belongs to most recent valid training"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void apiSnapshotsAndSpendOnly(GameTestHelper h) {
    var api = PhysicalProgressionAPI.get();
    var p = new TestPlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    var before = api.getResources(p);
    var attributes = api.getAttributes(p);
    var id = UUID.randomUUID();
    var cost = new ResourceCost(3, 2, 1, 4);
    h.assertTrue(
        api.tryConsume(p, id, cost) == Result.APPLIED
            && api.tryConsume(p, id, cost) == Result.DUPLICATE
            && api.recordTraining(p, new Training(id, Exercise.FULL_BODY, cost, 1))
                == Result.DUPLICATE,
        net.minecraft.network.chat.Component.literal("a spend ID cannot be reused for training"));
    var after = api.getResources(p);
    h.assertTrue(
        before.stamina().current() == before.stamina().maximum()
            && before.stamina().current() - after.stamina().current() == 3
            && before.legs().current() - after.legs().current() == 2
            && before.leftArm().current() - after.leftArm().current() == 1
            && before.rightArm().current() - after.rightArm().current() == 4
            && attributes.cardio() == d.body.value(CARDIO)
            && attributes.leftArmStrength() == d.left.strength
            && attributes.rightArmStrength() == d.right.strength,
        net.minecraft.network.chat.Component.literal("snapshots keep the original resource values"));
    h.assertTrue(
        !api.getTrainingState(p).active() && d.body.pending.isEmpty()
            && d.left.endurance.load == 0 && d.right.endurance.load == 0,
        net.minecraft.network.chat.Component.literal("spending alone adds no training stimulus"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void apiInsufficientCostIsAtomicAndRetryable(GameTestHelper h) {
    var api = PhysicalProgressionAPI.get();
    var p = new TestPlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    d.right.endurance.current = 0;
    var before = api.getResources(p);
    var training = new Training(UUID.randomUUID(), Exercise.PULL, new ResourceCost(4, 1, 2, 2), 1);
    h.assertTrue(
        api.recordTraining(p, training) == Result.INSUFFICIENT
            && api.getResources(p).equals(before)
            && !api.getTrainingState(p).active()
            && d.left.endurance.load == 0 && d.body.pending.isEmpty(),
        net.minecraft.network.chat.Component.literal("one exhausted arm blocks the entire charge"));
    d.right.endurance.current = 2;
    h.assertTrue(
        api.recordTraining(p, training) == Result.APPLIED
            && api.getResources(p).rightArm().current() == 0
            && d.left.endurance.load > 0 && d.right.endurance.load > 0,
        net.minecraft.network.chat.Component.literal("a declined request can succeed after recovery"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void apiTrainingSettlesOnce(GameTestHelper h) {
    var api = PhysicalProgressionAPI.get();
    var p = new TestPlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    var cost = new ResourceCost(25, 12, 0, 0);
    var id = UUID.randomUUID();
    var training = new Training(id, Exercise.CARDIO, cost, 1);
    var before = api.getResources(p);
    h.assertTrue(
        api.recordTraining(p, training) == Result.APPLIED
            && api.getTrainingState(p).active() && api.getTrainingState(p).load() == 25
            && d.body.abilities.get(CARDIO).xp == 0,
        net.minecraft.network.chat.Component.literal("training is pending until normal settlement"));
    double pending = d.body.pending.getOrDefault(CARDIO, 0.0);
    h.assertTrue(
        pending > 0 && api.recordTraining(p, training) == Result.DUPLICATE
            && api.tryConsume(p, id, cost) == Result.DUPLICATE
            && before.stamina().current() - api.getResources(p).stamina().current() == 25
            && d.body.pending.getOrDefault(CARDIO, 0.0) == pending,
        net.minecraft.network.chat.Component.literal("replaying a training ID adds no cost or growth"));
    int delay = physical_progression.config.ConditioningConfig.SESSION_DELAY.get();
    for (int i = 0; i < delay + 5; i++) tick(p);
    h.assertTrue(
        !api.getTrainingState(p).active() && d.body.history.size() == 1
            && d.body.abilities.get(CARDIO).xp > 0 && d.body.pending.isEmpty(),
        net.minecraft.network.chat.Component.literal("one workout settles once through idle ticks"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void apiReplayProtectionSurvivesReload(GameTestHelper h) {
    var api = PhysicalProgressionAPI.get();
    var p = new TestPlayer(h);
    var d = p.getData(ModAttachments.PLAYER);
    var training = new Training(UUID.randomUUID(), Exercise.LOWER_BODY, new ResourceCost(4, 3, 0, 0), 1);
    h.assertTrue(
        api.recordTraining(p, training) == Result.APPLIED,
        net.minecraft.network.chat.Component.literal("the original workout is accepted"));
    var saved = d.body.save();
    var other = new TestPlayer(h);
    h.assertTrue(
        api.recordTraining(other, training) == Result.APPLIED,
        net.minecraft.network.chat.Component.literal("request IDs are scoped to one player"));
    var restored = new TestPlayer(h);
    restored.getData(ModAttachments.PLAYER).body.read(saved);
    var before = api.getResources(restored);
    h.assertTrue(
        api.recordTraining(restored, training) == Result.DUPLICATE
            && api.getResources(restored).equals(before)
            && api.getTrainingState(restored).load() == 4,
        net.minecraft.network.chat.Component.literal("reloaded player data rejects the same workout"));
    h.succeed();
  }

  @ConditioningGameTest(template = "empty")
  public static void apiRejectsInvalidAndCreativeTraining(GameTestHelper h) {
    var api = PhysicalProgressionAPI.get();
    // This test player has no packet listener to receive a game mode change.
    var p = new TestPlayer(h) {
      @Override
      public boolean isCreative() {
        return true;
      }
    };
    var before = api.getResources(p);
    var id = UUID.randomUUID();
    var cost = new ResourceCost(3, 0, 2, 2);
    for (Runnable invalid : new Runnable[] {
      () -> new ResourceCost(-1, 0, 0, 0),
      () -> new ResourceCost(1, Double.NaN, 0, 0),
      () -> new ResourceCost(0, 0, 0, 0),
      () -> new Training(id, Exercise.UPPER_BODY, cost, 0),
      () -> new Training(id, Exercise.UPPER_BODY, cost, Double.POSITIVE_INFINITY),
      () -> new Training(id, Exercise.UPPER_BODY, cost, 9),
      () -> new Training(id, Exercise.LOWER_BODY, cost, 1)
    }) {
      boolean rejected = false;
      try {
        invalid.run();
      } catch (IllegalArgumentException expected) {
        rejected = true;
      }
      h.assertTrue(rejected, net.minecraft.network.chat.Component.literal("invalid input rejected"));
    }
    h.assertTrue(
        api.tryConsume(p, id, cost) == Result.INELIGIBLE
            && api.recordTraining(p, new Training(id, Exercise.UPPER_BODY, cost, 1))
                == Result.INELIGIBLE
            && api.getResources(p).equals(before) && !api.getTrainingState(p).active(),
        net.minecraft.network.chat.Component.literal("creative mode cannot spend or train"));
    h.succeed();
  }
}
