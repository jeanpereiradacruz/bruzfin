package com.bruzfin.api.insights.adapter.in.web;

import com.bruzfin.api.insights.domain.InsightsException;
import com.bruzfin.api.insights.domain.InsightsException.Reason;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Pedidos de resumo e de gráfico recusados viram Problem Details com um {@code code} (ex.: {@code insights.chart-not-found}). */
@RestControllerAdvice(assignableTypes = {SummaryController.class, ChartController.class})
class InsightsProblems {

    @ExceptionHandler(InsightsException.class)
    ResponseEntity<ProblemDetail> handle(InsightsException e) {
        HttpStatus status = status(e.reason());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.reason().message());
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code(e.reason()));
        return ResponseEntity.status(status).body(problem);
    }

    static String code(Reason reason) {
        return "insights." + reason.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    static HttpStatus status(Reason reason) {
        return switch (reason) {
            case CHART_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case INVALID_MONTH, INVALID_CHART_NAME, CHART_BALANCE_GROUPED, CHART_IN_OUT_GROUPED,
                 CHART_DONUT_UNGROUPED, INVALID_CHART_PERIOD, INVALID_CHART_ORDER -> HttpStatus.BAD_REQUEST;
            case HOUSEHOLD_NOT_READY, CHART_LIMIT_REACHED -> HttpStatus.CONFLICT;
        };
    }
}
