package com.lacavel.wizard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.stream.Stream;

abstract class Utils {

  static boolean isWindows() {
    return System.getProperty("os.name").toLowerCase().contains("win");
  }

  static String toFileName(String input) {
    return input == null ? "" : input.replaceAll("[\\\\/:*?\"<>|]", "").trim();
  }

  static String toSnakeCase(String input) {
    return joinWords(input, "_");
  }

  static String toKebabCase(String input) {
    return joinWords(input, "-");
  }

  /**
   * Splits on anything that is not a letter or digit and on camelCase boundaries, lowercases the
   * words and joins them with the separator. Non-ASCII letters are kept.
   */
  private static String joinWords(String input, String separator) {
    if (input == null) return "";
    String spaced =
        input
            .replaceAll("(\\p{Ll})(\\p{Lu})", "$1 $2")
            .replaceAll("(\\p{Lu})(\\p{Lu}\\p{Ll})", "$1 $2")
            .replaceAll("(\\p{L})(\\p{N})", "$1 $2")
            .replaceAll("(\\p{N})(\\p{L})", "$1 $2");
    return String.join(
        separator,
        Arrays.stream(spaced.split("[^\\p{L}\\p{N}]+"))
            .filter(w -> !w.isEmpty())
            .map(w -> w.toLowerCase(Locale.ROOT))
            .toList());
  }

  /** Finds an executable on PATH, honouring PATHEXT on Windows. */
  static Path findOnPath(String name) {
    String path = System.getenv("PATH");
    if (path == null) return null;
    String[] exts =
        isWindows()
            ? System.getenv().getOrDefault("PATHEXT", ".EXE;.CMD;.BAT").split(";")
            : new String[] {""};
    for (String dir : path.split(java.io.File.pathSeparator)) {
      if (dir.isBlank()) continue;
      for (String ext : exts) {
        Path candidate;
        try {
          candidate = Paths.get(dir.replace("\"", ""), name + ext.toLowerCase());
        } catch (Exception e) {
          continue;
        }
        if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) return candidate;
      }
    }
    return null;
  }

  static void deleteTree(Path dir) throws IOException {
    if (!Files.exists(dir)) return;
    try (Stream<Path> paths = Files.walk(dir)) {
      for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
    }
  }

  static void copyTree(Path source, Path target) throws IOException {
    try (Stream<Path> paths = Files.walk(source)) {
      for (Path p : paths.toList()) {
        Path dest = target.resolve(source.relativize(p).toString());
        if (Files.isDirectory(p)) Files.createDirectories(dest);
        else Files.copy(p, dest);
      }
    }
  }
}
