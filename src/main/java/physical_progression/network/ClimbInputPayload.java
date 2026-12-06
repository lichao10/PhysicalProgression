package physical_progression.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import physical_progression.body.ClimbingSystem.Grip;

public record ClimbInputPayload(Grip grip, boolean moving) implements CustomPacketPayload {
  public static final Type<ClimbInputPayload> TYPE =
      new Type<>(ResourceLocation.fromNamespaceAndPath("physical_progression", "climb_input"));
  public static final StreamCodec<RegistryFriendlyByteBuf, ClimbInputPayload> STREAM_CODEC =
      StreamCodec.of(
          (buf, p) -> {
            buf.writeEnum(p.grip());
            buf.writeBoolean(p.moving());
          },
          buf -> new ClimbInputPayload(buf.readEnum(Grip.class), buf.readBoolean()));

  public Type<? extends CustomPacketPayload> type() {
    return TYPE;
  }
}
