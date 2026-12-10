package org.ikigaidigital.services.dtos;

import java.math.BigDecimal;

public record SaveOutcome(int saved, int rejected, BigDecimal interestAdded) {

    public SaveOutcome plus(SaveOutcome other) {
        return new SaveOutcome(saved + other.saved, rejected + other.rejected, interestAdded.add(other.interestAdded));
    }
}
