package com.bruzfin.api.insights.domain;

/**
 * Como dividir o total. Em {@link #TAG}, um lançamento com duas tags conta nas duas (a soma dos grupos pode passar
 * do total gasto); lançamentos sem tag vão para "Sem tag".
 */
public enum ChartGrouping {
    NONE, CATEGORY, MERCHANT, TAG, ACCOUNT
}
