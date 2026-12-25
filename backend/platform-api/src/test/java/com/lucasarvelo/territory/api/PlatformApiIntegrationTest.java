package com.lucasarvelo.territory.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucasarvelo.territory.api.pipeline.RefreshService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * API integration tests against Testcontainers PostgreSQL using the tiny fixture snapshots
 * (see batch-jobs fixtures): 7 municipalities, 7 companies rows, 11 fuel stations.
 */
@SpringBootTest(classes = PlatformApiApplication.class)
@AutoConfigureMockMvc
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PlatformApiIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("territory")
            .withUsername("territory")
            .withPassword("territory");

    static {
        // Start eagerly so @DynamicPropertySource can resolve the mapped port while the Spring
        // context loads, regardless of JUnit extension ordering with @AutoConfigureMockMvc.
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    RefreshService refreshService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeAll
    void seed() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE mart_territory_profile, mart_province_summary, data_quality_results,
                    pipeline_run_steps, pipeline_runs, source_snapshots,
                    raw_population, raw_companies, raw_fuel_stations
                RESTART IDENTITY CASCADE
                """);
        assertTrue(refreshService.runPipeline("MANUAL"), "fixture pipeline should complete");
    }

    // ------------------------------------------------------------------ helpers

    private JsonNode getJson(String url) throws Exception {
        return getJson(URI.create(url));
    }

    private JsonNode getJson(URI uri) throws Exception {
        MvcResult result = mockMvc.perform(get(uri))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode errorJson(String method, String url, int expectedStatus) throws Exception {
        var request = method.equals("POST") ? post(url) : get(url);
        MvcResult result = mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertFalse(body.contains("Exception"), "error body must not leak exception details: " + body);
        assertFalse(body.contains("at com."), "error body must not leak stack traces: " + body);
        JsonNode json = objectMapper.readTree(body);
        assertTrue(json.has("error"), "error code missing: " + body);
        assertTrue(json.has("message"), "message missing: " + body);
        assertTrue(json.has("fieldErrors"), "fieldErrors missing: " + body);
        return json;
    }

    private static void assertDecimal(JsonNode node, String expected) {
        assertNotNull(node, "missing numeric node for expected " + expected);
        assertFalse(node.isMissingNode() || node.isNull(), "null numeric node for expected " + expected);
        BigDecimal actual = node.decimalValue();
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                "expected " + expected + " but was " + node.asText());
    }

    private static void assertDecimal(JsonNode parent, String field, String expected) {
        assertDecimal(parent.path(field), expected);
    }

    // ------------------------------------------------------------------ tests

    @Test
    @Order(1)
    void overviewReturnsCuratedTotals() throws Exception {
        JsonNode body = getJson("/api/overview");
        JsonNode totals = body.path("totals");
        assertEquals(7, totals.path("municipalities").asInt());
        assertEquals(5988839L, totals.path("population").asLong());
        assertEquals(505817L, totals.path("companies").asLong());
        assertEquals(11, totals.path("fuelStations").asInt());
        assertEquals(10, totals.path("matchedFuelStations").asInt());
        assertDecimal(totals, "avgDieselPrice", "1.590");
        assertDecimal(totals, "avgPetrol95Price", "1.498");
        assertEquals(1, totals.path("municipalitiesWithWarnings").asInt());

        JsonNode quality = body.path("quality");
        assertEquals(12, quality.path("total").asInt());
        assertEquals(10, quality.path("pass").asInt());
        assertEquals(1, quality.path("warn").asInt());
        assertEquals(1, quality.path("fail").asInt());
        assertEquals(83.3, quality.path("passRate").asDouble(), 0.001);

        JsonNode lastRefresh = body.path("lastRefresh");
        assertEquals("buildMartsJob", lastRefresh.path("jobName").asText());
        assertEquals("WARN", lastRefresh.path("status").asText());
        assertEquals("MANUAL", lastRefresh.path("trigger").asText());
        assertTrue(lastRefresh.path("runId").asLong() > 0);
        assertTrue(lastRefresh.path("durationMs").asLong() >= 0);
        assertFalse(lastRefresh.path("startedAt").asText().isBlank());
        assertTrue(lastRefresh.path("message").asText().contains("10 pass, 1 warn, 1 fail"));

        JsonNode top = body.path("topMunicipalities");
        assertEquals(7, top.size());
        assertEquals("28079", top.get(0).path("municipalityCode").asText());
        assertEquals("Madrid", top.get(0).path("municipalityName").asText());
        assertDecimal(top.get(0), "opportunityScore", "85.00");
        assertEquals("08019", top.get(1).path("municipalityCode").asText());
        assertDecimal(top.get(1), "opportunityScore", "83.33");

        JsonNode highlights = body.path("provinceHighlights");
        assertEquals(5, highlights.size());
        assertEquals("28 Madrid", highlights.get(0).path("province").asText());
        assertDecimal(highlights.get(0), "avgOpportunityScore", "85.00");
        assertEquals("Madrid", highlights.get(0).path("topMunicipality").asText());
        assertEquals("08 Barcelona", highlights.get(1).path("province").asText());
        assertDecimal(highlights.get(1), "avgOpportunityScore", "83.33");

        JsonNode sources = body.path("sources");
        assertEquals(3, sources.size());
        assertEquals("population", sources.get(0).path("key").asText());
        assertEquals(7, sources.get(0).path("rowCount").asLong());
        assertEquals("snapshot", sources.get(0).path("latestMode").asText());
        assertEquals("2026-12-25T10:00:00Z", sources.get(0).path("fetchedAt").asText());
        assertEquals(2026, sources.get(0).path("latestYear").asInt());
        assertEquals("companies", sources.get(1).path("key").asText());
        assertEquals(7, sources.get(1).path("rowCount").asLong());
        assertEquals("fuel", sources.get(2).path("key").asText());
        assertEquals(11, sources.get(2).path("rowCount").asLong());
        assertFalse(body.path("refreshInProgress").asBoolean());
    }

    @Test
    @Order(2)
    void territoriesSupportPaginationSearchFilterAndSort() throws Exception {
        JsonNode all = getJson("/api/territories?page=0&size=25");
        assertEquals(7, all.path("total").asLong());
        assertEquals(0, all.path("page").asInt());
        assertEquals(25, all.path("size").asInt());
        assertEquals(7, all.path("items").size());
        assertEquals("28079", all.path("items").get(0).path("municipalityCode").asText());
        assertDecimal(all.path("items").get(0), "opportunityScore", "85.00");
        // required mart + score component fields
        JsonNode item = all.path("items").get(0);
        for (String field : List.of("municipalityCode", "municipalityName", "province", "provinceCode", "population",
                "companies", "fuelStationCount", "avgDieselPrice", "avgPetrol95Price", "minDieselPrice", "maxDieselPrice",
                "dieselPriceSpread", "stationsPer10kPopulation", "populationScore", "businessScore", "coverageScore",
                "pricingScore", "opportunityScore", "eligible", "dataQualityFlag", "updatedAt")) {
            assertTrue(item.has(field), "territory item missing field " + field);
        }

        JsonNode page0 = getJson("/api/territories?page=0&size=2");
        assertEquals(2, page0.path("items").size());
        assertEquals(7, page0.path("total").asLong());
        assertEquals("28079", page0.path("items").get(0).path("municipalityCode").asText());
        assertEquals("08019", page0.path("items").get(1).path("municipalityCode").asText());
        assertDecimal(page0.path("items").get(1), "opportunityScore", "83.33");

        JsonNode page1 = getJson("/api/territories?page=1&size=2");
        assertEquals("41091", page1.path("items").get(0).path("municipalityCode").asText());
        assertEquals("02003", page1.path("items").get(1).path("municipalityCode").asText());

        JsonNode page3 = getJson("/api/territories?page=3&size=2");
        assertEquals(1, page3.path("items").size());
        assertEquals("44001", page3.path("items").get(0).path("municipalityCode").asText());

        JsonNode beyond = getJson("/api/territories?page=10&size=2");
        assertEquals(0, beyond.path("items").size());
        assertEquals(7, beyond.path("total").asLong());

        // search by name / code, case-insensitive
        JsonNode alb = getJson("/api/territories?search=alb");
        assertEquals(1, alb.path("total").asLong());
        assertEquals("Albacete", alb.path("items").get(0).path("municipalityName").asText());
        JsonNode ab = getJson("/api/territories?search=ab");
        assertEquals(2, ab.path("total").asLong());
        assertEquals("Abengibre", ab.path("items").get(0).path("municipalityName").asText());
        assertEquals("Ababuj", ab.path("items").get(1).path("municipalityName").asText());
        JsonNode byCode = getJson("/api/territories?search=28079");
        assertEquals(1, byCode.path("total").asLong());
        assertEquals("Madrid", byCode.path("items").get(0).path("municipalityName").asText());
        JsonNode none = getJson("/api/territories?search=zzzz");
        assertEquals(0, none.path("total").asLong());
        assertEquals(0, none.path("items").size());

        // province filter accepts full label or code
        JsonNode albaceteProvince = getJson(URI.create("/api/territories?province=02%20Albacete"));
        assertEquals(3, albaceteProvince.path("total").asLong());
        JsonNode teruel = getJson("/api/territories?province=44");
        assertEquals(1, teruel.path("total").asLong());
        assertEquals("Ababuj", teruel.path("items").get(0).path("municipalityName").asText());

        // data-quality flag filter
        JsonNode warningFlagged = getJson("/api/territories?dq=WARN");
        assertEquals(1, warningFlagged.path("total").asLong());
        assertEquals("02009", warningFlagged.path("items").get(0).path("municipalityCode").asText());
        assertEquals(6, getJson("/api/territories?dq=PASS").path("total").asLong());
        assertEquals("invalid_dq", errorJson("GET", "/api/territories?dq=bad", 400).path("error").asText());

        // sorting
        assertEquals("Ababuj", getJson("/api/territories?sort=name&dir=asc").path("items").get(0).path("municipalityName").asText());
        assertEquals("Sevilla", getJson("/api/territories?sort=name&dir=desc").path("items").get(0).path("municipalityName").asText());
        assertEquals("28079", getJson("/api/territories?sort=population&dir=desc").path("items").get(0).path("municipalityCode").asText());
        assertEquals("28079", getJson("/api/territories?sort=companies&dir=desc").path("items").get(0).path("municipalityCode").asText());
        JsonNode byStations = getJson("/api/territories?sort=stations&dir=desc");
        assertEquals("02001", byStations.path("items").get(0).path("municipalityCode").asText());
        assertEquals(3, byStations.path("items").get(0).path("fuelStationCount").asInt());
        assertEquals("08019", byStations.path("items").get(1).path("municipalityCode").asText());
        JsonNode dieselDesc = getJson("/api/territories?sort=diesel&dir=desc");
        assertEquals("28079", dieselDesc.path("items").get(0).path("municipalityCode").asText());
        JsonNode dieselAsc = getJson("/api/territories?sort=diesel&dir=asc");
        assertEquals("02001", dieselAsc.path("items").get(0).path("municipalityCode").asText());
        assertEquals("02003", dieselAsc.path("items").get(1).path("municipalityCode").asText());
        assertEquals("02009", dieselAsc.path("items").get(6).path("municipalityCode").asText());
        assertEquals("44001", getJson("/api/territories?sort=opportunity&dir=asc").path("items").get(0).path("municipalityCode").asText());

        // row with DQ warning / missing diesel price
        JsonNode almansa = getJson("/api/territories?search=almansa").path("items").get(0);
        assertEquals("02009", almansa.path("municipalityCode").asText());
        assertTrue(almansa.path("avgDieselPrice").isNull());
        assertDecimal(almansa, "avgPetrol95Price", "1.480");
        assertDecimal(almansa, "coverageScore", "33.33");
        assertDecimal(almansa, "opportunityScore", "28.33");
        assertEquals("WARN", almansa.path("dataQualityFlag").asText());
        assertTrue(almansa.path("dataQualityNotes").asText().contains("diesel price"));

        // validation errors
        assertEquals("invalid_size", errorJson("GET", "/api/territories?size=101", 400).path("error").asText());
        assertEquals("invalid_size", errorJson("GET", "/api/territories?size=0", 400).path("error").asText());
        assertEquals("invalid_page", errorJson("GET", "/api/territories?page=-1", 400).path("error").asText());
        assertEquals("invalid_sort", errorJson("GET", "/api/territories?sort=bogus", 400).path("error").asText());
        assertEquals("invalid_dir", errorJson("GET", "/api/territories?dir=sideways", 400).path("error").asText());
        assertEquals("invalid_request", errorJson("GET", "/api/territories?page=abc", 400).path("error").asText());
    }

    @Test
    @Order(3)
    void provincesReturnAggregatedMartRows() throws Exception {
        JsonNode provinces = getJson("/api/provinces");
        assertTrue(provinces.isArray());
        assertEquals(5, provinces.size());

        JsonNode madrid = provinces.get(0);
        assertEquals("28 Madrid", madrid.path("province").asText());
        assertEquals("28", madrid.path("provinceCode").asText());
        assertEquals(1, madrid.path("municipalityCount").asInt());
        assertEquals(3400000L, madrid.path("population").asLong());
        assertEquals(260000L, madrid.path("companies").asLong());
        assertEquals(1, madrid.path("fuelStationCount").asInt());
        assertDecimal(madrid, "avgDieselPrice", "1.690");
        assertDecimal(madrid, "avgPetrol95Price", "1.590");
        assertDecimal(madrid, "avgOpportunityScore", "85.00");
        assertEquals("Madrid", madrid.path("topMunicipality").asText());
        assertEquals("28079", madrid.path("topMunicipalityCode").asText());
        assertDecimal(madrid, "topOpportunityScore", "85.00");
        assertFalse(madrid.path("updatedAt").asText().isBlank());

        JsonNode albacete = null;
        for (JsonNode province : provinces) {
            if ("02 Albacete".equals(province.path("province").asText())) {
                albacete = province;
            }
        }
        assertNotNull(albacete);
        assertEquals(3, albacete.path("municipalityCount").asInt());
        assertEquals(198759L, albacete.path("population").asLong());
        assertEquals(13814L, albacete.path("companies").asLong());
        assertEquals(5, albacete.path("fuelStationCount").asInt());
        assertDecimal(albacete, "avgDieselPrice", "1.540");
        assertDecimal(albacete, "avgPetrol95Price", "1.453");
        assertDecimal(albacete, "avgOpportunityScore", "33.33");
        assertEquals("Albacete", albacete.path("topMunicipality").asText());
        assertEquals("02003", albacete.path("topMunicipalityCode").asText());
        assertDecimal(albacete, "topOpportunityScore", "42.50");

        JsonNode teruel = provinces.get(provinces.size() - 1);
        assertEquals("44 Teruel", teruel.path("province").asText());
        assertDecimal(teruel, "avgOpportunityScore", "0.00");
        assertEquals("Ababuj", teruel.path("topMunicipality").asText());
    }

    @Test
    @Order(4)
    void runsListAndDetailExposeStepsAndJournal() throws Exception {
        JsonNode runs = getJson("/api/runs?limit=20").path("items");
        assertEquals(4, runs.size());
        assertEquals("buildMartsJob", runs.get(0).path("jobName").asText());
        assertEquals("WARN", runs.get(0).path("status").asText());
        assertEquals("ingestFuelPricesJob", runs.get(1).path("jobName").asText());
        assertEquals("SUCCESS", runs.get(1).path("status").asText());
        assertEquals("ingestCompaniesJob", runs.get(2).path("jobName").asText());
        assertEquals("WARN", runs.get(2).path("status").asText());
        assertEquals("ingestPopulationJob", runs.get(3).path("jobName").asText());
        assertEquals("WARN", runs.get(3).path("status").asText());

        JsonNode populationRun = runs.get(3);
        assertEquals("MANUAL", populationRun.path("trigger").asText());
        assertEquals(7, populationRun.path("readCount").asLong());
        assertEquals(7, populationRun.path("writeCount").asLong());
        assertEquals(1, populationRun.path("skippedCount").asLong());
        assertTrue(populationRun.path("durationMs").asLong() >= 0);
        assertFalse(populationRun.path("startedAt").asText().isBlank());
        assertFalse(populationRun.path("finishedAt").asText().isBlank());
        assertTrue(populationRun.path("jobExecutionId").asLong() > 0);

        assertEquals(2, getJson("/api/runs?limit=2").path("items").size());
        assertEquals("invalid_limit", errorJson("GET", "/api/runs?limit=0", 400).path("error").asText());
        assertEquals("invalid_limit", errorJson("GET", "/api/runs?limit=101", 400).path("error").asText());

        long buildRunId = runs.get(0).path("id").asLong();
        JsonNode detail = getJson("/api/runs/" + buildRunId);
        assertEquals("buildMartsJob", detail.path("run").path("jobName").asText());
        assertEquals(1, detail.path("steps").size());
        JsonNode step = detail.path("steps").get(0);
        assertEquals("buildMartsStep", step.path("stepName").asText());
        assertEquals("COMPLETED", step.path("status").asText());
        assertEquals(0, step.path("readCount").asLong());
        assertTrue(step.path("durationMs").asLong() >= 0);
        assertTrue(detail.path("logLines").isArray());
        String logText = detail.path("logLines").toString();
        assertTrue(logText.contains("job=buildMartsJob"));
        assertTrue(logText.contains("[step 1] buildMartsStep"));
        assertTrue(logText.contains("Marts rebuilt"));

        assertEquals("run_not_found", errorJson("GET", "/api/runs/999999", 404).path("error").asText());
        assertEquals("invalid_request", errorJson("GET", "/api/runs/abc", 400).path("error").asText());
    }

    @Test
    @Order(5)
    void qualityReturnsLatestChecksAndSummary() throws Exception {
        JsonNode body = getJson("/api/quality");
        assertEquals(12, body.path("summary").path("total").asInt());
        assertEquals(10, body.path("summary").path("pass").asInt());
        assertEquals(1, body.path("summary").path("warn").asInt());
        assertEquals(1, body.path("summary").path("fail").asInt());
        assertEquals(83.3, body.path("summary").path("passRate").asDouble(), 0.001);
        assertEquals("buildMartsJob", body.path("run").path("jobName").asText());
        assertTrue(body.path("runId").asLong() > 0);
        assertFalse(body.path("checkedAt").asText().isBlank());

        JsonNode checks = body.path("checks");
        assertEquals(12, checks.size());
        JsonNode unmatched = null;
        JsonNode coords = null;
        JsonNode years = null;
        JsonNode coverage = null;
        List<String> names = new ArrayList<>();
        for (JsonNode check : checks) {
            names.add(check.path("checkName").asText());
            assertFalse(check.path("dimension").asText().isBlank());
            assertFalse(check.path("threshold").asText().isBlank());
            assertFalse(check.path("detail").asText().isBlank());
            assertFalse(check.path("checkedAt").asText().isBlank());
            assertTrue(check.has("passRate"));
            switch (check.path("checkName").asText()) {
                case "unmatched_fuel_stations" -> unmatched = check;
                case "fuel_coordinates_bounds" -> coords = check;
                case "source_years_aligned" -> years = check;
                case "companies_municipality_coverage" -> coverage = check;
                default -> {
                }
            }
        }
        assertTrue(names.containsAll(List.of("population_rows_present", "companies_rows_present",
                "fuel_station_rows_present", "municipality_code_format", "duplicate_municipality_codes",
                "population_positive", "companies_non_negative", "fuel_price_plausibility",
                "fuel_coordinates_bounds", "unmatched_fuel_stations", "companies_municipality_coverage",
                "source_years_aligned")));
        assertNotNull(unmatched);
        assertEquals("FAIL", unmatched.path("status").asText());
        assertEquals(1, unmatched.path("affectedCount").asLong());
        assertEquals(11, unmatched.path("totalCount").asLong());
        assertDecimal(unmatched, "passRate", "90.91");
        assertNotNull(coords);
        assertEquals("WARN", coords.path("status").asText());
        assertEquals(1, coords.path("affectedCount").asLong());
        assertEquals(11, coords.path("totalCount").asLong());
        assertDecimal(coords, "passRate", "90.91");
        assertNotNull(years);
        assertEquals("PASS", years.path("status").asText());
        assertTrue(years.path("detail").asText().contains("2026"));
        assertTrue(years.path("detail").asText().contains("2025"));
        assertTrue(years.path("detail").asText().contains("1 year apart"));
        assertNotNull(coverage);
        assertEquals("PASS", coverage.path("status").asText());
        assertDecimal(coverage, "passRate", "100.00");
    }

    @Test
    @Order(6)
    void sourcesExposeModeAttributionAndLatestSnapshots() throws Exception {
        JsonNode body = getJson("/api/sources");
        assertEquals("snapshot", body.path("mode").asText());
        assertEquals("2026-12-25T10:00:00Z", body.path("snapshotGeneratedAt").asText());
        assertFalse(body.path("snapshotNote").asText().isBlank());
        JsonNode sources = body.path("sources");
        assertEquals(3, sources.size());

        JsonNode population = sources.get(0);
        assertEquals("population", population.path("key").asText());
        assertEquals("population.csv.gz", population.path("snapshotFile").asText());
        assertTrue(population.path("license").asText().contains("CC BY 4.0"));
        assertTrue(population.path("attribution").asText().contains("Instituto Nacional de Estadística"));
        assertTrue(population.path("sourceUrl").asText().contains("ine.es"));
        assertTrue(population.path("liveUrl").asText().contains("ine.es"));
        assertEquals(2026, population.path("manifestYear").asInt());
        assertEquals(7, population.path("manifestRowCount").asLong());
        assertEquals(900, population.path("manifestRawRowCount").asLong());
        assertEquals(8, population.path("manifestCandidateRowCount").asLong());
        assertEquals("2026-12-25T10:00:00Z", population.path("manifestFetchedAt").asText());
        JsonNode popSnapshot = population.path("latestSnapshot");
        assertEquals("snapshot", popSnapshot.path("mode").asText());
        assertEquals(7, popSnapshot.path("rowCount").asLong());
        assertEquals(1, popSnapshot.path("skippedCount").asLong());
        assertEquals("WARN", popSnapshot.path("status").asText());
        assertEquals("2026-12-25T10:00:00Z", popSnapshot.path("fetchedAt").asText());
        assertTrue(popSnapshot.path("id").asLong() > 0);

        JsonNode companies = sources.get(1);
        assertEquals("companies", companies.path("key").asText());
        assertEquals(7, companies.path("latestSnapshot").path("rowCount").asLong());
        assertEquals(2025, companies.path("manifestYear").asInt());

        JsonNode fuel = sources.get(2);
        assertEquals("fuel", fuel.path("key").asText());
        assertTrue(fuel.path("license").asText().contains("reuse"));
        assertTrue(fuel.path("attribution").asText().contains("MITECO"));
        assertEquals(11, fuel.path("latestSnapshot").path("rowCount").asLong());
        assertEquals(0, fuel.path("latestSnapshot").path("skippedCount").asLong());
        assertEquals("SUCCESS", fuel.path("latestSnapshot").path("status").asText());
    }

    @Test
    @Order(7)
    void unknownEndpointsReturnConsistentJsonErrors() throws Exception {
        JsonNode notFound = errorJson("GET", "/api/does-not-exist", 404);
        assertEquals("not_found", notFound.path("error").asText());
        assertFalse(notFound.path("message").asText().isBlank());
        assertTrue(notFound.path("fieldErrors").isObject());

        JsonNode methodNotAllowed = errorJson("POST", "/api/overview", 405);
        assertEquals("method_not_allowed", methodNotAllowed.path("error").asText());
        assertEquals(MediaType.APPLICATION_JSON_VALUE, errorJsonContentType("GET", "/api/does-not-exist"));
    }

    private String errorJsonContentType(String method, String url) throws Exception {
        var request = method.equals("POST") ? post(url) : get(url);
        MvcResult result = mockMvc.perform(request).andExpect(status().is(404)).andReturn();
        return result.getResponse().getContentType();
    }

    @Test
    @Order(8)
    void refreshEndpointAcceptsOnceRejectsConcurrentAndRerunsIdempotently() throws Exception {
        MvcResult first = mockMvc.perform(post("/api/pipeline/refresh"))
                .andExpect(status().isAccepted())
                .andReturn();
        JsonNode accepted = objectMapper.readTree(first.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertTrue(accepted.path("accepted").asBoolean());
        assertEquals("MANUAL", accepted.path("trigger").asText());

        MvcResult second = mockMvc.perform(post("/api/pipeline/refresh"))
                .andExpect(status().isConflict())
                .andReturn();
        JsonNode conflict = objectMapper.readTree(second.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals("refresh_in_progress", conflict.path("error").asText());
        assertTrue(conflict.path("fieldErrors").isObject());

        // wait for the async refresh to finish
        long deadline = System.currentTimeMillis() + 30_000;
        JsonNode runs = null;
        boolean finished = false;
        while (System.currentTimeMillis() < deadline) {
            JsonNode overview = getJson("/api/overview");
            runs = getJson("/api/runs?limit=20").path("items");
            if (!overview.path("refreshInProgress").asBoolean()
                    && runs.size() == 8
                    && !"RUNNING".equals(runs.get(0).path("status").asText())) {
                finished = true;
                break;
            }
            Thread.sleep(150);
        }
        assertTrue(finished, "refresh should finish within 30s");
        assertNotNull(runs);
        assertEquals("buildMartsJob", runs.get(0).path("jobName").asText());
        assertEquals("MANUAL", runs.get(0).path("trigger").asText());
        assertEquals("WARN", runs.get(0).path("status").asText());
        assertTrue(runs.get(0).path("id").asLong() > 4);
        assertTrue(runs.get(0).path("message").asText().contains("10 pass, 1 warn, 1 fail"));

        // idempotent: totals unchanged, no duplicate snapshots or mart rows
        JsonNode overview = getJson("/api/overview");
        assertEquals(7, overview.path("totals").path("municipalities").asInt());
        assertEquals(5988839L, overview.path("totals").path("population").asLong());
        assertEquals(11, overview.path("totals").path("fuelStations").asInt());
        assertEquals(10, overview.path("totals").path("matchedFuelStations").asInt());
        assertEquals(12, overview.path("quality").path("total").asInt());
        assertFalse(overview.path("refreshInProgress").asBoolean());
        assertEquals(3L, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM source_snapshots", Long.class));
        assertEquals(7L, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM mart_territory_profile", Long.class));
        assertEquals(5L, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM mart_province_summary", Long.class));
        assertEquals(8L, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM pipeline_runs", Long.class));
        assertEquals(List.of("buildMartsJob"), jdbcTemplate.queryForList(
                "SELECT job_name FROM pipeline_runs ORDER BY started_at DESC, id DESC LIMIT 1", String.class));
    }
}
