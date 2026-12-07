package com.bruzfin.api.catalog.adapter.in.web;

import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Regras dos cadastros violadas viram Problem Details com um {@code code} estável (ex.: {@code catalog.tag-name-taken}). */
@RestControllerAdvice(assignableTypes = {CategoryController.class, MerchantController.class, TagController.class})
class CatalogProblems {

    @ExceptionHandler(CatalogException.class)
    ResponseEntity<ProblemDetail> handle(CatalogException e) {
        HttpStatus status = status(e.reason());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.reason().message());
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code(e.reason()));
        return ResponseEntity.status(status).body(problem);
    }

    static String code(Reason reason) {
        return "catalog." + reason.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    static HttpStatus status(Reason reason) {
        return switch (reason) {
            case CATEGORY_NOT_FOUND, MERCHANT_NOT_FOUND, TAG_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case INVALID_CATEGORY_NAME, INVALID_MERCHANT_NAME, INVALID_STATEMENT_NAME, INVALID_TAG_NAME, INVALID_LIMIT,
                 LIMIT_ONLY_FOR_EXPENSES, REPLACEMENT_REQUIRED, INVALID_REPLACEMENT, TOO_MANY_TAGS_ON_MERCHANT ->
                    HttpStatus.BAD_REQUEST;
            case HOUSEHOLD_NOT_READY, CATEGORY_NAME_TAKEN, MERCHANT_NAME_TAKEN, STATEMENT_NAME_TAKEN, TAG_NAME_TAKEN,
                 LAST_CATEGORY_OF_KIND, CATEGORY_KIND_IN_USE, TOO_MANY_CATEGORIES, TOO_MANY_MERCHANTS, TOO_MANY_TAGS -> HttpStatus.CONFLICT;
        };
    }
}
