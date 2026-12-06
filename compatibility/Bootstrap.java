package physical_progression.compat;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

@Mod("physical_progression")
public final class Bootstrap {
  public Bootstrap(IEventBus bus, ModContainer mod, Dist dist) throws ReflectiveOperationException {
    Class.forName(RuntimeVersion.PREFIX + "Variant")
        .getMethod("start", IEventBus.class, ModContainer.class, boolean.class)
        .invoke(null, bus, mod, dist == Dist.CLIENT);
    System.out.println("Physical Progression loaded for Minecraft " + RuntimeVersion.MINECRAFT);
  }
}
