package physical_progression.client.screen;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import physical_progression.client.data.ClientConditioningData;

public final class PanelContext {
  public final GuiGraphicsExtractor g;
  public final ClientConditioningData data;
  public final int x, width, mouseX, mouseY;
  public int y;
  public final List<Component> tooltip = new ArrayList<>();

  public PanelContext(
      GuiGraphicsExtractor g,
      ClientConditioningData data,
      int x,
      int y,
      int width,
      int mx,
      int my) {
    this.g = g;
    this.data = data;
    this.x = x;
    this.y = y;
    this.width = width;
    mouseX = mx;
    mouseY = my;
  }

  public static String number(double value) {
    return String.format(Locale.ROOT, "%.2f", value);
  }

  public static String percent(double value) {
    return String.format(Locale.ROOT, "%.1f%%", value * 100);
  }

  public void heading(String key) {
    g.text(Minecraft.getInstance().font, Component.translatable(key), x, y, 0xFFFFD56A);
    g.fill(x, y + 12, x + width, y + 13, 0xFF555555);
    y += 20;
  }

  public boolean row(String key, String value, String tip) {
    var font = Minecraft.getInstance().font;
    String label = Component.translatable(key).getString();
    String display = font.plainSubstrByWidth(value, (int) (width * 0.55));
    int valueWidth = font.width(display);
    String shownLabel = font.plainSubstrByWidth(label, Math.max(25, width - valueWidth - 9));
    g.text(font, shownLabel, x, y, 0xFFDDDDDD);
    g.text(font, display, x + width - valueWidth, y, 0xFFFFFFFF);
    boolean hovered = mouseX >= x && mouseX < x + width && mouseY >= y - 1 && mouseY < y + 12;
    if (hovered && (tip != null || !shownLabel.equals(label) || !display.equals(value))) {
      g.fill(x, y + 10, x + width, y + 11, 0xFF8E835F);
      tooltip.add(Component.translatable(key));
      if (!display.equals(value)) tooltip.add(Component.literal(value));
      if (tip != null) tooltip.add(Component.translatable(tip));
    }
    y += 14;
    return hovered;
  }

  public void attr(String key) {
    if (row(
        "attribute.physical_progression." + key,
        number(data.attribute(key)),
        "tooltip.physical_progression." + key)) {
      tooltip.add(Component.literal(String.format(Locale.ROOT, "%.4f", data.attribute(key))));
      if (data.attribute(key + "Required") > 0)
        tooltip.add(
            Component.literal(
                number(data.attribute(key + "Xp"))
                    + " / "
                    + number(data.attribute(key + "Required"))
                    + " XP"));
    }
  }

  public void text(String key) {
    text(Component.translatable(key));
  }

  public void text(Component message) {
    var font = Minecraft.getInstance().font;
    y += 3;
    for (var line : font.split(message, width)) {
      g.text(font, line, x, y, 0xFFBBBBBB);
      y += font.lineHeight + 2;
    }
  }
}
