package com.bruzfin.api.imports.adapter.in.web;

import com.bruzfin.api.imports.domain.ImportsException;
import com.bruzfin.api.imports.domain.ImportsException.Reason;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Regras da fila violadas viram Problem Details com um {@code code} estável (ex.: {@code imports.item-not-found}). */
@RestControllerAdvice(assignableTypes = {ReviewController.class, ImportController.class})
class ImportsProblems {

    @ExceptionHandler(ImportsException.class)
    ResponseEntity<ProblemDetail> handle(ImportsException e) {
        HttpStatus status = status(e.reason());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code(e.reason()));
        return ResponseEntity.status(status).body(problem);
    }

    static String code(Reason reason) {
        return "imports." + reason.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    static HttpStatus status(Reason reason) {
        return switch (reason) {
            case ITEM_NOT_FOUND, ACCOUNT_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CATEGORY_REQUIRED, ENTRY_REJECTED, INVALID_AMOUNT, INVALID_DATE, INVALID_TEXT, TOO_MANY_ITEMS,
                    EMPTY_FILE, UNSUPPORTED_FILE, UNREADABLE_FILE, COLUMNS_REQUIRED, INVALID_COLUMNS ->
                HttpStatus.BAD_REQUEST;
            case FILE_TOO_LARGE -> HttpStatus.CONTENT_TOO_LARGE;
            case HOUSEHOLD_NOT_READY, ALREADY_DECIDED -> HttpStatus.CONFLICT;
        };
    }
}
