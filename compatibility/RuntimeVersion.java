package physical_progression.compat;

import net.neoforged.fml.loading.FMLLoader;

/** Query FML before any Minecraft classes or version-specific mixins are loaded. */
final class RuntimeVersion {
  static final String MINECRAFT = read();
  static final String PREFIX = "physical_progression.mc" + MINECRAFT.replace(".", "") + ".";

  private static String read() {
    try {
      Object info;
      try {
        var current = FMLLoader.class.getMethod("getCurrent").invoke(null);
        info = FMLLoader.class.getMethod("getVersionInfo").invoke(current);
      } catch (NoSuchMethodException oldFml) {
        info = FMLLoader.class.getMethod("versionInfo").invoke(null);
      }
      return (String) info.getClass().getMethod("mcVersion").invoke(info);
    } catch (ReflectiveOperationException failure) {
      throw new IllegalStateException("Cannot identify the Minecraft version", failure);
    }
  }

  private RuntimeVersion() {}
}
