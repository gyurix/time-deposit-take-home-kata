package org.ikigaidigital.services.exceptions;

import java.io.Serial;

public class BalanceUpdateInProgressException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public BalanceUpdateInProgressException() {
        super("Another balance update is in progress");
    }
}
