package com.maritimeops.shippingline.interfaces.rest;

import com.maritimeops.shippingline.application.ShippingLines;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class ApiProblems extends ResponseEntityExceptionHandler {
    @ExceptionHandler(ShippingLines.NotFound.class)
    ProblemDetail missing() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Shipping line does not exist.");
    }

    @ExceptionHandler({ShippingLines.StaleVersion.class, OptimisticLockingFailureException.class})
    ProblemDetail stale() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.PRECONDITION_FAILED, "Reload the shipping line and retry with its current ETag.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail integrity(DataIntegrityViolationException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && "uq_shipping_line_code".equals(violation.getConstraintName())) {
                return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "The shipping line code is already registered.");
            }
        }
        logger.error("Unexpected shipping line persistence constraint failure");
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "The shipping line could not be saved.");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
                                                                 HttpHeaders headers, HttpStatusCode status,
                                                                 WebRequest request) {
        var problem = ProblemDetail.forStatusAndDetail(status, "Check the invalid fields and retry.");
        problem.setProperty("invalidFields", exception.getFieldErrors().stream()
                .map(error -> error.getField()).distinct().sorted().toList());
        return handleExceptionInternal(exception, problem, headers, status, request);
    }
}
