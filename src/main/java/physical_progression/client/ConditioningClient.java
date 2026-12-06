package physical_progression.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;
import physical_progression.body.ClimbingSystem;
import physical_progression.body.ClimbingSystem.Grip;
import physical_progression.client.hud.ConditioningHud;
import physical_progression.client.screen.ConditioningScreen;
import physical_progression.config.ConditioningClientConfig;

@EventBusSubscriber(modid = "physical_progression", value = Dist.CLIENT)
public final class ConditioningClient {
  private static final KeyMapping.Category CATEGORY =
      KeyMapping.Category.register(Identifier.fromNamespaceAndPath("physical_progression", "general"));
  public static final KeyMapping OPEN_SCREEN =
      new KeyMapping(
          "key.physical_progression.open",
          KeyConflictContext.IN_GAME,
          InputConstants.Type.KEYSYM,
          GLFW.GLFW_KEY_C,
          CATEGORY);

  public static final KeyMapping CLIMB =
      new KeyMapping(
          "key.physical_progression.climb",
          KeyConflictContext.IN_GAME,
          InputConstants.Type.KEYSYM,
          GLFW.GLFW_KEY_V,
          CATEGORY);

  private static Grip grip = Grip.OFF;
  private static Object playerIdentity;
  private static Vec3 releasedWall;
  private static boolean climbDown, jumpDown, movementHeld, suppressUse;

  public static boolean climbingEnabled() {
    return ConditioningClientConfig.CLIMB_ENABLED.get();
  }

  public static boolean climbing() {
    return grip == Grip.CLIMBING;
  }

  public static boolean hanging() {
    return grip == Grip.HANGING;
  }

  @SubscribeEvent
  public static void climb(ClientTickEvent.Pre e) {
    var mc = Minecraft.getInstance();
    if (mc.player != playerIdentity) {
      playerIdentity = mc.player;
      releasedWall = null;
      grip = Grip.OFF;
      climbDown = jumpDown = movementHeld = suppressUse = false;
    }
    boolean clicked = false;
    while (CLIMB.consumeClick()) clicked = true;
    if (mc.player == null) return;

    var previous = grip;
    boolean playing = mc.gui.screen() == null;
    boolean jump = playing && mc.options.keyJump.isDown();
    boolean toggle = !climbDown && (clicked || CLIMB.isDown());
    climbDown = CLIMB.isDown();
    if (!mc.options.keyUse.isDown()) suppressUse = false;
    if (playing && toggle) {
      boolean enabled = !climbingEnabled();
      ConditioningClientConfig.CLIMB_ENABLED.set(enabled);
      ConditioningClientConfig.SPEC.save();
      releasedWall = null;
      mc.player.sendOverlayMessage(
          Component.translatable(
              enabled ? "ui.physical_progression.climb_on" : "ui.physical_progression.climb_off"));
    }

    boolean pressedJump = jump && !jumpDown;
    jumpDown = jump;
    if (!climbingEnabled()) {
      grip = Grip.OFF;
    } else if (playing && grip != Grip.OFF
        && mc.player.getMainHandItem().isEmpty()
        && mc.player.getOffhandItem().isEmpty()
        && !mc.player.isUsingItem()
        && mc.options.keyUse.consumeClick()) {
      // A deliberate drop must not turn back into a slide on the next tick.
      if (hanging()) {
        releasedWall = ClimbingSystem.wallDirection(mc.player);
        grip = Grip.OFF;
      } else grip = Grip.HANGING;
      suppressUse = true;
    } else if (hanging()) {
      // Ignore menu input but keep the grip and its server heartbeat active.
      if (pressedJump) grip = Grip.CLIMBING;
    } else {
      if (releasedWall != null
          && (mc.player.onGround() && pressedJump
              || !ClimbingSystem.wallInReach(mc.player, releasedWall))) releasedWall = null;
      boolean slide = !mc.player.onGround()
          && (grip != Grip.OFF || mc.player.getDeltaMovement().y < 0);
      if (!jump && !slide) grip = Grip.OFF;
      else if (grip != Grip.OFF
          || (playing && releasedWall == null
              && ClimbingSystem.wallInReach(mc.player, ClimbingSystem.wallDirection(mc.player))))
        grip = jump ? Grip.CLIMBING : Grip.SLIDING;
    }

    if (grip != Grip.OFF) {
      ClimbingSystem.request(mc.player, grip);
      if (!ClimbingSystem.tick(mc.player)) {
        if (previous != Grip.OFF) releasedWall = ClimbingSystem.wallDirection(mc.player);
        grip = Grip.OFF;
        ClimbingSystem.request(mc.player, Grip.OFF);
      }
    } else if (previous != Grip.OFF) ClimbingSystem.request(mc.player, Grip.OFF);
    boolean moving =
        playing
            && !hanging()
            && (mc.options.keyUp.isDown()
                || mc.options.keyDown.isDown()
                || mc.options.keyLeft.isDown()
                || mc.options.keyRight.isDown()
                || jump);
    if (grip != previous
        || moving != movementHeld
        || (grip != Grip.OFF || moving) && mc.player.tickCount % 5 == 0)
      net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
          new physical_progression.network.ClimbInputPayload(grip, moving));
    movementHeld = moving;
  }

  @SubscribeEvent
  public static void use(InputEvent.InteractionKeyMappingTriggered e) {
    // Vanilla retries Use while held. Keep the same click from also opening a block.
    if (suppressUse && e.isUseItem()) {
      e.setSwingHand(false);
      e.setCanceled(true);
    }
  }

  @SubscribeEvent
  public static void layers(RegisterGuiLayersEvent e) {
    e.registerAboveAll(
        Identifier.fromNamespaceAndPath("physical_progression", "hud"), ConditioningHud::render);
  }

  @SubscribeEvent
  public static void keys(RegisterKeyMappingsEvent e) {
    e.register(OPEN_SCREEN);
    e.register(CLIMB);
  }

  @SubscribeEvent
  public static void tick(ClientTickEvent.Post e) {
    var mc = Minecraft.getInstance();
    while (OPEN_SCREEN.consumeClick())
      if (mc.player != null && mc.gui.screen() == null) mc.gui.setScreen(new ConditioningScreen());
    ConditioningHud.tick();
  }
}
