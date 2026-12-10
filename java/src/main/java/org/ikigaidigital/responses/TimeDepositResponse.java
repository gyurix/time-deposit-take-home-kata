package org.ikigaidigital.responses;

import io.swagger.v3.oas.annotations.media.Schema;
import org.ikigaidigital.db.entities.TimeDeposit;

import java.time.LocalDate;
import java.util.List;

@Schema(name = "TimeDeposit")
public record TimeDepositResponse(
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED) int id,
        @Schema(example = "basic", requiredMode = Schema.RequiredMode.REQUIRED) String planType,
        @Schema(description = "Decimal amount with two decimal places, as a string so no client loses precision",
                format = "decimal", example = "1234567.89", requiredMode = Schema.RequiredMode.REQUIRED) String balance,
        @Schema(example = "2024-01-01", requiredMode = Schema.RequiredMode.REQUIRED) LocalDate openedDate,
        @Schema(description = "The as-of date of the last run that credited interest; null if none did",
                example = "2024-02-16", nullable = true, requiredMode = Schema.RequiredMode.REQUIRED)
        LocalDate lastInterestAppliedDate,
        @Schema(description = "Ordered by date", requiredMode = Schema.RequiredMode.REQUIRED)
        List<WithdrawalResponse> withdrawals) {

    public static TimeDepositResponse of(TimeDeposit deposit) {
        return new TimeDepositResponse(deposit.getId(), deposit.getPlanType(), deposit.getBalance().toPlainString(),
                deposit.getOpenedDate(), deposit.getLastInterestAppliedDate(),
                deposit.getWithdrawals().stream().map(WithdrawalResponse::of).toList());
    }
}
