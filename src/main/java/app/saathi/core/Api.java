package app.saathi.core;

public final class Api {
  private Api() {}

  public record Response<T>(boolean success, T data) {}

  public record Message(boolean success, String message) {}

  public record Problem(boolean success, String message, String error) {
    public Problem(String reason) {
      this(false, reason, reason);
    }
  }

  public static <T> Response<T> ok(T data) {
    return new Response<>(true, data);
  }

  public static Message message(String message) {
    return new Message(true, message);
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
