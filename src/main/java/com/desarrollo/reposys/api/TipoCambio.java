package com.desarrollo.reposys.api;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Tasa en C$ por US$ y origen del valor. */
public record TipoCambio(BigDecimal cordobasPorDolar, LocalDateTime consultado, boolean enLinea) {
}
