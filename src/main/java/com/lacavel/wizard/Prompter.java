package com.lacavel.wizard;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.terminal.Terminal;

class Prompter {

  /** Typed at an optional prompt to clear a remembered value. */
  static final String NONE = "none";

  private final LineReader lineReader;

  Prompter(Terminal terminal) {
    this.lineReader =
        LineReaderBuilder.builder().terminal(terminal).appName("Packaging Wizard").build();
  }

  /**
   * Core loop: shows the prompt with the default in brackets, returns the default on blank input,
   * and re-prompts with the validator's error message until the input is accepted. A validator
   * returns null to accept.
   */
  private String prompt(String prompt, String base, Function<String, String> validator) {
    String currentPrompt = prompt;
    while (true) {
      String input =
          lineReader.readLine(
              RenderingUtils.stylizeString("─ ", null)
                  + currentPrompt
                  + (base != null && !base.isBlank()
                      ? RenderingUtils.stylizeString(" [" + base + "]", null)
                      : "")
                  + ": ");
      String value = input.strip();
      if (value.isEmpty()) {
        if (base != null && !base.isBlank()) return base;
        currentPrompt = "Value must not be empty";
        continue;
      }
      String error = validator.apply(value);
      if (error == null) return value;
      currentPrompt = error;
    }
  }

  /** Free text; inner spaces are kept. */
  String promptForText(String prompt, String base) {
    return prompt(prompt, base, v -> v.contains("\"") ? "Double quotes are not allowed" : null);
  }

  /** Free text that may be left empty: returns null on blank input. */
  String promptForOptionalText(String prompt, String base) {
    String value =
        lineReader.readLine(RenderingUtils.stylizeString("─ ", null) + prompt + ": ").strip();
    return value.isEmpty() ? base : stripQuotes(value);
  }

  /** A command name such as "mvninit": no spaces, safe as a file name. */
  String promptForCommandName(String prompt, String base) {
    return prompt(
        prompt,
        base,
        v ->
            v.matches("[A-Za-z0-9][A-Za-z0-9._-]*")
                ? null
                : "Use letters, digits, '.', '_' or '-' only");
  }

  /**
   * Free text that must contain a letter or digit, since the install folder and installer file
   * names are derived from it.
   */
  String promptForAppName(String prompt, String base) {
    return prompt(
        prompt,
        base,
        v ->
            v.contains("\"")
                ? "Double quotes are not allowed"
                : Utils.toSnakeCase(v).isEmpty() ? "Must contain a letter or digit" : null);
  }

  /** Windows accepts at most four numeric components. */
  String promptForVersion(String prompt, String base) {
    return prompt(
        prompt, base, v -> v.matches("\\d+(\\.\\d+){0,3}") ? null : "Version must be numeric");
  }

  /** Lets the user pick one enum constant, by name or by any unambiguous prefix. */
  <E extends Enum<E>> E promptForChoice(String prompt, E[] options, E base) {
    String names = Arrays.stream(options).map(Prompter::label).collect(Collectors.joining("/"));
    String value =
        prompt(
            prompt + " (" + names + ")",
            base == null ? null : label(base),
            v -> matchChoice(v, options) != null ? null : "Choose one of: " + names);
    return matchChoice(value, options);
  }

  /**
   * An existing file with the given extension. Blank keeps the default (if it still exists), "none"
   * clears it. Returns an absolute path, or null for no file.
   */
  String promptForOptionalFile(String prompt, String base, String extension) {
    if (base != null && !Files.isRegularFile(Path.of(base))) base = null;
    String hint =
        " ("
            + extension
            + ", blank for "
            + (base == null ? NONE : "default")
            + (base == null ? "" : ", 'none' to clear")
            + ")";
    String value =
        prompt(
            prompt + hint,
            base == null ? NONE : base,
            v -> {
              if (v.equalsIgnoreCase(NONE)) return null;
              Path p = Path.of(stripQuotes(v));
              if (!Files.isRegularFile(p)) return "File not found: " + p;
              if (!p.toString().toLowerCase(Locale.ROOT).endsWith(extension))
                return "File must be a " + extension;
              return null;
            });
    return value.equalsIgnoreCase(NONE)
        ? null
        : Path.of(stripQuotes(value)).toAbsolutePath().toString();
  }

  /**
   * An optional file or folder, resolved against baseDir. Blank keeps the default (or means none if
   * there is no default), "none" clears it, and a path that doesn't exist also means none. Returns
   * the path as typed, or null.
   */
  String promptForOptionalPath(String prompt, String base, Path baseDir) {
    if (base != null && !Files.exists(baseDir.resolve(base))) base = null;
    String value =
        prompt(
            prompt + (base == null ? " (blank for none)" : " ('none' to clear)"),
            base == null ? NONE : base,
            v -> null);
    value = stripQuotes(value);
    if (value.equalsIgnoreCase(NONE)) return null;
    if (!Files.exists(baseDir.resolve(value))) {
      lineReader.printAbove(
          RenderingUtils.stylizeString("  Not found, no add-on will be bundled: ", null)
              + baseDir.resolve(value));
      return null;
    }
    return value;
  }

  boolean promptForBoolean(String prompt, boolean base) {
    String currentPrompt = prompt;
    while (true) {
      String value =
          lineReader
              .readLine(
                  RenderingUtils.stylizeString("─ ", null)
                      + currentPrompt
                      + " "
                      + RenderingUtils.stylizeString(base ? "[Y/n]" : "[y/N]", null)
                      + ": ")
              .strip();
      if (value.isEmpty()) return base;
      if (value.matches("(?i)y|yes")) return true;
      if (value.matches("(?i)n|no")) return false;
      currentPrompt = "Please answer yes or no.";
    }
  }

  private static <E extends Enum<E>> E matchChoice(String input, E[] options) {
    String v = input.toLowerCase(Locale.ROOT);
    E match = null;
    for (E option : options) {
      String l = label(option);
      if (l.equals(v)) return option;
      if (l.startsWith(v)) {
        if (match != null) return null;
        match = option;
      }
    }
    return match;
  }

  private static String label(Enum<?> e) {
    return e.name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  /** Windows "Copy as path" wraps paths in double quotes. */
  private static String stripQuotes(String v) {
    return v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")
        ? v.substring(1, v.length() - 1)
        : v;
  }
}
