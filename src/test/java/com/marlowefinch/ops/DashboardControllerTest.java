package com.marlowefinch.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** The JSON API through MockMvc, plus one real HTTP call to observe the rendered 400 error body. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class DashboardControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestRestTemplate http;

    @Test
    void healthReportsUpAndTheFixedToday() throws Exception {
        mvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.today").value("2026-09-21"));
    }

    @Test
    void kpisDefaultToTheLast30DaysEndingToday() throws Exception {
        mvc.perform(get("/api/kpis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-08-22"))
                .andExpect(jsonPath("$.to").value("2026-09-21"))
                .andExpect(jsonPath("$.onTimeRate").value(0.937))
                .andExpect(jsonPath("$.openTickets").value(114))
                .andExpect(jsonPath("$.revenue").value(360095.5))
                .andExpect(jsonPath("$.orders").value(624));
    }

    @Test
    void kpisAcceptAnExplicitRange() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "2026-07-01").param("to", "2026-07-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-07-01"))
                .andExpect(jsonPath("$.to").value("2026-07-31"))
                .andExpect(jsonPath("$.orders").value(679))
                .andExpect(jsonPath("$.revenue").value(480209.5));
    }

    @Test
    void onTimeReturnsOneRowPerCarrier() throws Exception {
        mvc.perform(get("/api/deliveries/on-time"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[1].carrier").value("Kessler Logistics"))
                .andExpect(jsonPath("$[1].delivered").value(265))
                .andExpect(jsonPath("$[1].onTime").value(238))
                .andExpect(jsonPath("$[1].rate").value(0.8981));
    }

    @Test
    void lateReturnsOrderCarrierDatesAndDaysLateAndRespectsTheLimit() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("from", "2026-09-14").param("to", "2026-09-21").param("limit", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].orderRef").isString())
                .andExpect(jsonPath("$[0].carrier").isString())
                .andExpect(jsonPath("$[0].promisedDate").isString())
                .andExpect(jsonPath("$[0].deliveredDate").isString())
                .andExpect(jsonPath("$[0].daysLate").isNumber());
    }

    /** Was lateWithFromAfterToReturnsAnEmptyList: a backwards range used to look like a quiet week (TODO-232). */
    @Test
    void lateWithFromAfterToIsRejectedWith400() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("from", "2026-09-21").param("to", "2026-09-01"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.errors", contains("from must be on or before to")));
    }

    @Test
    void ticketsByCategoryReturnsOpenAndTotalPerCategory() throws Exception {
        mvc.perform(get("/api/tickets/by-category"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].category").value("Delivery delay"))
                .andExpect(jsonPath("$[0].open").value(41))
                .andExpect(jsonPath("$[0].total").value(90));
    }

    @Test
    void vendorsIncludeDaysUntilContractEndAndTheNoticeWindowFlag() throws Exception {
        mvc.perform(get("/api/vendors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(8)))
                .andExpect(jsonPath("$[0].name").value("Volta Parts GmbH"))
                .andExpect(jsonPath("$[0].contractEnd").value("2026-10-15"))
                .andExpect(jsonPath("$[0].noticeDays").value(30))
                .andExpect(jsonPath("$[0].daysUntilContractEnd").value(24))
                .andExpect(jsonPath("$[0].inNoticeWindow").value(true))
                .andExpect(jsonPath("$[7].inNoticeWindow").value(false));
    }

    /**
     * Was malformedFromCurrentlyProducesA5xx: before TODO-232 a malformed date was parsed
     * straight into an exception and the client got a 500. Now it is a 400 with an errors
     * list. A real HTTP call is kept so the response is checked exactly as a client (curl,
     * the wall-screen script) sees it, including the rendered JSON body.
     */
    @Test
    void malformedFromProducesA400WithAnErrorsList() {
        ResponseEntity<String> response = http.getForEntity("/api/kpis?from=next-tuesday", String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        assertThat(response.getBody()).isEqualTo("{\"errors\":[\"from must be an ISO date (YYYY-MM-DD)\"]}");
    }

    // ---- TODO-232: query parameter validation ----------------------------------------

    private static final String FROM_NOT_ISO = "from must be an ISO date (YYYY-MM-DD)";
    private static final String TO_NOT_ISO = "to must be an ISO date (YYYY-MM-DD)";
    private static final String FROM_AFTER_TO = "from must be on or before to";
    private static final String SPAN_TOO_LONG = "range must span at most 366 days";
    private static final String BAD_LIMIT = "limit must be an integer between 1 and 500";

    /** AC-1: anything that is not a strict YYYY-MM-DD date is rejected. */
    @ParameterizedTest
    @ValueSource(strings = {"next-tuesday", "2026-9-01", "21/09/2026", "2026-09-01T00:00", "20260901", " 2026-09-01"})
    void malformedFromIsRejected(String from) throws Exception {
        mvc.perform(get("/api/kpis").param("from", from).param("to", "2026-09-21"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(FROM_NOT_ISO)));
    }

    /** AC-1: the same rule for to. */
    @Test
    void malformedToIsRejected() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "2026-09-01").param("to", "yesterday"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(TO_NOT_ISO)));
    }

    /** AC-1: well-formed but impossible calendar dates are rejected, not silently clamped. */
    @Test
    void impossibleDateIsRejected() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "2026-02-30").param("to", "2026-03-15"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(FROM_NOT_ISO)));
        mvc.perform(get("/api/kpis").param("from", "2026-02-01").param("to", "2026-02-29"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(TO_NOT_ISO)));
    }

    /** AC-2: from after to is a 400, not an empty result. */
    @Test
    void fromAfterToIsRejected() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "2026-09-21").param("to", "2026-09-20"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(FROM_AFTER_TO)));
    }

    /** AC-2: from equal to to is a valid one-day range. */
    @Test
    void singleDayRangeIsAccepted() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "2026-09-21").param("to", "2026-09-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-09-21"))
                .andExpect(jsonPath("$.to").value("2026-09-21"));
    }

    /** AC-2: 2025-09-20..2026-09-21 is 367 days inclusive. */
    @Test
    void a367DayRangeIsRejected() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "2025-09-20").param("to", "2026-09-21"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(SPAN_TOO_LONG)));
    }

    /** AC-2: 2025-09-21..2026-09-21 is exactly 366 days inclusive, the maximum. */
    @Test
    void a366DayRangeIsAccepted() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "2025-09-21").param("to", "2026-09-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2025-09-21"))
                .andExpect(jsonPath("$.to").value("2026-09-21"));
    }

    /** AC-2: blank parameters fall back to the defaults (last 30 days ending today), like missing ones. */
    @Test
    void blankFromAndToFallBackToTheDefaults() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "").param("to", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-08-22"))
                .andExpect(jsonPath("$.to").value("2026-09-21"));
    }

    /** AC-2: a missing to defaults to today, a given from is kept. */
    @Test
    void missingToDefaultsToTodayWhenFromIsGiven() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "2026-09-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-09-01"))
                .andExpect(jsonPath("$.to").value("2026-09-21"));
    }

    /** AC-3: limit below the minimum. */
    @Test
    void limitZeroIsRejected() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(BAD_LIMIT)));
    }

    /** AC-3: negative limits used to reach the SQL LIMIT. */
    @Test
    void negativeLimitIsRejected() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(BAD_LIMIT)));
    }

    /** AC-3: limit above the maximum. */
    @Test
    void limit501IsRejected() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", "501"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(BAD_LIMIT)));
    }

    /** AC-3: non-integers get the same errors body, not Spring's default type-mismatch response. */
    @ParameterizedTest
    @ValueSource(strings = {"abc", "2.5", "99999999999"})
    void nonIntegerLimitIsRejected(String limit) throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", limit))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.errors", contains(BAD_LIMIT)));
    }

    /** AC-3: the maximum is accepted. */
    @Test
    void limit500IsAccepted() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    /** AC-3: the minimum is accepted and respected. */
    @Test
    void limit1IsAcceptedAndRespected() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    /** AC-3: without a limit the default of 20 still applies (the last 30 days have more than 20 late deliveries). */
    @Test
    void missingLimitDefaultsTo20() throws Exception {
        mvc.perform(get("/api/deliveries/late"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(20)));
    }

    /** AC-4: several problems in one request produce several entries, in the order from, to, limit. */
    @Test
    void severalErrorsAreAllReported() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("from", "next-tuesday").param("to", "2026-02-30").param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(FROM_NOT_ISO, TO_NOT_ISO, BAD_LIMIT)));
    }

    /** AC-4: a range problem and a limit problem are reported together, range first. */
    @Test
    void rangeAndLimitErrorsAreReportedTogether() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("from", "2026-09-21").param("to", "2026-09-01").param("limit", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(FROM_AFTER_TO, BAD_LIMIT)));
    }

    /** AC-4/AC-5: a fully valid request on the late endpoint still works. */
    @Test
    void validRequestStillReturns200() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("from", "2026-08-22").param("to", "2026-09-21").param("limit", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(5)));
    }

    /** AC-4: a malformed date is a 400 on every endpoint that takes a date range. */
    @ParameterizedTest
    @ValueSource(strings = {"/api/kpis", "/api/deliveries/on-time", "/api/deliveries/late", "/api/tickets/by-category"})
    void malformedFromIsA400OnEveryEndpoint(String endpoint) throws Exception {
        mvc.perform(get(endpoint).param("from", "next-tuesday"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.errors", contains(FROM_NOT_ISO)));
    }

    /** AC-4: from after to is a 400 on every endpoint that takes a date range. */
    @ParameterizedTest
    @ValueSource(strings = {"/api/kpis", "/api/deliveries/on-time", "/api/deliveries/late", "/api/tickets/by-category"})
    void fromAfterToIsA400OnEveryEndpoint(String endpoint) throws Exception {
        mvc.perform(get(endpoint).param("from", "2026-09-21").param("to", "2026-09-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(FROM_AFTER_TO)));
    }

    /** AC-4: an over-long range is a 400 on every endpoint that takes a date range. */
    @ParameterizedTest
    @ValueSource(strings = {"/api/kpis", "/api/deliveries/on-time", "/api/deliveries/late", "/api/tickets/by-category"})
    void a367DayRangeIsA400OnEveryEndpoint(String endpoint) throws Exception {
        mvc.perform(get(endpoint).param("from", "2025-09-20").param("to", "2026-09-21"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(SPAN_TOO_LONG)));
    }

    /** AC-4: a valid explicit range is still a 200 on every endpoint. */
    @ParameterizedTest
    @ValueSource(strings = {"/api/kpis", "/api/deliveries/on-time", "/api/deliveries/late", "/api/tickets/by-category"})
    void validRangeIsA200OnEveryEndpoint(String endpoint) throws Exception {
        mvc.perform(get(endpoint).param("from", "2026-08-22").param("to", "2026-09-21"))
                .andExpect(status().isOk());
    }
}
