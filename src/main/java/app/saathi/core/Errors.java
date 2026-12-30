package app.saathi.core;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class Errors {
  private static final Logger log = LoggerFactory.getLogger(Errors.class);

  @ExceptionHandler(Exception.class)
  ResponseEntity<Row> handle(Exception ex, HttpServletRequest request) {
    int status = 500;
    String message = "Internal server error";
    if (ex instanceof Api.Failure f) {
      status = f.status;
      message = f.getMessage();
    } else if (ex instanceof NoResourceFoundException) {
      status = 404;
      message = "Not Found - " + request.getRequestURI();
    } else if (ex instanceof MultipartException) {
      status = 400;
      message = "Invalid upload or file too large";
    } else if (ex instanceof DataIntegrityViolationException) {
      status = 409;
      message = "Conflicting or referenced record";
    } else if (ex instanceof org.springframework.web.bind.MethodArgumentNotValidException e) {
      status = 400;
      var field = e.getFieldError();
      message =
          field == null ? "Invalid request" : field.getField() + " " + field.getDefaultMessage();
    } else if (ex instanceof ErrorResponse e) {
      status = e.getStatusCode().value();
      message = "Invalid request";
    } else if (ex instanceof org.springframework.http.converter.HttpMessageNotReadableException) {
      status = 400;
      message = "Invalid request body";
    } else log.error("Unhandled request failure", ex);
    return ResponseEntity.status(status)
        .body(Row.row("success", false, "message", message, "error", message));
  }
}
