package com.lacavel.wizard;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minimal text templating, carried over from the Maven wizard: {@code ${name}} placeholders plus
 * optional blocks delimited by {@code <comment> name:start} / {@code <comment> name:end} lines,
 * which are kept (markers stripped) or removed entirely.
 */
class Template {

  private final String commentPrefix;
  private String content;
  private final Map<String, String> vars = new LinkedHashMap<>();
  private final Map<String, Boolean> blocks = new LinkedHashMap<>();

  private Template(String content, String commentPrefix) {
    this.content = content;
    this.commentPrefix = commentPrefix;
  }

  static Template fromResource(String resource, String commentPrefix) throws IOException {
    try (InputStream is = Template.class.getResourceAsStream(resource)) {
      if (is == null) throw new IOException("Missing bundled template " + resource);
      return new Template(new String(is.readAllBytes(), StandardCharsets.UTF_8), commentPrefix);
    }
  }

  Template set(String name, String value) {
    vars.put(name, value == null ? "" : value);
    return this;
  }

  Template block(String name, boolean keep) {
    blocks.put(name, keep);
    return this;
  }

  String render() {
    String out = content.replace("\r\n", "\n");
    for (Map.Entry<String, Boolean> b : blocks.entrySet())
      out = handleBlock(out, b.getKey(), b.getValue());
    for (Map.Entry<String, String> v : vars.entrySet())
      out = out.replace("${" + v.getKey() + "}", v.getValue());
    return out;
  }

  private String handleBlock(String text, String tag, boolean keep) {
    String open = commentPrefix + " " + tag + ":start";
    String close = commentPrefix + " " + tag + ":end";
    StringBuilder out = new StringBuilder();
    boolean inside = false;
    for (String line : text.split("\n", -1)) {
      String trimmed = line.trim();
      if (trimmed.equals(open)) inside = true;
      else if (trimmed.equals(close)) inside = false;
      else if (!inside || keep) out.append(line).append('\n');
    }
    return out.substring(0, Math.max(0, out.length() - 1));
  }
}
