package com.lacavel.wizard;

import com.google.gson.annotations.SerializedName;

/**
 * Answers collected by the wizard for one project. Persisted per project, see {@link ConfigStore}.
 */
record Descriptor(
    String appName,
    String version,
    String publisher,
    AppType appType,
    String commandName,
    boolean addToPath,
    InstallScope installScope,
    String appIcon,
    String installerIcon,
    boolean trimRuntime,
    /**
     * Optional add-on (e.g. bundled engines): a file or folder installed as-is into the install
     * dir, as a separately selectable installer component. Relative paths are relative to the
     * project.
     */
    @SerializedName(value = "addOnPath", alternate = "extraContent") String addOnPath,
    /** Name of the add-on component shown in the installer, e.g. "Third-party engines". */
    String addOnName) {

  enum AppType {
    CONSOLE,
    GUI
  }

  /** Abstract install location; each platform resolves it to a concrete base directory. */
  enum InstallScope {
    USER,
    ALL_USERS,
    /** The end user picks "only for me" or "for all users" when running the installer. */
    ASK
  }

  Descriptor() {
    this(null, null, null, null, null, false, null, null, null, true, null, null);
  }

  boolean isConsole() {
    return appType == AppType.CONSOLE;
  }

  /** Name of the native launcher (the .exe on Windows). */
  String launcherName() {
    return isConsole() ? commandName : Utils.toFileName(appName);
  }

  /** Install folder name, derived from the app name: "My App" -> "my_app". */
  String installDirName() {
    return Utils.toSnakeCase(appName);
  }

  /** Installer file name without extension: "My App" 1.2.0 -> "my-app-1.2.0-windows-setup". */
  String installerBaseName(String platformSuffix) {
    return Utils.toKebabCase(appName) + "-" + version + "-" + platformSuffix;
  }
}
