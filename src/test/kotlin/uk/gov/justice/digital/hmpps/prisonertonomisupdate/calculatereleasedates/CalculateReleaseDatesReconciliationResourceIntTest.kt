package uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesDpsApiExtension.Companion.calculateReleaseDatesDpsApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesDpsApiExtension.Companion.legacySentenceCalculationDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase
import java.time.LocalDate

class CalculateReleaseDatesReconciliationResourceIntTest(
  @Autowired private val nomisApi: CalculateReleaseDatesNomisApiMockServer,
) : IntegrationTestBase() {

  @DisplayName("GET /calculate-release-dates/{offenderNo}/reconciliation")
  @Nested
  inner class GetPrisonerReconciliation {
    private val offenderNo = "A1234KT"
    private val url = "/calculate-release-dates/$offenderNo/reconciliation"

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
      @BeforeEach
      fun setUp() {
        nomisApi.stubGetOffenderSentenceCalculations(offenderNo)
        calculateReleaseDatesDpsApi.stubGetLegacySentenceCalculations(offenderNo)
      }

      @Test
      fun `will return no mismatches`() {
        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
          .exchange()
          .expectStatus().isOk
          .expectBody()
          .jsonPath("$").isArray
          .jsonPath("$.length()").isEqualTo(0)
      }
    }

    @Nested
    inner class Mismatch {
      @BeforeEach
      fun setUp() {
        nomisApi.stubGetOffenderSentenceCalculations(offenderNo)
        calculateReleaseDatesDpsApi.stubGetLegacySentenceCalculations(
          offenderNo,
          listOf(legacySentenceCalculationDto(offenderNo).copy(crdCalculatedDate = LocalDate.parse("2026-10-01"))),
        )
      }

      @Test
      fun `will return the mismatch`() {
        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
          .exchange()
          .expectStatus().isOk
          .expectBody()
          .jsonPath("$.length()").isEqualTo(1)
          .jsonPath("$[0].offenderNo").isEqualTo(offenderNo)
          .jsonPath("$[0].nomisCalculationId").isEqualTo(12345)
          .jsonPath("$[0].reason").isEqualTo("calculation-different")
          .jsonPath("$[0].differences[0]").isEqualTo("crdCalculatedDate")
          .jsonPath("$[0].nomis.crdCalculatedDate").isEqualTo("2026-09-01")
          .jsonPath("$[0].dps.crdCalculatedDate").isEqualTo("2026-10-01")
      }

      @Test
      fun `will not track mismatch telemetry`() {
        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
          .exchange()
          .expectStatus().isOk

        verify(telemetryClient, never()).trackEvent(eq("calculate-release-dates-reconciliation-mismatch"), any(), anyOrNull())
      }
    }
  }
}
