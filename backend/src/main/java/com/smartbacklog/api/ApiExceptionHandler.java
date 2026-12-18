package com.smartbacklog.api;

import com.smartbacklog.model.AppException;
import com.smartbacklog.model.ProblemType;
import com.smartbacklog.model.RunMeta;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Every failure leaves as an RFC 9457 ProblemDetail carrying {@code requestId} and {@code retryable} (SDD §5.3).
 * {@link ProblemType} decides slug, status, title and retryable; nothing here restates the catalogue.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private static final String TYPE_PREFIX = "urn:smart-backlog:problem:";

    private final String uploadLimitDetail;

    public ApiExceptionHandler(
            @Value("${app.limits.max-file-bytes}") DataSize maxDocument,
            @Value("${app.limits.max-backlog-bytes}") DataSize maxBacklog) {
        // The resolver aborts before counting the bytes, so the detail can name only the limits.
        this.uploadLimitDetail = "The upload exceeds the size limit of %d MB per document and %d MB per backlog."
                .formatted(maxDocument.toMegabytes(), maxBacklog.toMegabytes());
    }

    @ExceptionHandler(AppException.class)
    ResponseEntity<ProblemDetail> handleApp(AppException e, HttpServletRequest request) {
        var body = problem(e.type(), e.detail(), request.getRequestURI());
        e.properties().forEach(body::setProperty);
        log(body, null);
        var response = ResponseEntity.status(e.type().status());
        if (e.retryAfterSeconds() != null) {
            response.header(HttpHeaders.RETRY_AFTER, e.retryAfterSeconds().toString());
        }
        return response.body(body);
    }

    // A malformed multipart body is the client's fault; left alone it would surface as a 500.
    @ExceptionHandler(MultipartException.class)
    ResponseEntity<ProblemDetail> handleMultipart(MultipartException e, HttpServletRequest request) {
        return handleApp(
                new AppException(ProblemType.INVALID_REQUEST, "The multipart body could not be parsed."), request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception e, HttpServletRequest request) {
        // The message and stack trace may hold internals or input, so they reach the log only, never the client.
        var body = problem(
                ProblemType.INTERNAL_ERROR,
                "An unexpected error occurred. Quote the request id when reporting it.",
                request.getRequestURI());
        log(body, e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    // Spring's default would be a bare 413; the catalogue wants input-too-large like every other limit (SDD §4.4).
    @Override
    protected @Nullable ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var body = problem(ProblemType.INPUT_TOO_LARGE, uploadLimitDetail, path(request));
        log(body, null);
        return super.handleExceptionInternal(ex, body, headers, HttpStatus.CONTENT_TOO_LARGE, request);
    }

    /**
     * Spring MVC's own errors. A 400 (unreadable body, missing or mistyped parameter) is our invalid-request; other
     * statuses (404, 405, …) have no catalogue entry and keep Spring's type and title, gaining the two extensions.
     */
    @Override
    protected @Nullable ResponseEntity<Object> handleExceptionInternal(
            Exception ex, @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        var spring = body instanceof ProblemDetail pd ? pd : ProblemDetail.forStatus(statusCode);
        var problem = statusCode.value() == 400
                ? problem(ProblemType.INVALID_REQUEST, spring.getDetail(), path(request))
                : withExtensions(spring, false, path(request));
        log(problem, null);
        return super.handleExceptionInternal(ex, problem, headers, statusCode, request);
    }

    private static ProblemDetail problem(ProblemType type, String detail, String path) {
        var body = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(type.status()), detail);
        body.setType(URI.create(TYPE_PREFIX + type.slug()));
        body.setTitle(type.title());
        return withExtensions(body, type.retryable(), path);
    }

    private static ProblemDetail withExtensions(ProblemDetail body, boolean retryable, String path) {
        body.setInstance(URI.create(path));
        body.setProperty("requestId", MDC.get(RunMeta.MDC_REQUEST_ID));
        body.setProperty("retryable", retryable);
        return body;
    }

    private static String path(WebRequest request) {
        var servlet = ((NativeWebRequest) request).getNativeRequest(HttpServletRequest.class);
        return servlet == null ? "" : servlet.getRequestURI();
    }

    /** Slug and status only: details can quote API messages and file names, which stay out of the logs. */
    private static void log(ProblemDetail body, @Nullable Exception unexpected) {
        // Spring leaves the type unset for its own errors; RFC 9457 reads that as about:blank.
        var type = Objects.toString(body.getType(), "about:blank").replace(TYPE_PREFIX, "");
        if (body.getStatus() < 500) {
            log.warn("request.rejected type={} status={}", type, body.getStatus());
        } else if (unexpected != null) {
            log.error("request.failed type={} status={}", type, body.getStatus(), unexpected);
        } else {
            log.error("request.failed type={} status={}", type, body.getStatus());
        }
    }
}
