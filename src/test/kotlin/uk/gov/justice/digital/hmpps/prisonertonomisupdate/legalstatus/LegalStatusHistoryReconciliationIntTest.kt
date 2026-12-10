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
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.generateOffenderNo

class LegalStatusHistoryReconciliationIntTest(
  @Autowired private val reconciliationService: LegalStatusHistoryReconciliationService,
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
      reconciliationService.generateReport()

      verify(telemetryClient).trackEvent(
        eq("legal-status-history-reconciliation-requested"),
        check {
          assertThat(it["TYPE"]).isEqualTo("ALL_PRISONERS")
        },
        isNull(),
      )

      awaitReportFinished()
    }

    @Test
    fun `will output report`() = runTest {
      reconciliationService.generateReport()
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("legal-status-history-reconciliation-report"),
        check {
          assertThat(it).containsEntry("prisoners-count", "1")
          assertThat(it).containsEntry("mismatch-count", "0")
        },
        isNull(),
      )
    }
  }

  @DisplayName("GET /legal-status/{offenderNo}/history/reconciliation")
  @Nested
  inner class SinglePrisonerReconciliation {
    private val url = "/legal-status/A1234BC/history/reconciliation"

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
    await untilAsserted { verify(telemetryClient).trackEvent(eq("legal-status-history-reconciliation-report"), any(), isNull()) }
  }
}
