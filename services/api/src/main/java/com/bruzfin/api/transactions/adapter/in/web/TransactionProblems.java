package com.bruzfin.api.transactions.adapter.in.web;

import com.bruzfin.api.transactions.domain.TransactionException;
import com.bruzfin.api.transactions.domain.TransactionException.Reason;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Regras dos lançamentos violadas viram Problem Details com um {@code code} estável (ex.: {@code transaction.not-found}). */
@RestControllerAdvice(assignableTypes = TransactionController.class)
class TransactionProblems {

    @ExceptionHandler(TransactionException.class)
    ResponseEntity<ProblemDetail> handle(TransactionException e) {
        HttpStatus status = status(e.reason());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.reason().message());
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code(e.reason()));
        return ResponseEntity.status(status).body(problem);
    }

    static String code(Reason reason) {
        return "transaction." + reason.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    static HttpStatus status(Reason reason) {
        return switch (reason) {
            case NOT_FOUND, ACCOUNT_NOT_FOUND, CATEGORY_NOT_FOUND, MERCHANT_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CATEGORY_DOES_NOT_MATCH, INVALID_AMOUNT, INVALID_DESCRIPTION, INVALID_DATE, INVALID_TAG,
                 TOO_MANY_TAGS, INVALID_MONTH -> HttpStatus.BAD_REQUEST;
            case HOUSEHOLD_NOT_READY, TOO_MANY_HOUSEHOLD_TAGS -> HttpStatus.CONFLICT;
        };
    }
}
