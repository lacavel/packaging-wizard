package com.lacavel.wizard;

/** A failure that ends the run with a message for the user (no stack trace). */
class PackagingException extends Exception {

  PackagingException(String message) {
    super(message);
  }
}
