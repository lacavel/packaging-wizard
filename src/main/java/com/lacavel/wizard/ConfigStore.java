package com.lacavel.wizard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Remembers answers between runs.
 *
 * <pre>
 * &lt;config dir&gt;/pkgwiz/
 * ├── global.json                         publisher, ISCC.exe location
 * └── projects/&lt;groupId&gt;.&lt;artifactId&gt;.json  one Descriptor per project
 * </pre>
 */
abstract class ConfigStore {

  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
  private static final Path CONFIG_DIR = resolveConfigDir();

  static Descriptor loadProject(ProjectInfo project) {
    Descriptor d = read(projectFile(project), Descriptor.class);
    return d != null ? d : new Descriptor();
  }

  static void saveProject(ProjectInfo project, Descriptor descriptor) {
    write(projectFile(project), descriptor);
  }

  /** Returns true if a saved descriptor existed and was deleted. */
  static boolean deleteProject(ProjectInfo project) throws IOException {
    return Files.deleteIfExists(projectFile(project));
  }

  static GlobalConfig loadGlobal() {
    GlobalConfig g = read(CONFIG_DIR.resolve("global.json"), GlobalConfig.class);
    return g != null ? g : new GlobalConfig();
  }

  static void saveGlobal(GlobalConfig config) {
    write(CONFIG_DIR.resolve("global.json"), config);
  }

  /** Deletes the whole pkgwiz config directory. Returns false if there was nothing to delete. */
  static boolean deleteAll() throws IOException {
    if (!Files.exists(CONFIG_DIR)) return false;
    try (Stream<Path> paths = Files.walk(CONFIG_DIR)) {
      for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
    }
    return true;
  }

  static Path configDir() {
    return CONFIG_DIR;
  }

  private static Path projectFile(ProjectInfo project) {
    return CONFIG_DIR.resolve("projects").resolve(project.key() + ".json");
  }

  private static <T> T read(Path file, Class<T> type) {
    if (!Files.isRegularFile(file)) return null;
    try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
      return GSON.fromJson(r, type);
    } catch (Exception e) {
      // A corrupt or outdated file only costs us the remembered defaults.
      return null;
    }
  }

  private static void write(Path file, Object value) {
    try {
      Files.createDirectories(file.getParent());
      try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
        GSON.toJson(value, w);
      }
    } catch (IOException e) {
      System.err.println("Could not save " + file + ": " + e.getMessage());
    }
  }

  private static Path resolveConfigDir() {
    String base;
    if (Utils.isWindows()) base = System.getenv("APPDATA");
    else {
      base = System.getenv("XDG_CONFIG_HOME");
      if (base == null || base.isBlank()) base = System.getProperty("user.home") + "/.config";
    }
    return Paths.get(base, "pkgwiz");
  }
}
