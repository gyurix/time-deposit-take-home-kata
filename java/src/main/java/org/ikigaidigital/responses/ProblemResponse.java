package org.ikigaidigital.responses;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Problem", description = "An RFC 9457 problem detail extended with the service's own error code")
public record ProblemResponse(
        @Schema(example = "urn:time-deposits:error:TD-1001", requiredMode = Schema.RequiredMode.REQUIRED) String type,
        @Schema(example = "Invalid parameter", requiredMode = Schema.RequiredMode.REQUIRED) String title,
        @Schema(example = "400", requiredMode = Schema.RequiredMode.REQUIRED) int status,
        @Schema(example = "A request parameter or header has an invalid value", requiredMode = Schema.RequiredMode.REQUIRED)
        String detail,
        @Schema(example = "/time-deposits/balance-updates", requiredMode = Schema.RequiredMode.NOT_REQUIRED) String instance,
        @Schema(example = "TD-1001", requiredMode = Schema.RequiredMode.REQUIRED) String code) {
}
