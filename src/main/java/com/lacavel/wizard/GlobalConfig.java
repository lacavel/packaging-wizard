package com.lacavel.wizard;

/** Machine-level settings shared by every project. */
record GlobalConfig(String publisher, String isccPath) {

  GlobalConfig() {
    this(null, null);
  }

  GlobalConfig withPublisher(String publisher) {
    return new GlobalConfig(publisher, isccPath);
  }

  GlobalConfig withIsccPath(String isccPath) {
    return new GlobalConfig(publisher, isccPath);
  }
}
