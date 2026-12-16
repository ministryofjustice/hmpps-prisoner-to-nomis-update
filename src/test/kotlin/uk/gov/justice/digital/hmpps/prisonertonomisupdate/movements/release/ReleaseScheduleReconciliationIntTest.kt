package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus.NOT_FOUND
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleDpsApiExtension.Companion.releaseScheduleDpsApiServer
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleNomisApiMockServer.Companion.offenderReleaseResponse

class ReleaseScheduleReconciliationIntTest(
  @Autowired private val nomisApi: ReleaseScheduleNomisApiMockServer,
  @Autowired private val mappingApi: ReleaseScheduleMappingApiMockServer,
) : IntegrationTestBase() {

  private val dpsApi = releaseScheduleDpsApiServer

  @Nested
  inner class ReconciliationEndpoint {

    @Nested
    inner class HappyPath {
      @BeforeEach
      fun setUp() {
        nomisApi.stubGetOffenderRelease(offenderNo = "A0001TZ", response = offenderReleaseResponse(offenderNo = "A0001TZ"))
        dpsApi.stubReconciliation(personIdentifier = "A0001TZ")
        mappingApi.stubGetReleaseDetailsMappings()
      }

      @Test
      fun `should return no mismatches`() {
        webTestClient.get().uri("/external-movements/release-schedules/A0001TZ/reconciliation")
          .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
          .exchange()
          .expectStatus().isOk
          .expectBody().json("[]")
      }
    }

    @Nested
    inner class Validation {
      @Test
      fun `should return error for unknown offender`() {
        nomisApi.stubGetOffenderRelease(offenderNo = "UNKNOWN", status = NOT_FOUND)
        dpsApi.stubReconciliation(personIdentifier = "UNKNOWN")

        webTestClient.get().uri("/external-movements/release-schedules/UNKNOWN/reconciliation")
          .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
          .exchange()
          .expectStatus().is5xxServerError
      }
    }

    @Nested
    inner class Security {
      @Test
      fun `access forbidden when no role`() {
        webTestClient.get().uri("/external-movements/release-schedules/A0001TZ/reconciliation")
          .headers(setAuthorisation(roles = listOf()))
          .exchange()
          .expectStatus().isForbidden
      }

      @Test
      fun `access forbidden with wrong role`() {
        webTestClient.get().uri("/external-movements/release-schedules/A0001TZ/reconciliation")
          .headers(setAuthorisation(roles = listOf("ROLE_BANANAS")))
          .exchange()
          .expectStatus().isForbidden
      }

      @Test
      fun `access unauthorised with no auth token`() {
        webTestClient.get().uri("/external-movements/release-schedules/A0001TZ/reconciliation")
          .exchange()
          .expectStatus().isUnauthorized
      }
    }
  }
}
