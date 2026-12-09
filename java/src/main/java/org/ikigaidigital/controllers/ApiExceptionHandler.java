package org.ikigaidigital.controllers;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.util.DisconnectedClientHelper;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Objects;

@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final String RETRY_AFTER_SECONDS = "5";

    @ExceptionHandler
    public ResponseEntity<Object> handleOtherException(Exception exception, WebRequest request) {
        ErrorType type = ErrorType.of(exception);
        return exception instanceof ErrorResponse response
                ? problem(exception, type, response.getStatusCode(), response.getHeaders(), request)
                : problem(exception, type, type.getStatus(), new HttpHeaders(), request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpRequestMethodNotSupported(HttpRequestMethodNotSupportedException exception,
                                                                         HttpHeaders headers, HttpStatusCode status,
                                                                         WebRequest request) {
        return handleExceptionInternal(exception, null, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body, HttpHeaders headers,
                                                             HttpStatusCode status, WebRequest request) {
        return problem(exception, ErrorType.of(exception), status, headers, request);
    }

    private ResponseEntity<Object> problem(Exception exception, ErrorType type, HttpStatusCode status,
                                           HttpHeaders headers, WebRequest request) {
        ServletWebRequest servletWebRequest = (ServletWebRequest) request;
        if (DisconnectedClientHelper.isClientDisconnectedException(exception)) {
            log.debug("{} {} aborted by the client", sanitize(servletWebRequest.getRequest().getMethod()),
                    sanitize(servletWebRequest.getRequest().getRequestURI()));
            return null;
        }
        log(exception, type, status, servletWebRequest.getRequest());
        HttpServletResponse response = servletWebRequest.getResponse();
        if (response != null && response.isCommitted()) {
            return null;
        }
        HttpHeaders responseHeaders = new HttpHeaders();
        responseHeaders.addAll(headers);
        if (status.value() == HttpStatus.SERVICE_UNAVAILABLE.value() && responseHeaders.getFirst(HttpHeaders.RETRY_AFTER) == null) {
            responseHeaders.set(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS);
        }
        return ResponseEntity.status(status)
                .headers(responseHeaders)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(type.toProblem(status, instance(servletWebRequest.getRequest().getRequestURI())));
    }

    private static void log(Exception exception, ErrorType type, HttpStatusCode status, HttpServletRequest request) {
        String method = sanitize(request.getMethod());
        String uri = sanitize(request.getRequestURI());
        if (status.value() == HttpStatus.SERVICE_UNAVAILABLE.value()) {
            log.warn("{} {} unavailable with {}: {}", method, uri, type.getCode(), sanitize(exception.getMessage()));
        } else if (status.is5xxServerError()) {
            log.error("{} {} failed with {}", method, uri, type.getCode(), exception);
        } else {
            log.info("{} {} rejected with {}: {}", method, uri, type.getCode(), sanitize(exception.getMessage()));
        }
    }

    static URI instance(String requestUri) {
        try {
            return requestUri == null ? null : new URI(requestUri);
        } catch (URISyntaxException exception) {
            return null;
        }
    }

    static String sanitize(String value) {
        return Objects.toString(value, "").replaceAll("\\p{Cntrl}", "_");
    }
}
