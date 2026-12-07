package com.lacavel.wizard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Windows backend: wraps the jpackage app image in an Inno Setup installer. */
class WindowsPlatform implements Platform {

  private Path iscc;

  @Override
  public String iconExtension() {
    return ".ico";
  }

  @Override
  public void prepare(Prompter prompter) throws PackagingException {
    GlobalConfig global = ConfigStore.loadGlobal();
    iscc = findIscc(global);
    while (iscc == null) {
      String input =
          prompter.promptForOptionalText(
              "Inno Setup 6 (ISCC.exe) not found. Enter its path, or leave blank to abort", null);
      if (input == null)
        throw new PackagingException("Inno Setup 6 is required: https://jrsoftware.org/isdl.php");
      Path p = Path.of(input);
      if (Files.isDirectory(p)) p = p.resolve("ISCC.exe");
      if (Files.isRegularFile(p)) {
        iscc = p.toAbsolutePath();
        ConfigStore.saveGlobal(global.withIsccPath(iscc.toString()));
      }
    }
  }

  @Override
  public String describeInstallLocation(Descriptor d) {
    String dir = d.installDirName();
    return switch (d.installScope()) {
      case USER -> "%LOCALAPPDATA%\\Programs\\" + dir;
      case ALL_USERS -> "%ProgramFiles%\\" + dir;
      case ASK ->
          "%LOCALAPPDATA%\\Programs\\" + dir + " or %ProgramFiles%\\" + dir + " (end user chooses)";
    };
  }

  @Override
  public List<String> jpackageArgs(Descriptor d) {
    List<String> args = new ArrayList<>();
    if (d.isConsole()) args.add("--win-console");
    return args;
  }

  @Override
  public Path createInstaller(
      Descriptor d, ProjectInfo project, Path appImage, Path buildDir, Path outputDir)
      throws PackagingException {
    String baseName = d.installerBaseName("windows-setup");

    Path license =
        project.licenseFile() == null ? null : copyLicense(project.licenseFile(), buildDir);
    Path addOn = d.addOnPath() == null ? null : project.resolve(d.addOnPath());
    boolean addOnIsDir = addOn != null && Files.isDirectory(addOn);

    String script;
    try {
      script =
          Template.fromResource("/templates/windows/setup.iss", ";")
              .set("appId", project.appId().toString().toUpperCase())
              .set("appName", inno(d.appName()))
              .set("appVersion", d.version())
              .set("publisher", inno(d.publisher()))
              .set("installDirName", inno(d.installDirName()))
              .set("launcherName", inno(d.launcherName()))
              .set("appImageDir", appImage.toAbsolutePath().toString())
              .set("outputDir", outputDir.toAbsolutePath().toString())
              .set("outputBaseName", inno(baseName))
              .set("installerIcon", d.installerIcon())
              .set("arch", innoArchitecture())
              .set("addToPathFlags", d.isConsole() ? "" : "; Flags: unchecked")
              .block("scopeUser", d.installScope() == Descriptor.InstallScope.USER)
              .block("scopeAllUsers", d.installScope() == Descriptor.InstallScope.ALL_USERS)
              .block("scopeAsk", d.installScope() == Descriptor.InstallScope.ASK)
              .block("installerIcon", d.installerIcon() != null)
              .block("gui", !d.isConsole())
              .set("licenseFile", license == null ? "" : license.toString())
              .set("addOnSource", addOn == null ? "" : addOn.toString())
              .set("addOnFileName", addOn == null ? "" : inno(addOn.getFileName().toString()))
              .set("addOnName", addOn == null ? "" : inno(d.addOnName()))
              .set("licenseFiles", innoLicenseFiles(project.licenseFiles()))
              .block("addToPath", d.addToPath())
              .block("license", license != null)
              .block("addOn", addOn != null)
              .block("addOnDir", addOnIsDir)
              .block("addOnFile", addOn != null && !addOnIsDir)
              .render();
    } catch (IOException e) {
      throw new PackagingException(e.getMessage());
    }

    Path iss = buildDir.resolve("setup.iss");
    try {
      // Inno Setup reads BOM-less scripts as ANSI; the BOM makes non-ASCII names safe.
      Files.writeString(iss, "﻿" + script, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new PackagingException("Could not write " + iss + ": " + e.getMessage());
    }

    System.out.println("Compiling installer with Inno Setup...");
    ProcessRunner.run(
        List.of(iscc.toString(), "/Qp", iss.toString()), buildDir, "Inno Setup (ISCC.exe)");
    return outputDir.resolve(baseName + ".exe");
  }

  /** Inno Setup reads BOM-less text files as ANSI, so ship the license as UTF-8 with a BOM. */
  private static Path copyLicense(Path source, Path buildDir) throws PackagingException {
    try {
      String text = Files.readString(source, StandardCharsets.UTF_8);
      if (!text.startsWith("\uFEFF")) text = "\uFEFF" + text;
      Path target = buildDir.resolve("license.txt");
      Files.writeString(
          target, text.replace("\r\n", "\n").replace("\n", "\r\n"), StandardCharsets.UTF_8);
      return target;
    } catch (IOException e) {
      throw new PackagingException("Could not read " + source + ": " + e.getMessage());
    }
  }

  private static Path findIscc(GlobalConfig global) {
    if (global.isccPath() != null && Files.isRegularFile(Path.of(global.isccPath())))
      return Path.of(global.isccPath());

    Path onPath = Utils.findOnPath("ISCC");
    if (onPath != null) return onPath;

    List<String> bases = new ArrayList<>();
    for (String env : new String[] {"ProgramFiles(x86)", "ProgramFiles"}) {
      if (System.getenv(env) != null) bases.add(System.getenv(env));
    }
    if (System.getenv("LOCALAPPDATA") != null)
      bases.add(System.getenv("LOCALAPPDATA") + "\\Programs");
    for (String base : bases) {
      Path p = Path.of(base, "Inno Setup 6", "ISCC.exe");
      if (Files.isRegularFile(p)) return p;
    }
    return null;
  }

  /** In Inno Setup values a literal "{" must be doubled, otherwise it starts a constant. */
  private static String innoLicenseFiles(List<Path> files) {
    StringBuilder out = new StringBuilder();
    for (Path p : files) {
      String source = inno(p.toAbsolutePath().toString());
      if (Files.isDirectory(p)) {
        out.append("Source: \"")
            .append(source)
            .append("\\*\"; DestDir: \"{app}\\")
            .append(inno(p.getFileName().toString()))
            .append(
                "\"; Flags: ignoreversion recursesubdirs createallsubdirs"
                    + " skipifsourcedoesntexist\n");
      } else {
        out.append("Source: \"")
            .append(source)
            .append("\"; DestDir: \"{app}\"; Flags: ignoreversion\n");
      }
    }
    return out.toString().stripTrailing();
  }

  private static String inno(String value) {
    return value == null ? "" : value.replace("{", "{{");
  }

  private static String innoArchitecture() {
    String arch = System.getProperty("os.arch").toLowerCase();
    return arch.equals("aarch64") || arch.equals("arm64") ? "arm64" : "x64compatible";
  }
}
