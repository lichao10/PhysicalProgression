package physical_progression.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;
import physical_progression.client.hud.ConditioningHud;
import physical_progression.client.screen.ConditioningScreen;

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

  private static final int GRAB_DELAY_TICKS = 4;
  private static int useTicks;
  private static boolean climbHeld, ascendingHeld, movementHeld;

  @SubscribeEvent
  public static void climb(ClientTickEvent.Pre e) {
    var mc = Minecraft.getInstance();
    if (mc.player == null) {
      climbHeld = ascendingHeld = movementHeld = false;
      useTicks = 0;
      return;
    }
    boolean playing = mc.gui.screen() == null;
    boolean jump = playing && mc.options.keyJump.isDown();
    boolean climb = playing && CLIMB.isDown();
    // Leave short clicks and both hands' item interactions to vanilla.
    boolean grab =
        playing
            && mc.options.keyUse.isDown()
            && mc.player.getMainHandItem().isEmpty()
            && mc.player.getOffhandItem().isEmpty()
            && !mc.player.isUsingItem();
    useTicks = grab ? Math.min(useTicks + 1, GRAB_DELAY_TICKS) : 0;
    boolean held = climb || useTicks == GRAB_DELAY_TICKS;
    boolean ascending = climb || held && jump;
    boolean moving =
        playing
            && (mc.options.keyUp.isDown()
                || mc.options.keyDown.isDown()
                || mc.options.keyLeft.isDown()
                || mc.options.keyRight.isDown()
                || jump);
    physical_progression.body.ClimbingSystem.request(mc.player, held, ascending);
    if (held != climbHeld
        || ascending != ascendingHeld
        || moving != movementHeld
        || (held || moving) && mc.player.tickCount % 5 == 0)
      net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
          new physical_progression.network.ClimbInputPayload(held, ascending, moving));
    climbHeld = held;
    ascendingHeld = ascending;
    movementHeld = moving;
    physical_progression.body.ClimbingSystem.tick(mc.player);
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
