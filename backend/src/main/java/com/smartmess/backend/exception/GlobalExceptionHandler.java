package com.smartmess.backend.exception;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.smartmess.backend.dto.response.ApiResponse;

import jakarta.servlet.http.HttpServletRequest;

@ControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /*
     * The number of failures in a cause chain that are named in the
     * log. A chain deeper than this is a fault of the failure
     * itself, and the chain is walked with a bound so that a cause
     * that points at itself ends the walk.
     */
    private static final int MAX_CAUSE_DEPTH = 10;

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleResourceNotFoundException(
            ResourceNotFoundException exception,
            HttpServletRequest request) {

        return failure(
                HttpStatus.NOT_FOUND,
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(
            BusinessException exception,
            HttpServletRequest request) {

        return failure(
                HttpStatus.BAD_REQUEST,
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(AppSumoAuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAppSumoAuthenticationException(
            AppSumoAuthenticationException exception,
            HttpServletRequest request) {

        /*
         * The signature or the timestamp was invalid. The request was
         * not authenticated, which is distinct from a payload that
         * could not be parsed after a valid signature was verified.
         */
        return failure(
                HttpStatus.UNAUTHORIZED,
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(AppSumoApiException.class)
    public ResponseEntity<ApiResponse<Void>> handleAppSumoApiException(
            AppSumoApiException exception,
            HttpServletRequest request) {

        /*
         * The diagnostic is logged, because an operator has to know
         * which AppSumo call failed and what AppSumo answered. It
         * names the endpoint and carries the HTTP status and the
         * error AppSumo reported, and nothing else.
         *
         * <p>The message of the exception is never logged. It is
         * safe by construction, but the diagnostic says more, and
         * the cause chain of the exception is printed by the generic
         * handler only, so it is not printed here.
         */
        log.warn(
                "AppSumo upstream call failed; endpoint={} status={} error={}",
                exception.getEndpoint(),
                exception.getUpstreamStatus(),
                exception.getUpstreamError()
        );

        /*
         * A bad gateway, and not an internal error. The failure is
         * upstream of this application, and a 500 would claim that
         * the application itself broke.
         */
        return failure(
                HttpStatus.BAD_GATEWAY,
                "The AppSumo service could not be reached. Please "
                        + "try again later.",
                request
        );
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> handleValidationException(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {

        Map<String, String> errors =
                new LinkedHashMap<>();

        exception.getBindingResult()
                .getFieldErrors()
                .forEach(error ->
                        errors.put(
                                error.getField(),
                                error.getDefaultMessage()
                        )
                );

        ApiResponse<Map<String, String>> response =
                ApiResponse.failure(
                        "Validation failed.",
                        request.getRequestURI(),
                        errors
                );

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(response);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingRequestParameter(
            MissingServletRequestParameterException exception,
            HttpServletRequest request) {

        return failure(
                HttpStatus.BAD_REQUEST,
                "Required parameter '"
                        + exception.getParameterName()
                        + "' is missing.",
                request
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleHttpMessageNotReadable(
            HttpMessageNotReadableException exception,
            HttpServletRequest request) {

        return failure(
                HttpStatus.BAD_REQUEST,
                "Malformed JSON request or invalid field value.",
                request
        );
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodArgumentTypeMismatchException(
            MethodArgumentTypeMismatchException exception,
            HttpServletRequest request) {

        String message;

        if (exception.getRequiredType() != null
                && exception.getRequiredType().isEnum()) {

            String allowedValues =
                    Arrays.stream(
                                    exception.getRequiredType().getEnumConstants()
                            )
                            .map(Object::toString)
                            .reduce(
                                    (first, second) -> first + ", " + second
                            )
                            .orElse("");

            message = String.format(
                    "Invalid value '%s' for '%s'. Allowed values are: %s.",
                    exception.getValue(),
                    exception.getName(),
                    allowedValues
            );

        } else {

            message = String.format(
                    "Invalid value '%s' for parameter '%s'.",
                    exception.getValue(),
                    exception.getName()
            );
        }

        return failure(
                HttpStatus.BAD_REQUEST,
                message,
                request
        );
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDeniedException(
            AccessDeniedException exception,
            HttpServletRequest request) {

        return failure(
                HttpStatus.FORBIDDEN,
                "You do not have permission to access this resource.",
                request
        );
    }

    /**
     * A feature that the licence of the mess does not allow.
     *
     * <p>The message is returned, because it names the feature and
     * tells the owner what to do. The generic refusal of an access
     * denied exception stays generic.
     */
    @ExceptionHandler(LicenseEntitlementException.class)
    public ResponseEntity<ApiResponse<Void>>
            handleLicenseEntitlementException(
                    LicenseEntitlementException exception,
                    HttpServletRequest request) {

        return failure(
                HttpStatus.FORBIDDEN,
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDataIntegrityViolation(
            DataIntegrityViolationException exception,
            HttpServletRequest request) {

        log.warn(
                "Database constraint conflict for {}",
                request.getRequestURI(),
                exception
        );

        String message =
                "This operation conflicts with existing data. "
                        + "Refresh and check the current state before trying again.";

        if (containsConstraint(
                exception,
                "uk_meal_records_mess_customer_menu"
        )) {

            message =
                    "This customer's meal has already been recorded "
                            + "for the selected menu.";
        }

        return failure(
                HttpStatus.CONFLICT,
                message,
                request
        );
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ApiResponse<Void>> handleLockingFailure(
            PessimisticLockingFailureException exception,
            HttpServletRequest request) {

        log.warn(
                "Database locking conflict for {}; type={}",
                request.getRequestURI(),
                exception.getClass().getName()
        );

        return failure(
                HttpStatus.CONFLICT,
                "Another operation is updating this data. "
                        + "Refresh and try again.",
                request
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleException(
            Exception exception,
            HttpServletRequest request) {

        /*
         * The failure is unexpected, so it is logged with its type
         * and its stack trace.
         *
         * <p>The message of the failure is not logged. A message is
         * prose that any change may fill with a value that must not
         * reach the log, and the message of a failure that reached
         * the AppSumo API carries the requested URI, which holds the
         * license key in its path and the access token in its query.
         * The same holds for the cause chain.
         *
         * <p>The type of every failure in the cause chain is logged
         * instead. It is what tells an operator whether the service
         * was unreachable or refused the request, and it cannot hold
         * a value.
         *
         * <p>The stack trace is logged frame by frame, because a
         * frame names a class and a line and carries nothing that
         * was written by hand.
         */
        log.error(
                "Unexpected error for {}; type={}",
                request.getRequestURI(),
                causeTypes(exception)
        );

        for (StackTraceElement frame : exception.getStackTrace()) {
            log.error("  at {}", frame);
        }

        return failure(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected error occurred. Please try again later.",
                request
        );
    }

    /**
     * The types of the failure and of every failure that caused it.
     *
     * <p>Only the types are collected. A message is prose that any
     * change may fill with a value that must not reach the log, and
     * the message of a failure that reached the AppSumo API carries
     * the requested URI, which holds the license key in its path and
     * the access token in its query.
     *
     * <p>The chain is walked with a bound, because a cause that
     * points at itself would otherwise never end.
     */
    private String causeTypes(Throwable failure) {

        /*
         * An AppSumo failure carries its own sanitized chain, whose
         * elements name the type of the failure they stand for. It
         * knows how to name them.
         */
        if (failure instanceof AppSumoApiException appSumoFailure) {
            return appSumoFailure.getCauseTypes();
        }

        StringBuilder builder = new StringBuilder();

        Throwable current = failure;

        int depth = 0;

        while (current != null && depth < MAX_CAUSE_DEPTH) {

            if (depth > 0) {
                builder.append(" caused by ");
            }

            builder.append(current.getClass().getName());

            Throwable next = current.getCause();

            if (next == current) {
                break;
            }

            current = next;

            depth++;
        }

        return builder.toString();
    }

    private ResponseEntity<ApiResponse<Void>> failure(
            HttpStatus status,
            String message,
            HttpServletRequest request) {

        ApiResponse<Void> response =
                ApiResponse.failure(
                        message,
                        request.getRequestURI(),
                        null
                );

        return ResponseEntity
                .status(status)
                .body(response);
    }

    /*
     * Database details are inspected internally, never returned
     * directly to the client.
     */
    private boolean containsConstraint(
            Throwable exception,
            String constraintName) {

        Throwable current = exception;

        while (current != null) {

            String message = current.getMessage();

            if (message != null
                    && message.contains(constraintName)) {
                return true;
            }

            Throwable cause = current.getCause();

            if (cause == current) {
                break;
            }

            current = cause;
        }

        return false;
    }
}