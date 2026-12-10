package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection.ACTIVE_PRISONERS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection.ALL_PRISONERS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.BookingIdsWithLast
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PrisonerIds
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.generateOffenderNo

class LegalStatusReconciliationIntTest(
  @Autowired private val reconciliationService: LegalStatusReconciliationService,
) : IntegrationTestBase() {

  private val nomisPrisonerApi = NomisApiExtension.nomisApi

  @DisplayName("Generate reconciliation report - all prisoners")
  @Nested
  inner class GenerateReconciliationReportBatchAllPrisoners {
    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
      nomisPrisonerApi.stubGetAllPrisoners(
        offenderId = 0,
        pageSize = 100,
        prisoners = listOf(generateOffenderNo(sequence = 1)),
      )
    }

    @Test
    fun `will output report requested telemetry`() = runTest {
      reconciliationService.generateReport(ALL_PRISONERS)

      verify(telemetryClient).trackEvent(
        eq("legal-status-reconciliation-requested"),
        check {
          assertThat(it["TYPE"]).isEqualTo("ALL_PRISONERS")
        },
        isNull(),
      )

      awaitReportFinished()
    }

    @Test
    fun `will output report`() = runTest {
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("legal-status-reconciliation-report"),
        check {
          assertThat(it).containsEntry("prisoners-count", "1")
          assertThat(it).containsEntry("mismatch-count", "0")
        },
        isNull(),
      )
    }
  }

  @DisplayName("Generate reconciliation report - active prisoners")
  @Nested
  inner class GenerateReconciliationReportBatchActivePrisoners {
    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
      nomisPrisonerApi.stubGetAllLatestBookings(
        bookingId = 0,
        response = BookingIdsWithLast(
          lastBookingId = 12345,
          prisonerIds = listOf(PrisonerIds(12345L, generateOffenderNo(sequence = 1))),
        ),
      )
    }

    @Test
    fun `will output report requested telemetry`() = runTest {
      reconciliationService.generateReport(ACTIVE_PRISONERS)

      verify(telemetryClient).trackEvent(
        eq("legal-status-reconciliation-requested"),
        check {
          assertThat(it["TYPE"]).isEqualTo("ACTIVE_PRISONERS")
        },
        isNull(),
      )

      awaitReportFinished()
    }

    @Test
    fun `will output report`() = runTest {
      reconciliationService.generateReport(ACTIVE_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("legal-status-reconciliation-report"),
        check {
          assertThat(it).containsEntry("prisoners-count", "1")
          assertThat(it).containsEntry("mismatch-count", "0")
        },
        isNull(),
      )
    }
  }

  @DisplayName("GET /legal-status/{offenderNo}/reconciliation")
  @Nested
  inner class SinglePrisonerReconciliation {
    private val url = "/legal-status/A1234BC/reconciliation"

    @Nested
    inner class Security {
      @Test
      fun `access unauthorised with no auth token`() {
        webTestClient.get().uri(url)
          .exchange()
          .expectStatus().isUnauthorized
      }

      @Test
      fun `access forbidden when no role`() {
        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf()))
          .exchange()
          .expectStatus().isForbidden
      }

      @Test
      fun `access forbidden with wrong role`() {
        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf("ROLE_BANANAS")))
          .exchange()
          .expectStatus().isForbidden
      }
    }

    @Nested
    inner class HappyPath {
      @Test
      fun `will return no mismatches`() {
        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
          .exchange()
          .expectStatus().isOk
          .expectBody()
          .jsonPath("$.length()").isEqualTo(0)
      }
    }
  }

  private fun awaitReportFinished() {
    await untilAsserted { verify(telemetryClient).trackEvent(eq("legal-status-reconciliation-report"), any(), isNull()) }
  }
}
