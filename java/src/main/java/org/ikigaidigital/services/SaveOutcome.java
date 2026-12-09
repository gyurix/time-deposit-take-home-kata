package org.ikigaidigital.services;

public record SaveOutcome(int saved, int rejected) {

    public SaveOutcome plus(SaveOutcome other) {
        return new SaveOutcome(saved + other.saved, rejected + other.rejected);
    }
}
