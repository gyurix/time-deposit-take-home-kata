package org.ikigaidigital.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.ikigaidigital.responses.BalanceUpdateResponse;
import org.ikigaidigital.responses.ProblemResponse;
import org.ikigaidigital.responses.TimeDepositResponse;
import org.ikigaidigital.services.TimeDepositService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping(path = "/time-deposits", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Tag(name = "Time deposits")
@ApiResponse(responseCode = "406", description = "The client does not accept JSON (TD-1004)",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
@ApiResponse(responseCode = "500", description = "Unexpected error (TD-5000)",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
@ApiResponse(responseCode = "503", description = "The database cannot be reached or is overloaded; retry after the "
        + "Retry-After header (TD-5001)",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
public class TimeDepositController {

    private final TimeDepositService service;

    @GetMapping
    @Operation(summary = "Retrieve all time deposits",
            description = "Deposits are ordered by id, their withdrawals by date.")
    @ApiResponse(responseCode = "200", description = "All time deposits with their withdrawals")
    public List<TimeDepositResponse> getAll() {
        return service.retrieve().stream().map(TimeDepositResponse::of).toList();
    }

    @PostMapping("/balance-updates")
    @Operation(summary = "Update the balances of all time deposits",
            description = "Adds one month of interest to every deposit that is due: not yet credited in the as-of "
                    + "month or later. Deposits are credited in batches that commit one by one, and a deposit is never "
                    + "credited twice in a month, so a failed or interrupted run can simply be repeated.")
    @ApiResponse(responseCode = "200", description = "Run summary; zero credits means no deposits were credited")
    @ApiResponse(responseCode = "400", description = "Invalid date (TD-1000, TD-1001, TD-1006)",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
    @ApiResponse(responseCode = "409", description = "Another balance update is in progress (TD-1007)",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
    public BalanceUpdateResponse updateBalances(
            @Parameter(description = "As-of date (yyyy-MM-dd), not after today; defaults to today in the bank's time zone",
                    example = "2024-02-16")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return BalanceUpdateResponse.of(date == null ? service.updateBalances() : service.updateBalances(date));
    }
}
