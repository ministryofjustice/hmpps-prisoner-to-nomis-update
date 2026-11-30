package uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates

import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase

class CalculateReleaseDatesReconciliationResourceIntTest : IntegrationTestBase() {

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
  }
}
