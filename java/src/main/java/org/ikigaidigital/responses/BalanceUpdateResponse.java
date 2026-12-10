package org.ikigaidigital.responses;

import io.swagger.v3.oas.annotations.media.Schema;
import org.ikigaidigital.services.dtos.BalanceUpdate;

import java.time.LocalDate;

@Schema(name = "BalanceUpdate")
public record BalanceUpdateResponse(
        @Schema(example = "2024-02-16", requiredMode = Schema.RequiredMode.REQUIRED) LocalDate asOfDate,
        @Schema(description = "Deposits this run credited", example = "2", requiredMode = Schema.RequiredMode.REQUIRED)
        int creditedDeposits,
        @Schema(format = "decimal", description = "Total interest added by this run", example = "6172.84",
                requiredMode = Schema.RequiredMode.REQUIRED) String interestAdded,
        @Schema(description = "Due deposits whose new balance the database rejected; they stay due and are logged",
                example = "0", requiredMode = Schema.RequiredMode.REQUIRED) int rejectedDeposits,
        @Schema(description = "Due deposits skipped because their stored state changed",
                example = "0", requiredMode = Schema.RequiredMode.REQUIRED) int skippedChangedDeposits) {

    public static BalanceUpdateResponse of(BalanceUpdate update) {
        return new BalanceUpdateResponse(update.asOfDate(), update.creditedDeposits(), update.interestAdded().setScale(2).toPlainString(),
                update.rejectedDeposits(), update.skippedChangedDeposits());
    }
}
