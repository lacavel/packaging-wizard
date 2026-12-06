package com.lacavel.wizard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Runs {@code mvn clean package} and picks the jar to ship. */
abstract class MavenBuild {

  record Artifact(Path jar, boolean fat, Path libDir) {}

  /** Locates the Maven executable up front so a missing install fails before any prompt. */
  static Path findMaven(Path projectDir) throws PackagingException {
    Path wrapper = projectDir.resolve(Utils.isWindows() ? "mvnw.cmd" : "mvnw");
    if (Files.isRegularFile(wrapper)) return wrapper;

    Path mvn = Utils.findOnPath("mvn");
    if (mvn != null) return mvn;

    for (String env : new String[] {"MAVEN_HOME", "M2_HOME"}) {
      String home = System.getenv(env);
      if (home == null || home.isBlank()) continue;
      Path candidate = Path.of(home, "bin", Utils.isWindows() ? "mvn.cmd" : "mvn");
      if (Files.isRegularFile(candidate)) return candidate;
    }
    throw new PackagingException("Maven not found: add mvn to PATH, set MAVEN_HOME, or add a Maven wrapper to the project");
  }

  static void cleanPackage(Path maven, Path projectDir) throws PackagingException {
    List<String> cmd = new ArrayList<>();
    if (!Utils.isWindows() && maven.getFileName().toString().equals("mvnw") && !Files.isExecutable(maven)) {
      cmd.add("sh");
    }
    cmd.add(maven.toString());
    cmd.add("clean");
    cmd.add("package");
    ProcessRunner.run(cmd, projectDir, "mvn clean package");
  }

  /**
   * Picks the jar to package: a "-fat" jar first, then a jar the shade plugin replaced in place
   * (recognisable by its "original-" sibling), then the plain jar.
   */
  static Artifact locateJar(ProjectInfo project) throws PackagingException {
    Path target = project.dir().resolve("target");
    List<Path> jars;
    try (Stream<Path> files = Files.list(target)) {
      jars = files.filter(p -> p.getFileName().toString().endsWith(".jar")).sorted().toList();
    } catch (IOException e) {
      throw new PackagingException("mvn clean package produced no target/ directory");
    }

    for (Path jar : jars) {
      if (jar.getFileName().toString().endsWith("-fat.jar")) return new Artifact(jar, true, null);
    }

    List<Path> candidates =
        jars.stream()
            .filter(p -> !p.getFileName().toString().matches("(?i)^original-.*|.*-(sources|javadoc|tests|test-sources)\\.jar$"))
            .toList();

    for (Path jar : candidates) {
      if (Files.exists(target.resolve("original-" + jar.getFileName()))) return new Artifact(jar, true, null);
    }

    Path jar = null;
    if (candidates.size() == 1) {
      jar = candidates.get(0);
    } else {
      for (Path c : candidates) {
        if (c.getFileName().toString().startsWith(project.artifactId())) jar = c;
      }
    }
    if (jar == null) {
      throw new PackagingException(
          candidates.isEmpty()
              ? "mvn clean package produced no jar in " + target
              : "Several jars in " + target + ", cannot tell which one to package: " + candidates);
    }

    Path lib = target.resolve("lib");
    if (!Files.isDirectory(lib)) {
      lib = null;
      if (project.hasDependencies()) {
        System.out.println(
            "Warning: " + jar.getFileName() + " is not a fat jar and target/lib/ does not exist; "
                + "the app's dependencies will be missing at runtime. Consider the maven-shade-plugin.");
      }
    }
    return new Artifact(jar, false, lib);
  }
}
