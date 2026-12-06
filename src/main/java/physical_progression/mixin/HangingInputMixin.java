package physical_progression.mixin;

import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import physical_progression.client.ConditioningClient;

@Mixin(KeyboardInput.class)
abstract class HangingInputMixin extends Input {
  @Inject(method = "tick", at = @At("TAIL"))
  private void physical_progression$holdStill(
      boolean sneaking, float sneakingSpeedMultiplier, CallbackInfo ci) {
    if (ConditioningClient.hanging()) {
      up = down = left = right = jumping = shiftKeyDown = false;
      forwardImpulse = leftImpulse = 0;
    } else if (ConditioningClient.climbing()) {
      // Space drives the climb motor, not a second vanilla jump off the ground.
      jumping = false;
    }
  }
}
