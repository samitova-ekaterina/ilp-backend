package io.github.samitovaekaterina.ilp.common.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.time.Duration;
import java.util.List;
import org.apache.coyote.BadRequestException;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.MDC;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Gives every error and every refusal the same body of the answer. */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    /** The attribute of a request that keeps the reason its answer names, for the log after the answer. */
    public static final String REASON_ATTRIBUTE = "ilp.reason-of-the-answer";

    // Every standard Spring MVC error passes through here and gets the same body.
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        return respond(ex, ErrorCode.forStatus(statusCode), headers, statusCode, request);
    }

    // Anything unexpected: details go to the log only, the client gets a general message.
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        return respond(ex, ErrorCode.INTERNAL_ERROR, request);
    }

    // A rule of the application that the input breaks: the same answer as for a field that failed validation.
    @ExceptionHandler(InvalidInputException.class)
    public ResponseEntity<Object> handleInvalidInput(InvalidInputException ex, WebRequest request) {
        return respond(ex, ErrorCode.BAD_REQUEST, request);
    }

    // The server or its firewall refuses to read the parameters of a request: the text holds what was typed.
    @ExceptionHandler({InvalidParameterException.class, RequestRejectedException.class})
    public ResponseEntity<Object> handleUnreadableParameters(RuntimeException ex, WebRequest request) {
        return respond(ex, ErrorCode.BAD_REQUEST, request);
    }

    // A form with a file that was cut off on its way or cannot be read; a file over the limit has its own answer.
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<Object> handleUnreadableForm(MultipartException ex, WebRequest request) {
        // Only the kind of the cause: its message may name a file.
        String kind = NestedExceptionUtils.getMostSpecificCause(ex).getClass().getName();
        if (isAFailureOfTheDisk(ex)) {
            return respond(
                    new IllegalStateException("A form with a file could not be kept on the disk: " + kind),
                    ErrorCode.INTERNAL_ERROR,
                    request);
        }
        logger.warn("A form with a file could not be read: " + kind);
        return respond(ex, ErrorCode.BAD_REQUEST, request);
    }

    // The server names a broken form and a lost connection by kinds of their own; a full disk has the general one.
    private static boolean isAFailureOfTheDisk(MultipartException ex) {
        boolean ofTheDisk = false;
        for (Throwable cause = ex.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof BadRequestException) {
                return false;
            }
            ofTheDisk = cause.getClass() == IOException.class
                    || cause instanceof FileSystemException
                    || cause instanceof FileNotFoundException;
        }
        return ofTheDisk;
    }

    /**
     * Answers a refusal with its status and code. A refusal that passes with time gets the header Retry-After. It holds
     * the wait in whole seconds, rounded up.
     */
    @ExceptionHandler(RefusalException.class)
    public ResponseEntity<Object> handleRefusal(RefusalException ex, WebRequest request) {
        HttpHeaders headers = new HttpHeaders();
        if (ex.getRetryAfter() != null) {
            headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(wholeSecondsRoundedUp(ex.getRetryAfter())));
        }
        return respond(ex, ex.getErrorCode(), headers, ex.getErrorCode().getStatus(), request);
    }

    // The refusals of Spring Security arrive here through RefusalHandler: they are raised before any controller.
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Object> handleNotSignedIn(AuthenticationException ex, WebRequest request) {
        return respond(ex, ErrorCode.UNAUTHENTICATED, request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Object> handleNotAllowed(AccessDeniedException ex, WebRequest request) {
        return respond(ex, ex instanceof CsrfException ? ErrorCode.CSRF : ErrorCode.FORBIDDEN, request);
    }

    private ResponseEntity<Object> respond(Exception ex, ErrorCode errorCode, WebRequest request) {
        return respond(ex, errorCode, new HttpHeaders(), errorCode.getStatus(), request);
    }

    private ResponseEntity<Object> respond(
            Exception ex, ErrorCode errorCode, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        if (statusCode.is5xxServerError()) {
            logger.error("Server error", ex);
        }
        request.setAttribute(REASON_ATTRIBUTE, errorCode, RequestAttributes.SCOPE_REQUEST);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(statusCode, errorCode.getDetail());
        problem.setProperty("code", errorCode.getCode());
        String requestId = MDC.get(RequestIdFilter.MDC_KEY);
        if (requestId != null) {
            problem.setProperty("requestId", requestId);
        }
        List<FieldViolation> violations = violations(ex);
        if (!violations.isEmpty()) {
            problem.setProperty("errors", violations);
        }
        if (ex instanceof RefusalException refusal) {
            refusal.getDetails().forEach(problem::setProperty);
        }
        return super.handleExceptionInternal(ex, problem, headers, statusCode, request);
    }

    // Rounded up: a client that waits exactly this long must not come back before the pause ends.
    private static long wholeSecondsRoundedUp(Duration duration) {
        return duration.plusSeconds(1).minusNanos(1).toSeconds();
    }

    private static List<FieldViolation> violations(Exception ex) {
        if (ex instanceof InvalidInputException invalid) {
            return invalid.getViolations().stream()
                    .map(violation -> new FieldViolation(violation.field(), violation.code()))
                    .toList();
        }
        if (ex instanceof MethodArgumentNotValidException invalid) {
            return FieldViolation.withOneReasonForAnEmptyField(invalid.getBindingResult().getFieldErrors().stream()
                    .map(error -> FieldViolation.of(error.getField(), error))
                    .toList());
        }
        if (ex instanceof HandlerMethodValidationException invalid && !invalid.isForReturnValue()) {
            return FieldViolation.withOneReasonForAnEmptyField(invalid.getParameterValidationResults().stream()
                    .flatMap(result -> result.getResolvableErrors().stream()
                            .map(error -> FieldViolation.of(fieldName(result, error), error)))
                    .toList());
        }
        if (ex instanceof MethodArgumentTypeMismatchException mismatch) {
            return List.of(new FieldViolation(mismatch.getName(), "type-mismatch"));
        }
        if (ex instanceof MissingServletRequestParameterException missing) {
            return List.of(new FieldViolation(missing.getParameterName(), "missing"));
        }
        return List.of();
    }

    // The name the client used in the address, not the name of the variable in the code.
    private static String fieldName(ParameterValidationResult result, MessageSourceResolvable error) {
        if (error instanceof FieldError fieldError) {
            return fieldError.getField();
        }
        MethodParameter parameter = result.getMethodParameter();
        RequestParam requestParam = parameter.getParameterAnnotation(RequestParam.class);
        if (requestParam != null && !requestParam.name().isEmpty()) {
            return requestParam.name();
        }
        PathVariable pathVariable = parameter.getParameterAnnotation(PathVariable.class);
        if (pathVariable != null && !pathVariable.name().isEmpty()) {
            return pathVariable.name();
        }
        return parameter.getParameterName();
    }
}
