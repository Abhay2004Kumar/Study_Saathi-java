package app.saathi.core;

import static app.saathi.core.Row.row;

public final class Api {
  private Api() {}

  public static Row ok(Object data) {
    return row("success", true, "data", data);
  }

  public static Row message(String message) {
    return row("success", true, "message", message);
  }

  public static Failure bad(String message) {
    return new Failure(400, message);
  }

  public static Failure missing(String message) {
    return new Failure(404, message);
  }

  public static void check(boolean valid, String message) {
    if (!valid) throw bad(message);
  }

  public static class Failure extends RuntimeException {
    public final int status;

    public Failure(int status, String message) {
      super(message);
      this.status = status;
    }
  }
}
