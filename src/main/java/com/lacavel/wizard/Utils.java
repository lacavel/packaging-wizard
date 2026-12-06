package com.lacavel.wizard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.stream.Stream;

abstract class Utils {

  static boolean isWindows() {
    return System.getProperty("os.name").toLowerCase().contains("win");
  }

  /** Replaces characters that are not allowed in Windows file names. */
  static String toFileName(String input) {
    return input == null ? "" : input.replaceAll("[\\\\/:*?\"<>|]", "").trim();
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

  /** Recursively deletes a directory if it exists. */
  static void deleteTree(Path dir) throws IOException {
    if (!Files.exists(dir)) return;
    try (Stream<Path> paths = Files.walk(dir)) {
      for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
    }
  }

  /** Recursively copies a directory. */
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
