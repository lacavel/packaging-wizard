package com.lacavel.wizard;

import java.nio.file.Path;
import java.util.List;

/** One installer backend per operating system. The installer is always built for the host OS. */
interface Platform {

  static Platform current() throws PackagingException {
    if (Utils.isWindows()) return new WindowsPlatform();
    throw new PackagingException(
        "Installers for " + System.getProperty("os.name") + " are not supported yet; only Windows is");
  }

  /** File extension icons must have on this platform, e.g. ".ico". */
  String iconExtension();

  /** Locates the native installer tooling; may prompt for its location. */
  void prepare(Prompter prompter) throws PackagingException;

  /** Concrete install directory for the abstract scope and folder name, for the summary. */
  String describeInstallLocation(Descriptor d);

  /** Platform-specific jpackage options. */
  List<String> jpackageArgs(Descriptor d);

  /** Wraps the app image in an installer written to outputDir; returns the installer file. */
  Path createInstaller(Descriptor d, ProjectInfo project, Path appImage, Path buildDir, Path outputDir)
      throws PackagingException;
}
