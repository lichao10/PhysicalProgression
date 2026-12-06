package physical_progression.mixin;

import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import physical_progression.client.ConditioningClient;

@Mixin(KeyboardInput.class)
abstract class HangingInputMixin extends ClientInput {
  @Inject(method = "tick", at = @At("TAIL"))
  private void physical_progression$holdStill(CallbackInfo ci) {
    if (ConditioningClient.hanging()) {
      keyPresses = Input.EMPTY;
      moveVector = Vec2.ZERO;
    } else if (ConditioningClient.climbing() && keyPresses.jump()) {
      // Space drives the climb motor, not a second vanilla jump off the ground.
      keyPresses = new Input(
          keyPresses.forward(), keyPresses.backward(), keyPresses.left(), keyPresses.right(),
          false, keyPresses.shift(), keyPresses.sprint());
    }
  }
}
