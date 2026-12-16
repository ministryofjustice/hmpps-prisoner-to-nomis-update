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
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsBookingMappingDto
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
    private val currentId1 = UUID.randomUUID()
    private val currentId2 = UUID.randomUUID()
    private val historyId1 = UUID.randomUUID()
    private val historyId2 = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
    }

    private fun stub(nomis: List<BookingReleaseResponse>, dps: List<SyncRelease>, mappings: List<ReleaseDetailsBookingMappingDto>) {
      nomisApi.stubGetOffenderRelease(offenderNo, offenderReleaseResponse(offenderNo, nomis))
      dpsApi.stubReconciliation(offenderNo, reconciliationResponse(*dps.toTypedArray()))
      mappingApi.stubGetReleaseDetailsMappings(response = mappings)
    }

    @Test
    fun `should report no mismatches when releases and history match`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf(historyResponse(1, 1L), historyResponse(2, 1L))), bookingReleaseResponse(2L, history = listOf())),
        dps = listOf(syncRelease(1L, 0, currentId1), syncRelease(1L, 1, historyId1), syncRelease(1L, 2, historyId2), syncRelease(2L, 0, currentId2)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1), ReleaseDetailsBookingMappingDto(2L, currentId2)),
      )

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
      verify(telemetryClient, never()).trackEvent(eq("release-schedule-reconciliation-mismatch"), any(), isNull())
    }

    @Test
    fun `should match a booking with history but no current release`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, releaseDetails = null, history = listOf(historyResponse(1, 1L)))),
        dps = listOf(syncRelease(1L, 1, historyId1)),
        mappings = listOf(),
      )

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
    }

    @Test
    fun `should not rely on the legacy columns for a current release created in DPS`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf())),
        dps = listOf(syncRelease(null, null, currentId1)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
    }

    @Test
    fun `should report current release only in NOMIS`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf()), bookingReleaseResponse(2L, history = listOf())),
        dps = listOf(syncRelease(1L, 0, currentId1)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("CURRENT_RELEASE")
        assertThat(nomisCount).isEqualTo(2)
        assertThat(dpsCount).isEqualTo(1)
        assertThat(unexpectedNomisIds).isEqualTo("[2]")
        assertThat(unexpectedDpsIds).isEqualTo("[]")
      }
      verify(telemetryClient).trackEvent(
        eq("release-schedule-reconciliation-mismatch"),
        check { assertThat(it).containsEntry("type", "CURRENT_RELEASE").containsEntry("unexpected-nomis-ids", "[2]") },
        isNull(),
      )
    }

    @Test
    fun `should report current release only in DPS`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf())),
        dps = listOf(syncRelease(1L, 0, currentId1), syncRelease(null, null, currentId2)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("CURRENT_RELEASE")
        assertThat(nomisCount).isEqualTo(1)
        assertThat(dpsCount).isEqualTo(2)
        assertThat(unexpectedNomisIds).isEqualTo("[]")
        assertThat(unexpectedDpsIds).isEqualTo("[$currentId2]")
      }
    }

    @Test
    fun `should report different current releases on each side even when the counts match`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf())),
        dps = listOf(syncRelease(null, null, currentId2)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(nomisCount).isEqualTo(dpsCount)
        assertThat(unexpectedNomisIds).isEqualTo("[1]")
        assertThat(unexpectedDpsIds).isEqualTo("[$currentId2]")
      }
    }

    @Test
    fun `should report history only in NOMIS`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf(historyResponse(1, 1L), historyResponse(2, 1L)))),
        dps = listOf(syncRelease(1L, 0, currentId1), syncRelease(1L, 1, historyId1)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("RELEASE_HISTORY")
        assertThat(nomisCount).isEqualTo(2)
        assertThat(dpsCount).isEqualTo(1)
        assertThat(unexpectedNomisIds).isEqualTo("[1_2]")
        assertThat(unexpectedDpsIds).isEqualTo("[]")
      }
    }

    @Test
    fun `should report history only in DPS`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf())),
        dps = listOf(syncRelease(1L, 0, currentId1), syncRelease(1L, 1, historyId1)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("RELEASE_HISTORY")
        assertThat(unexpectedNomisIds).isEqualTo("[]")
        assertThat(unexpectedDpsIds).isEqualTo("[$historyId1]")
      }
    }

    @Test
    fun `should report different history on each side even when the counts match`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf(historyResponse(1, 1L)))),
        dps = listOf(syncRelease(1L, 0, currentId1), syncRelease(1L, 2, historyId2)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(nomisCount).isEqualTo(dpsCount)
        assertThat(unexpectedNomisIds).isEqualTo("[1_1]")
        assertThat(unexpectedDpsIds).isEqualTo("[$historyId2]")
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
