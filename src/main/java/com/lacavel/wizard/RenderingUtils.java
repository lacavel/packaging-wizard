package com.lacavel.wizard;

import java.util.Random;
import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStringBuilder;
import org.jline.utils.AttributedStyle;

abstract class RenderingUtils {

  /**
   * Prints the lines in a box; the first line is the title. Lines wider than the terminal overflow.
   */
  static void boxFit(Terminal terminal, String[] content) {
    terminal.writer().print("\n");
    int width = terminal.getWidth() > 0 ? terminal.getWidth() : 80;
    for (int i = 0; i < content.length; i++) {
      String line = content[i];
      int visible = AttributedString.stripAnsi(line).length();
      if (i == 0)
        terminal
            .writer()
            .println(
                stylizeString("┌ ", null)
                    + line
                    + " "
                    + stylizeString("─".repeat(Math.max(0, width - visible - 4)) + "┐", null));
      else
        terminal
            .writer()
            .println(
                stylizeString("├ ", null)
                    + line
                    + stylizeString(" ".repeat(Math.max(0, width - visible - 3)) + "│", null));
    }

    terminal.writer().println(stylizeString("└" + "─".repeat(Math.max(0, width - 2)) + "┘", null));
    terminal.flush();
  }

  private static Integer cachedColor = null;

  static String stylizeString(String input, Integer style) {
    int[] colors = {
      AttributedStyle.BLUE,
      AttributedStyle.CYAN,
      AttributedStyle.MAGENTA,
      AttributedStyle.RED,
      AttributedStyle.YELLOW
    };

    if (cachedColor == null) cachedColor = colors[new Random().nextInt(colors.length)];

    return new AttributedStringBuilder()
        .style(AttributedStyle.DEFAULT.foreground(style == null ? cachedColor : style).bold())
        .append(input)
        .toAnsi();
  }
}
