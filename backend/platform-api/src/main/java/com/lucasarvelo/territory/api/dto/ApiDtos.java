package com.lucasarvelo.territory.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** DTO records for the REST API. */
public final class ApiDtos {

    private ApiDtos() {
    }

    public record Totals(
            int municipalities,
            long population,
            long companies,
            int fuelStations,
            int matchedFuelStations,
            BigDecimal avgDieselPrice,
            BigDecimal avgPetrol95Price,
            int municipalitiesWithWarnings) {
    }

    public record QualitySummary(int total, int pass, int warn, int fail, double passRate) {
    }

    public record LastRefresh(
            Long runId,
            String jobName,
            String status,
            String trigger,
            Instant startedAt,
            Instant finishedAt,
            Long durationMs,
            String message) {
    }

    public record TopMunicipality(
            String municipalityCode,
            String municipalityName,
            String province,
            int population,
            int companies,
            int fuelStationCount,
            BigDecimal avgDieselPrice,
            BigDecimal opportunityScore) {
    }

    public record ProvinceHighlight(
            String province,
            String provinceCode,
            int municipalityCount,
            long population,
            long companies,
            int fuelStationCount,
            BigDecimal avgDieselPrice,
            BigDecimal avgPetrol95Price,
            BigDecimal avgOpportunityScore,
            String topMunicipality) {
    }

    public record SourceStatus(
            String key,
            String name,
            String dataset,
            String latestMode,
            Instant fetchedAt,
            Long rowCount,
            Long skippedCount,
            Integer latestYear,
            String sourceUrl) {
    }

    public record SnapshotInfo(
            Long id,
            String mode,
            Instant fetchedAt,
            String sourceUrl,
            long rowCount,
            long skippedCount,
            String status,
            Instant createdAt) {
    }

    public record SourceDetail(
            String key,
            String name,
            String dataset,
            String description,
            String sourceUrl,
            String liveUrl,
            String license,
            String attribution,
            String snapshotFile,
            Integer manifestYear,
            Long manifestRowCount,
            Long manifestRawRowCount,
            Long manifestCandidateRowCount,
            String filter,
            Instant manifestFetchedAt,
            SnapshotInfo latestSnapshot) {
    }

    public record OverviewResponse(
            Totals totals,
            QualitySummary quality,
            LastRefresh lastRefresh,
            List<TopMunicipality> topMunicipalities,
            List<ProvinceHighlight> provinceHighlights,
            List<SourceStatus> sources,
            boolean refreshInProgress) {
    }

    public record TerritoryItem(
            String municipalityCode,
            String municipalityName,
            String province,
            String provinceCode,
            int population,
            int companies,
            int fuelStationCount,
            BigDecimal avgDieselPrice,
            BigDecimal avgPetrol95Price,
            BigDecimal minDieselPrice,
            BigDecimal maxDieselPrice,
            BigDecimal dieselPriceSpread,
            BigDecimal stationsPer10kPopulation,
            BigDecimal populationScore,
            BigDecimal businessScore,
            BigDecimal coverageScore,
            BigDecimal pricingScore,
            BigDecimal opportunityScore,
            boolean eligible,
            String dataQualityFlag,
            String dataQualityNotes,
            Instant updatedAt) {
    }

    public record TerritoriesResponse(List<TerritoryItem> items, long total, int page, int size) {
    }

    public record ProvinceSummary(
            String province,
            String provinceCode,
            int municipalityCount,
            long population,
            long companies,
            int fuelStationCount,
            BigDecimal avgDieselPrice,
            BigDecimal avgPetrol95Price,
            BigDecimal avgOpportunityScore,
            String topMunicipality,
            String topMunicipalityCode,
            BigDecimal topOpportunityScore,
            Instant updatedAt) {
    }

    public record RunSummary(
            long id,
            String jobName,
            String trigger,
            String status,
            Instant startedAt,
            Instant finishedAt,
            Long durationMs,
            long readCount,
            long writeCount,
            long skippedCount,
            String message,
            Long jobExecutionId) {
    }

    public record RunsResponse(List<RunSummary> items) {
    }

    public record RunStep(
            String stepName,
            String status,
            long readCount,
            long writeCount,
            long skippedCount,
            Long durationMs,
            Instant startedAt,
            Instant finishedAt,
            String exitMessage) {
    }

    public record RunDetail(RunSummary run, List<RunStep> steps, List<String> logLines) {
    }

    public record QualityCheck(
            long id,
            String checkName,
            String dimension,
            String status,
            long affectedCount,
            long totalCount,
            BigDecimal passRate,
            String threshold,
            String detail,
            Instant checkedAt,
            Long runId) {
    }

    public record QualityResponse(
            RunSummary run,
            QualitySummary summary,
            List<QualityCheck> checks,
            Instant checkedAt,
            Long runId) {
    }

    public record SourcesResponse(
            String mode,
            String snapshotGeneratedAt,
            String snapshotNote,
            List<SourceDetail> sources) {
    }

    public record RefreshResponse(boolean accepted, String trigger, String message) {
    }

    public record ApiError(String error, String message, Map<String, String> fieldErrors) {
    }
}
