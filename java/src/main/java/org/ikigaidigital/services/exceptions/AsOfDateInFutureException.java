package org.ikigaidigital.services.exceptions;

import java.io.Serial;
import java.time.LocalDate;

public class AsOfDateInFutureException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public AsOfDateInFutureException(LocalDate asOfDate, LocalDate today) {
        super("The as-of date " + asOfDate + " is after today, " + today);
    }
}
