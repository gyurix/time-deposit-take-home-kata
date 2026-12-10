package org.ikigaidigital.responses;

import io.swagger.v3.oas.annotations.media.Schema;
import org.ikigaidigital.db.entities.Withdrawal;

import java.time.LocalDate;

@Schema(name = "Withdrawal")
public record WithdrawalResponse(
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED) int id,
        @Schema(description = "Decimal amount with two decimal places, as a string so no client loses precision",
                format = "decimal", example = "250.00", requiredMode = Schema.RequiredMode.REQUIRED) String amount,
        @Schema(example = "2024-01-20", requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date) {

    public static WithdrawalResponse of(Withdrawal withdrawal) {
        return new WithdrawalResponse(withdrawal.id(), withdrawal.amount().toPlainString(), withdrawal.date());
    }
}
