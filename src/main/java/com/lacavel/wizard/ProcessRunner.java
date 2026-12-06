package com.lacavel.wizard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

abstract class ProcessRunner {

  /** Runs a command with its output streamed to the console; fails if the exit code is non-zero. */
  static void run(List<String> command, Path workDir, String what) throws PackagingException {
    int code;
    try {
      code = new ProcessBuilder(command).directory(workDir.toFile()).inheritIO().start().waitFor();
    } catch (IOException e) {
      throw new PackagingException(what + " could not be started: " + e.getMessage());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new PackagingException(what + " was interrupted");
    }
    if (code != 0) throw new PackagingException(what + " failed (exit code " + code + ")");
  }

  /** Runs a command and returns its combined output; fails if the exit code is non-zero. */
  static String capture(List<String> command, Path workDir, String what) throws PackagingException {
    try {
      Process p =
          new ProcessBuilder(command).directory(workDir.toFile()).redirectErrorStream(true).start();
      String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      int code = p.waitFor();
      if (code != 0)
        throw new PackagingException(what + " failed (exit code " + code + "):\n" + out.strip());
      return out;
    } catch (IOException e) {
      throw new PackagingException(what + " could not be started: " + e.getMessage());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new PackagingException(what + " was interrupted");
    }
  }
}
