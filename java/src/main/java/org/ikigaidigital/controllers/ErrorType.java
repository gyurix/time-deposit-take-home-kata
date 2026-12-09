package org.ikigaidigital.controllers;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.ikigaidigital.services.AsOfDateInFutureException;
import org.ikigaidigital.services.BalanceUpdateInProgressException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestValueException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;

@Getter
@RequiredArgsConstructor
public enum ErrorType {
    INVALID_REQUEST("TD-1000", HttpStatus.BAD_REQUEST, "Invalid request", "The request is invalid"),
    INVALID_PARAMETER("TD-1001", HttpStatus.BAD_REQUEST, "Invalid parameter",
            "A request parameter or header has an invalid value"),
    RESOURCE_NOT_FOUND("TD-1002", HttpStatus.NOT_FOUND, "Resource not found", "The requested resource does not exist"),
    METHOD_NOT_ALLOWED("TD-1003", HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed",
            "The HTTP method is not supported by this resource"),
    NOT_ACCEPTABLE("TD-1004", HttpStatus.NOT_ACCEPTABLE, "Not acceptable", "Responses are only available as JSON"),
    MISSING_VALUE("TD-1005", HttpStatus.BAD_REQUEST, "Missing value", "A required request header or parameter is missing"),
    AS_OF_DATE_IN_FUTURE("TD-1006", HttpStatus.BAD_REQUEST, "As-of date in the future",
            "The as-of date must not be after today in the bank's time zone"),
    BALANCE_UPDATE_IN_PROGRESS("TD-1007", HttpStatus.CONFLICT, "Balance update in progress",
            "Another balance update is in progress; retry once it has finished"),
    UNEXPECTED_ERROR("TD-5000", HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error", "An unexpected error occurred"),
    SERVICE_UNAVAILABLE("TD-5001", HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable",
            "The service cannot reach its database right now; retry shortly");

    private final String code;
    private final HttpStatus status;
    private final String title;
    private final String detail;

    public URI getType() {
        return URI.create("urn:time-deposits:error:" + code);
    }

    static ErrorType of(Exception exception) {
        return switch (exception) {
            case TypeMismatchException _ -> INVALID_PARAMETER;
            case MissingRequestValueException _ -> MISSING_VALUE;
            case NoResourceFoundException _ -> RESOURCE_NOT_FOUND;
            case HttpRequestMethodNotSupportedException _ -> METHOD_NOT_ALLOWED;
            case HttpMediaTypeNotAcceptableException _ -> NOT_ACCEPTABLE;
            case AsOfDateInFutureException _ -> AS_OF_DATE_IN_FUTURE;
            case BalanceUpdateInProgressException _ -> BALANCE_UPDATE_IN_PROGRESS;
            case DataAccessResourceFailureException _, TransientDataAccessException _ -> SERVICE_UNAVAILABLE;
            case ErrorResponse response when response.getStatusCode().is4xxClientError() -> INVALID_REQUEST;
            default -> UNEXPECTED_ERROR;
        };
    }

    static ErrorType of(HttpStatusCode status) {
        return switch (status.value()) {
            case 404 -> RESOURCE_NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 406 -> NOT_ACCEPTABLE;
            case 503 -> SERVICE_UNAVAILABLE;
            default -> status.is4xxClientError() ? INVALID_REQUEST : UNEXPECTED_ERROR;
        };
    }

    ProblemDetail toProblem(HttpStatusCode status, URI instance) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(getType());
        problem.setTitle(title);
        problem.setInstance(instance);
        problem.setProperty("code", code);
        return problem;
    }
}
