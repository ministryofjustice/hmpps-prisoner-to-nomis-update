package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus.NOT_FOUND
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleDpsApiExtension.Companion.releaseScheduleDpsApiServer
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleDpsApiMockServer.Companion.reconciliationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleDpsApiMockServer.Companion.syncRelease
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleNomisApiMockServer.Companion.bookingReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleNomisApiMockServer.Companion.historyResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleNomisApiMockServer.Companion.offenderReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.BookingReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.SyncRelease
import java.util.UUID

class ReleaseScheduleReconciliationIntTest(
  @Autowired private val nomisApi: ReleaseScheduleNomisApiMockServer,
  @Autowired private val mappingApi: ReleaseScheduleMappingApiMockServer,
  @Autowired private val reconciliationService: ReleaseScheduleReconciliationService,
) : IntegrationTestBase() {

  private val dpsApi = releaseScheduleDpsApiServer

  @Nested
  inner class AdditionalEntities {
    private val offenderNo = "A0001TZ"

    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
      mappingApi.stubGetReleaseDetailsMappings()
    }

    private fun stub(nomis: List<BookingReleaseResponse>, vararg dps: SyncRelease) {
      nomisApi.stubGetOffenderRelease(offenderNo, offenderReleaseResponse(offenderNo, nomis))
      dpsApi.stubReconciliation(offenderNo, reconciliationResponse(*dps))
    }

    @Test
    fun `should report no mismatches when releases and history match`() = runTest {
      stub(
        listOf(bookingReleaseResponse(1L, history = listOf(historyResponse(1, 1L), historyResponse(2, 1L))), bookingReleaseResponse(2L, history = listOf())),
        syncRelease(1L, 0),
        syncRelease(1L, 1),
        syncRelease(1L, 2),
        syncRelease(2L, 0),
      )

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
      verify(telemetryClient, never()).trackEvent(eq("release-schedule-reconciliation-mismatch"), any(), isNull())
    }

    @Test
    fun `should report a booking with no release details as matching when DPS has none`() = runTest {
      stub(listOf(bookingReleaseResponse(1L, releaseDetails = null, history = listOf(historyResponse(1, 1L)))), syncRelease(1L, 1))

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
    }

    @Test
    fun `should report current release only in NOMIS`() = runTest {
      stub(listOf(bookingReleaseResponse(1L, history = listOf()), bookingReleaseResponse(2L, history = listOf())), syncRelease(1L, 0))

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("CURRENT_RELEASE")
        assertThat(nomisCount).isEqualTo(2)
        assertThat(dpsCount).isEqualTo(1)
        assertThat(unexpectedNomisIds).isEqualTo("[2_0]")
        assertThat(unexpectedDpsIds).isEqualTo("[]")
      }
      verify(telemetryClient).trackEvent(
        eq("release-schedule-reconciliation-mismatch"),
        check { assertThat(it).containsEntry("type", "CURRENT_RELEASE").containsEntry("unexpected-nomis-ids", "[2_0]") },
        isNull(),
      )
    }

    @Test
    fun `should report current release only in DPS`() = runTest {
      val dpsId = UUID.randomUUID()
      stub(listOf(bookingReleaseResponse(1L, history = listOf())), syncRelease(1L, 0), syncRelease(2L, 0, dpsId))

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("CURRENT_RELEASE")
        assertThat(unexpectedNomisIds).isEqualTo("[]")
        assertThat(unexpectedDpsIds).isEqualTo("[2_0]")
      }
    }

    @Test
    fun `should report DPS release with no booking`() = runTest {
      val dpsId = UUID.randomUUID()
      stub(listOf(bookingReleaseResponse(1L, history = listOf())), syncRelease(1L, 0), syncRelease(null, null, dpsId))

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("CURRENT_RELEASE")
        assertThat(dpsCount).isEqualTo(2)
        assertThat(unexpectedDpsIds).isEqualTo("[$dpsId]")
      }
    }

    @Test
    fun `should report history only in NOMIS`() = runTest {
      stub(listOf(bookingReleaseResponse(1L, history = listOf(historyResponse(1, 1L), historyResponse(2, 1L)))), syncRelease(1L, 0), syncRelease(1L, 1))

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("RELEASE_HISTORY")
        assertThat(nomisCount).isEqualTo(2)
        assertThat(dpsCount).isEqualTo(1)
        assertThat(unexpectedNomisIds).isEqualTo("[1_2]")
      }
    }

    @Test
    fun `should report history only in DPS`() = runTest {
      stub(listOf(bookingReleaseResponse(1L, history = listOf())), syncRelease(1L, 0), syncRelease(1L, 1))

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("RELEASE_HISTORY")
        assertThat(unexpectedDpsIds).isEqualTo("[1_1]")
      }
    }

    @Test
    fun `should report a different release on each side even when the counts match`() = runTest {
      stub(listOf(bookingReleaseResponse(1L, history = listOf())), syncRelease(2L, 0))

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(nomisCount).isEqualTo(dpsCount)
        assertThat(unexpectedNomisIds).isEqualTo("[1_0]")
        assertThat(unexpectedDpsIds).isEqualTo("[2_0]")
      }
    }
  }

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
