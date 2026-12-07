package com.lacavel.wizard;

import com.lacavel.wizard.Descriptor.AppType;
import com.lacavel.wizard.Descriptor.InstallScope;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Collectors;
import org.jline.reader.EndOfFileException;
import org.jline.reader.UserInterruptException;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;
import org.jline.utils.InfoCmp.Capability;

public class Main {

  private static final String USAGE =
      """
      Usage: pkgwiz [new|clean] [options]

        new                  Build an installer for the Maven project (default)
        clean                Forget the saved answers for the project
        -p, --path <dir>     Project directory (default: current directory)
            --all            With clean: forget everything, for all projects
        -h, --help           Show this help

      The installer is written to ./pkgwiz/ in the current directory.\
      """;

  public static void main(String[] args) {
    System.exit(run(args));
  }

  private static int run(String[] args) {
    String command = null;
    Path path = null;
    boolean all = false;

    for (int i = 0; i < args.length; i++) {
      String a = args[i];
      switch (a) {
        case "-h", "--help" -> {
          System.out.println(USAGE);
          return 0;
        }
        case "-p", "--path" -> {
          if (++i >= args.length) return usageError(a + " needs a directory");
          path = Paths.get(args[i]);
        }
        case "--all" -> all = true;
        default -> {
          if (a.startsWith("--path=")) path = Paths.get(a.substring("--path=".length()));
          else if (a.startsWith("-") || command != null)
            return usageError("Unexpected argument: " + a);
          else command = a.toLowerCase();
        }
      }
    }
    if (command == null) command = "new";

    Path cwd = Paths.get(System.getProperty("user.dir"));
    Path projectDir = (path == null ? cwd : cwd.resolve(path)).toAbsolutePath().normalize();

    try {
      return switch (command) {
        case "new" -> {
          if (all) yield usageError("--all only applies to clean");
          yield handleNew(projectDir, cwd);
        }
        case "clean" -> handleClean(projectDir, all);
        default -> usageError("Unknown command: " + command);
      };
    } catch (PackagingException e) {
      System.err.println("Error: " + e.getMessage());
      return 1;
    } catch (UserInterruptException | EndOfFileException e) {
      System.err.println("\nPackaging aborted.");
      return 130;
    }
  }

  private static int usageError(String message) {
    System.err.println(message + "\n\n" + USAGE);
    return 2;
  }

  private static int handleClean(Path projectDir, boolean all) throws PackagingException {
    try {
      if (all) {
        System.out.println(
            ConfigStore.deleteAll()
                ? "Deleted " + ConfigStore.configDir()
                : "Nothing to clean: " + ConfigStore.configDir() + " does not exist");
      } else {
        ProjectInfo project = ProjectInfo.read(projectDir);
        System.out.println(
            ConfigStore.deleteProject(project)
                ? "Forgot saved answers for " + project.key()
                : "No saved answers for " + project.key());
      }
      return 0;
    } catch (IOException e) {
      throw new PackagingException("Clean failed: " + e.getMessage());
    }
  }

  private static int handleNew(Path projectDir, Path cwd) throws PackagingException {
    ProjectInfo project = ProjectInfo.read(projectDir);
    Platform platform = Platform.current();
    Path maven = MavenBuild.findMaven(projectDir);
    AppImageBuilder imageBuilder = AppImageBuilder.locate();

    Descriptor descriptor;
    try (Terminal terminal = TerminalBuilder.builder().system(true).build()) {
      terminal.puts(Capability.clear_screen);
      terminal.flush();

      RenderingUtils.boxFit(
          terminal,
          new String[] {
            RenderingUtils.stylizeString("Interactive Packaging wizard".toUpperCase(), null),
            "Project: "
                + RenderingUtils.stylizeString(project.key() + " (" + projectDir + ")", null)
          });

      Prompter prompter = new Prompter(terminal);
      platform.prepare(prompter);
      descriptor = prepareDescriptor(prompter, project, platform);

      RenderingUtils.boxFit(terminal, summary(descriptor, project, platform));

      if (!prompter.promptForBoolean("Do you wish to proceed?", true)) {
        terminal.writer().println("Packaging aborted.");
        terminal.flush();
        return 0;
      }
    } catch (IOException e) {
      throw new PackagingException("Could not open the terminal: " + e.getMessage());
    }

    Path outputDir = cwd.resolve("pkgwiz");
    Path buildDir = outputDir.resolve("build");
    try {
      Utils.deleteTree(buildDir);
      Files.createDirectories(buildDir);
    } catch (IOException e) {
      throw new PackagingException("Could not prepare " + buildDir + ": " + e.getMessage());
    }

    MavenBuild.cleanPackage(maven, projectDir);
    MavenBuild.Artifact artifact = MavenBuild.locateJar(project);
    System.out.println(
        "Packaging " + artifact.jar().getFileName() + (artifact.fat() ? " (fat jar)" : ""));

    Path appImage =
        imageBuilder.build(
            descriptor, project, artifact, platform.jpackageArgs(descriptor), buildDir);
    Path installer = platform.createInstaller(descriptor, project, appImage, buildDir, outputDir);

    ConfigStore.saveProject(project, descriptor);
    ConfigStore.saveGlobal(ConfigStore.loadGlobal().withPublisher(descriptor.publisher()));

    System.out.println(
        "\nInstaller created: " + RenderingUtils.stylizeString(installer.toString(), null));
    if (Files.isDirectory(cwd.resolve(".git")) && !gitignoreMentionsPkgwiz(cwd))
      System.out.println("Tip: add pkgwiz/ to .gitignore");

    return 0;
  }

  private static Descriptor prepareDescriptor(
      Prompter prompter, ProjectInfo project, Platform platform) {
    Descriptor saved = ConfigStore.loadProject(project);
    GlobalConfig global = ConfigStore.loadGlobal();

    String appName = prompter.promptForAppName("App name", or(saved.appName(), project.name()));
    String version = prompter.promptForVersion("Version", project.numericVersion());
    String publisher =
        prompter.promptForText(
            "Publisher", or(saved.publisher(), or(project.publisher(), global.publisher())));

    AppType appType =
        prompter.promptForChoice(
            "App type", AppType.values(), or(saved.appType(), AppType.CONSOLE));
    String commandName = null;
    boolean addToPath;
    if (appType == AppType.CONSOLE) {
      commandName =
          prompter.promptForCommandName(
              "Command name", or(saved.commandName(), project.artifactId()));
      addToPath = true; // the installer shows the option checked by default
    } else {
      addToPath =
          prompter.promptForBoolean(
              "Offer 'Add to PATH' in the installer?",
              saved.appType() == AppType.GUI && saved.addToPath());
    }

    InstallScope scope =
        prompter.promptForChoice(
            "Install for", InstallScope.values(), or(saved.installScope(), InstallScope.USER));

    String appIcon =
        prompter.promptForOptionalFile("App icon", saved.appIcon(), platform.iconExtension());
    String installerIcon =
        prompter.promptForOptionalFile(
            "Installer icon", or(saved.installerIcon(), appIcon), platform.iconExtension());

    String addOnPath =
        prompter.promptForOptionalPath(
            "Add-on to bundle, e.g. engines/ (file or folder)", saved.addOnPath(), project.dir());
    if (addOnPath != null && isReservedName(project.resolve(addOnPath))) {
      System.out.println(
          "  '"
              + project.resolve(addOnPath).getFileName()
              + "' clashes with the app's own files, no add-on will be bundled");
      addOnPath = null;
    }
    String addOnName = null;
    if (addOnPath != null)
      addOnName =
          prompter.promptForText(
              "Add-on name shown in the installer",
              or(saved.addOnName(), project.resolve(addOnPath).getFileName().toString()));

    boolean trimRuntime =
        prompter.promptForBoolean(
            "Trim the bundled Java runtime to the modules the app uses?", saved.trimRuntime());

    return new Descriptor(
        appName,
        version,
        publisher,
        appType,
        commandName,
        addToPath,
        scope,
        appIcon,
        installerIcon,
        trimRuntime,
        addOnPath,
        addOnName);
  }

  private static String[] summary(Descriptor d, ProjectInfo project, Platform platform) {
    return new String[] {
      RenderingUtils.stylizeString("Installer configuration summary".toUpperCase(), null),
      "App name: " + RenderingUtils.stylizeString(d.appName(), null),
      "Version: " + RenderingUtils.stylizeString(d.version(), null),
      "Publisher: " + RenderingUtils.stylizeString(d.publisher(), null),
      "App type: " + RenderingUtils.stylizeString(d.appType().name().toLowerCase(), null),
      "Launcher: " + RenderingUtils.stylizeString(d.launcherName(), null),
      "Add to PATH: "
          + RenderingUtils.stylizeString(
              !d.addToPath()
                  ? "no"
                  : d.isConsole() ? "offered, checked by default" : "offered, unchecked by default",
              null),
      "Install location: "
          + RenderingUtils.stylizeString(platform.describeInstallLocation(d), null),
      "App icon: " + RenderingUtils.stylizeString(or(d.appIcon(), "default"), null),
      "Installer icon: " + RenderingUtils.stylizeString(or(d.installerIcon(), "default"), null),
      "Java runtime: "
          + RenderingUtils.stylizeString(d.trimRuntime() ? "trimmed (jdeps)" : "full", null),
      "License page: "
          + RenderingUtils.stylizeString(
              project.licenseFile() != null
                  ? project.licenseFile().getFileName().toString()
                  : "none (no LICENSE file)",
              null),
      "License files: "
          + RenderingUtils.stylizeString(
              project.licenseFiles().isEmpty()
                  ? "none"
                  : project.licenseFiles().stream()
                          .map(p -> p.getFileName() + (Files.isDirectory(p) ? "\\" : ""))
                          .collect(Collectors.joining(", "))
                      + " -> <install dir>",
              null),
      "Add-on: "
          + RenderingUtils.stylizeString(
              d.addOnPath() == null
                  ? "none"
                  : "\""
                      + d.addOnName()
                      + "\", "
                      + project.resolve(d.addOnPath())
                      + " -> <install dir>"
                      + (Files.isDirectory(project.resolve(d.addOnPath()))
                          ? "\\" + project.resolve(d.addOnPath()).getFileName()
                          : ""),
              null),
      "Installer components: "
          + RenderingUtils.stylizeString(
              d.addOnPath() == null
                  ? "none (no add-on)"
                  : "[x] Main application (required), [x] " + d.addOnName(),
              null)
    };
  }

  /** jpackage's own layout: the add-on must not land on top of it. */
  static boolean isReservedName(Path addOn) {
    String name = addOn.getFileName() == null ? "" : addOn.getFileName().toString().toLowerCase();
    return name.equals("app") || name.equals("runtime") || ProjectInfo.isLicenseName(name);
  }

  private static boolean gitignoreMentionsPkgwiz(Path dir) {
    try {
      return Files.readString(dir.resolve(".gitignore")).contains("pkgwiz");
    } catch (IOException e) {
      return false;
    }
  }

  private static <T> T or(T value, T fallback) {
    return value != null && !(value instanceof String s && s.isBlank()) ? value : fallback;
  }
}
