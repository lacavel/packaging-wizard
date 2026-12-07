package com.lacavel.wizard;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** The bits of a project's pom.xml the wizard cares about. */
record ProjectInfo(
    Path dir,
    String groupId,
    String artifactId,
    String version,
    String name,
    String description,
    String mainClass,
    String publisher,
    boolean hasDependencies) {

  /** Stable identifier used to remember answers for this project. */
  String key() {
    return groupId + "." + artifactId;
  }

  /**
   * Installer identity. Derived from the Maven coordinates so it never changes between releases or
   * machines, which is what lets a new installer upgrade an old installation.
   */
  UUID appId() {
    return UUID.nameUUIDFromBytes((groupId + ":" + artifactId).getBytes(StandardCharsets.UTF_8));
  }

  /** Leading numeric part of the Maven version: "1.2.0-SNAPSHOT" becomes "1.2.0". */
  /** LICENSE, LICENSE.txt, LICENSE.md (or LICENCE...) in the project root, if any. */
  Path licenseFile() {
    for (String name :
        new String[] {
          "LICENSE", "LICENSE.txt", "LICENSE.md", "LICENCE", "LICENCE.txt", "LICENCE.md"
        }) {
      Path p = dir.resolve(name);
      if (Files.isRegularFile(p)) return p;
    }
    return null;
  }

  private static final Pattern LICENSE_NAME =
      Pattern.compile("(licen[cs]e|copying|notice|third[-_ ]?party).*", Pattern.CASE_INSENSITIVE);

  static boolean isLicenseName(String fileName) {
    return LICENSE_NAME.matcher(fileName).matches();
  }

  List<Path> licenseFiles() {
    try (Stream<Path> entries = Files.list(dir)) {
      return entries
          .filter(p -> isLicenseName(p.getFileName().toString()))
          .sorted()
          .toList();
    } catch (IOException e) {
      return List.of();
    }
  }

  /** Resolves a path typed by the user against the project directory. */
  Path resolve(String path) {
    return dir.resolve(path).normalize();
  }

  String numericVersion() {
    Matcher m = Pattern.compile("^\\d+(\\.\\d+){0,3}").matcher(version == null ? "" : version);
    return m.find() ? m.group() : "1.0.0";
  }

  static ProjectInfo read(Path projectDir) throws PackagingException {
    Path pom = projectDir.resolve("pom.xml");
    if (!Files.isRegularFile(pom))
      throw new PackagingException("No pom.xml found in " + projectDir);

    Element root;
    try {
      DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
      f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      DocumentBuilder b = f.newDocumentBuilder();
      root = b.parse(pom.toFile()).getDocumentElement();
    } catch (Exception e) {
      throw new PackagingException("Could not parse " + pom + ": " + e.getMessage());
    }

    Element parent = child(root, "parent");
    String groupId = firstNonBlank(text(root, "groupId"), text(parent, "groupId"));
    String artifactId = text(root, "artifactId");
    String version = firstNonBlank(text(root, "version"), text(parent, "version"));

    Map<String, String> props = new HashMap<>();
    Element properties = child(root, "properties");
    if (properties != null) {
      for (Node n = properties.getFirstChild(); n != null; n = n.getNextSibling()) {
        if (n instanceof Element e) props.put(e.getTagName(), e.getTextContent().trim());
      }
    }
    props.put("project.groupId", groupId);
    props.put("project.artifactId", artifactId);
    props.put("project.version", version);

    groupId = resolve(groupId, props);
    artifactId = resolve(artifactId, props);
    version = resolve(version, props);
    if (groupId == null || artifactId == null)
      throw new PackagingException("pom.xml must declare a groupId and an artifactId");

    // Publisher: <organization><name>, else the first developer's <name>, else its <id>.
    Element developers = child(root, "developers");
    Element developer = child(developers, "developer");
    String publisher =
        firstNonBlank(
            resolve(text(child(root, "organization"), "name"), props),
            firstNonBlank(
                resolve(text(developer, "name"), props), resolve(text(developer, "id"), props)));

    Element deps = child(root, "dependencies");
    boolean hasDependencies = deps != null && child(deps, "dependency") != null;

    return new ProjectInfo(
        projectDir,
        groupId,
        artifactId,
        version,
        firstNonBlank(resolve(text(root, "name"), props), artifactId),
        resolve(text(root, "description"), props),
        resolve(props.get("exec.mainClass"), props),
        publisher,
        hasDependencies);
  }

  /** Substitutes ${...} placeholders; returns null if any remain unresolved. */
  private static String resolve(String value, Map<String, String> props) {
    if (value == null) return null;
    for (int i = 0; i < 10 && value.contains("${"); i++) {
      Matcher m = Pattern.compile("\\$\\{([^}]+)}").matcher(value);
      StringBuilder sb = new StringBuilder();
      while (m.find()) {
        String replacement = props.get(m.group(1));
        m.appendReplacement(
            sb, Matcher.quoteReplacement(replacement != null ? replacement : m.group()));
      }
      m.appendTail(sb);
      value = sb.toString();
    }
    return value.contains("${") || value.isBlank() ? null : value;
  }

  private static Element child(Element parent, String tag) {
    if (parent == null) return null;
    for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
      if (n instanceof Element e && e.getTagName().equals(tag)) return e;
    }
    return null;
  }

  private static String text(Element parent, String tag) {
    Element e = child(parent, tag);
    return e == null ? null : e.getTextContent().trim();
  }

  private static String firstNonBlank(String a, String b) {
    return a != null && !a.isBlank() ? a : b;
  }
}
