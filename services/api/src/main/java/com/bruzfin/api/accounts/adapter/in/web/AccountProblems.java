package com.bruzfin.api.accounts.adapter.in.web;

import com.bruzfin.api.accounts.domain.AccountException;
import com.bruzfin.api.accounts.domain.AccountException.Reason;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Regras de contas violadas viram Problem Details com um {@code code} estável (ex.: {@code account.pays-a-card}). */
@RestControllerAdvice(assignableTypes = AccountController.class)
class AccountProblems {

    @ExceptionHandler(AccountException.class)
    ResponseEntity<ProblemDetail> handle(AccountException e) {
        HttpStatus status = status(e.reason());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.reason().message());
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code(e.reason()));
        return ResponseEntity.status(status).body(problem);
    }

    static String code(Reason reason) {
        return "account." + reason.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    static HttpStatus status(Reason reason) {
        return switch (reason) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case VISIBILITY_OWNER_ONLY -> HttpStatus.FORBIDDEN;
            case INVALID_NAME, INVALID_AMOUNT, INVALID_LIMIT, INVALID_DAY, BALANCE_REQUIRED, CARD_TERMS_REQUIRED,
                 INVALID_PAYMENT_ACCOUNT, PAYMENT_ACCOUNT_NOT_SHARED -> HttpStatus.BAD_REQUEST;
            case HOUSEHOLD_NOT_READY, PAYS_SOMEONE_ELSES_CARD, PAYS_A_CARD, TYPE_CHANGE_NOT_ALLOWED,
                 TOO_MANY_ACCOUNTS -> HttpStatus.CONFLICT;
        };
    }
}
