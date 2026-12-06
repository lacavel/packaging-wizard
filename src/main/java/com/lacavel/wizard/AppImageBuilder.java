package com.lacavel.wizard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;

/**
 * Platform-independent step: turns the jar into a self-contained app image (native launcher plus a
 * bundled Java runtime) with jpackage. Platform backends then wrap the image in an installer.
 */
class AppImageBuilder {

  private final Path jpackage;
  private final Path jdeps;

  private AppImageBuilder(Path jpackage, Path jdeps) {
    this.jpackage = jpackage;
    this.jdeps = jdeps;
  }

  /** Locates jpackage up front so a missing JDK fails before any prompt. */
  static AppImageBuilder locate() throws PackagingException {
    Path jpackage = findJdkTool("jpackage");
    if (jpackage == null)
      throw new PackagingException("jpackage not found: install a JDK 17+ and set JAVA_HOME to it");
    return new AppImageBuilder(jpackage, findJdkTool("jdeps"));
  }

  Path build(
      Descriptor d,
      ProjectInfo project,
      MavenBuild.Artifact artifact,
      List<String> platformArgs,
      Path buildDir)
      throws PackagingException {
    // jpackage ships everything in --input, so stage only what the app needs.
    Path input = buildDir.resolve("input");
    Path imageDest = buildDir.resolve("image");
    try {
      Files.createDirectories(input);
      Files.copy(artifact.jar(), input.resolve(artifact.jar().getFileName()));
      if (artifact.libDir() != null) Utils.copyTree(artifact.libDir(), input.resolve("lib"));
    } catch (IOException e) {
      throw new PackagingException("Could not stage the jar: " + e.getMessage());
    }

    List<String> cmd = new ArrayList<>(List.of(jpackage.toString(), "--type", "app-image"));
    add(cmd, "--name", d.launcherName());
    add(cmd, "--input", input.toString());
    add(cmd, "--main-jar", artifact.jar().getFileName().toString());
    if (!hasMainClassAttribute(artifact.jar())) {
      if (project.mainClass() == null)
        throw new PackagingException(
            artifact.jar().getFileName()
                + " has no Main-Class in its manifest and the pom has no exec.mainClass property");
      add(cmd, "--main-class", project.mainClass());
    }
    add(cmd, "--app-version", d.version());
    add(cmd, "--vendor", d.publisher());
    add(cmd, "--description", project.description() != null ? project.description() : d.appName());
    add(cmd, "--dest", imageDest.toString());
    if (d.appIcon() != null) add(cmd, "--icon", d.appIcon());
    if (d.trimRuntime()) {
      String modules = requiredModules(artifact, input);
      if (modules != null) add(cmd, "--add-modules", modules);
    }
    cmd.addAll(platformArgs);

    System.out.println("Creating app image with jpackage...");
    ProcessRunner.run(cmd, project.dir(), "jpackage");
    return imageDest.resolve(d.launcherName());
  }

  /**
   * Asks jdeps which JDK modules the app uses, so the bundled runtime can be trimmed. Returns null
   * (meaning: let jpackage bundle its default module set) if jdeps is unavailable or fails.
   */
  private String requiredModules(MavenBuild.Artifact artifact, Path input) {
    if (jdeps == null) {
      System.out.println("Warning: jdeps not found, bundling the full Java runtime");
      return null;
    }
    try {
      String version =
          ProcessRunner.capture(List.of(jdeps.toString(), "--version"), input, "jdeps").trim();
      String feature = version.split("[.+-]")[0];

      List<String> cmd =
          new ArrayList<>(
              List.of(jdeps.toString(), "-q", "--ignore-missing-deps", "--print-module-deps"));
      add(cmd, "--multi-release", feature);
      if (artifact.libDir() != null)
        add(cmd, "--class-path", input.resolve("lib").toString() + java.io.File.separator + "*");
      cmd.add(input.resolve(artifact.jar().getFileName()).toString());

      String out = ProcessRunner.capture(cmd, input, "jdeps").strip();
      String modules = out.lines().reduce((a, b) -> b).orElse("").trim();
      if (!modules.matches("[\\w.]+(,[\\w.]+)*")) {
        System.out.println(
            "Warning: unexpected jdeps output, bundling the full Java runtime:\n" + out);
        return null;
      }
      return modules + ",jdk.unsupported";
    } catch (PackagingException e) {
      System.out.println(
          "Warning: " + e.getMessage() + "\nBundling the full Java runtime instead.");
      return null;
    }
  }

  private static boolean hasMainClassAttribute(Path jar) {
    try (JarFile jf = new JarFile(jar.toFile())) {
      return jf.getManifest() != null
          && jf.getManifest().getMainAttributes().getValue("Main-Class") != null;
    } catch (IOException e) {
      return false;
    }
  }

  /** JAVA_HOME first, then the JDK running this tool, then PATH. */
  private static Path findJdkTool(String name) {
    String exe = Utils.isWindows() ? name + ".exe" : name;
    for (String home : new String[] {System.getenv("JAVA_HOME"), System.getProperty("java.home")}) {
      if (home == null || home.isBlank()) continue;
      Path p = Path.of(home, "bin", exe);
      if (Files.isRegularFile(p)) return p;
    }
    return Utils.findOnPath(name);
  }

  private static void add(List<String> cmd, String option, String value) {
    cmd.add(option);
    cmd.add(value);
  }
}
