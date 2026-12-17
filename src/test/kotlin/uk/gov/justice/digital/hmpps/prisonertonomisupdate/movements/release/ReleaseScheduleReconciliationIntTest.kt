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

    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
    }

    // DPS releases are given oldest first
    private fun stub(nomis: List<BookingReleaseResponse>, dps: List<SyncRelease>, mappings: List<ReleaseDetailsBookingMappingDto>) {
      nomisApi.stubGetOffenderRelease(offenderNo, offenderReleaseResponse(offenderNo, nomis))
      dpsApi.stubReconciliation(offenderNo, reconciliationResponse(*dps.toTypedArray()))
      mappingApi.stubGetReleaseDetailsMappings(response = mappings)
    }

    private suspend fun entityMismatches() = reconciliationService.checkPrisonersMatch(offenderNo).filterNot { it.type == "MISSING_MAPPING_RELEASE" }

    @Test
    fun `should report no mismatches when the current release and history match`() = runTest {
      stub(
        nomis = listOf(
          bookingReleaseResponse(1L, history = listOf(historyResponse(1, 1L)), latestBooking = false),
          bookingReleaseResponse(2L, history = listOf()),
        ),
        dps = listOf(syncRelease(1L, 1, historyId1), syncRelease(1L, null, currentId1), syncRelease(2L, null, currentId2)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1), ReleaseDetailsBookingMappingDto(2L, currentId2)),
      )

      assertThat(entityMismatches()).isEmpty()
      verify(telemetryClient, never()).trackEvent(eq("release-schedule-reconciliation-mismatch"), any(), isNull())
    }

    @Test
    fun `should treat the release of an earlier booking as history when the latest booking has no release`() = runTest {
      stub(
        nomis = listOf(
          bookingReleaseResponse(1L, history = listOf(), latestBooking = false),
          bookingReleaseResponse(2L, releaseDetails = null, history = listOf()),
        ),
        dps = listOf(syncRelease(1L, null, currentId1)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      assertThat(entityMismatches()).isEmpty()
    }

    @Test
    fun `should not rely on the legacy columns for a release created in DPS`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf())),
        dps = listOf(syncRelease(null, null, currentId1)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      assertThat(entityMismatches()).isEmpty()
    }

    @Test
    fun `should report current release only in NOMIS`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf())),
        dps = listOf(),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      with(entityMismatches().single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("CURRENT_RELEASE")
        assertThat(nomisCount).isEqualTo(1)
        assertThat(dpsCount).isEqualTo(0)
        assertThat(unexpectedNomisIds).isEqualTo("[1]")
        assertThat(unexpectedDpsIds).isEqualTo("[]")
      }
      verify(telemetryClient).trackEvent(
        eq("release-schedule-reconciliation-mismatch"),
        check { assertThat(it).containsEntry("type", "CURRENT_RELEASE").containsEntry("unexpected-nomis-ids", "[1]").containsEntry("unexpected-dps-ids", "[]") },
        isNull(),
      )
    }

    @Test
    fun `should report current release only in DPS`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, releaseDetails = null, history = listOf())),
        dps = listOf(syncRelease(null, null, currentId1)),
        mappings = listOf(),
      )

      with(entityMismatches().single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("CURRENT_RELEASE")
        assertThat(nomisCount).isEqualTo(0)
        assertThat(dpsCount).isEqualTo(1)
        assertThat(unexpectedNomisIds).isEqualTo("[]")
        assertThat(unexpectedDpsIds).isEqualTo("[$currentId1]")
      }
    }

    @Test
    fun `should report different current releases on each side even when the counts match`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf())),
        dps = listOf(syncRelease(null, null, currentId2)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      with(entityMismatches().single() as MismatchedPrisonerReleaseIds) {
        assertThat(nomisCount).isEqualTo(dpsCount)
        assertThat(unexpectedNomisIds).isEqualTo("[1]")
        assertThat(unexpectedDpsIds).isEqualTo("[$currentId2]")
      }
    }

    @Test
    fun `should report history only in NOMIS`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf(historyResponse(1, 1L), historyResponse(2, 1L)))),
        dps = listOf(syncRelease(1L, 1, historyId1), syncRelease(1L, null, currentId1)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      with(entityMismatches().single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("RELEASE_HISTORY")
        assertThat(nomisCount).isEqualTo(2)
        assertThat(dpsCount).isEqualTo(1)
        assertThat(unexpectedNomisIds).isNull()
        assertThat(unexpectedDpsIds).isNull()
      }
      verify(telemetryClient).trackEvent(
        eq("release-schedule-reconciliation-mismatch"),
        check {
          assertThat(it).containsEntry("type", "RELEASE_HISTORY").containsEntry("nomisCount", "2").containsEntry("dpsCount", "1")
          assertThat(it).doesNotContainKeys("unexpected-nomis-ids", "unexpected-dps-ids")
        },
        isNull(),
      )
    }

    @Test
    fun `should report history only in DPS`() = runTest {
      stub(
        nomis = listOf(bookingReleaseResponse(1L, history = listOf())),
        dps = listOf(syncRelease(1L, 1, historyId1), syncRelease(1L, null, currentId1)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1)),
      )

      with(entityMismatches().single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("RELEASE_HISTORY")
        assertThat(nomisCount).isEqualTo(0)
        assertThat(dpsCount).isEqualTo(1)
      }
    }
  }

  @Nested
  inner class MissingMappings {
    private val offenderNo = "A0001TZ"
    private val currentId1 = UUID.randomUUID()
    private val currentId2 = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
    }

    private fun stub(nomis: List<BookingReleaseResponse>, dps: List<SyncRelease>, mappings: List<ReleaseDetailsBookingMappingDto>) {
      nomisApi.stubGetOffenderRelease(offenderNo, offenderReleaseResponse(offenderNo, nomis))
      dpsApi.stubReconciliation(offenderNo, reconciliationResponse(*dps.toTypedArray()))
      mappingApi.stubGetReleaseDetailsMappings(response = mappings)
    }

    private val twoBookings = listOf(
      bookingReleaseResponse(1L, history = listOf(), latestBooking = false),
      bookingReleaseResponse(2L, history = listOf()),
    )
    private val twoReleases = listOf(syncRelease(1L, null, currentId1), syncRelease(2L, null, currentId2))

    @Test
    fun `should report no missing mappings when every booking is mapped to a DPS release`() = runTest {
      stub(twoBookings, twoReleases, listOf(ReleaseDetailsBookingMappingDto(1L, currentId1), ReleaseDetailsBookingMappingDto(2L, currentId2)))

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
    }

    @Test
    fun `should report a booking with no mapping, including an earlier booking`() = runTest {
      stub(twoBookings, twoReleases, listOf(ReleaseDetailsBookingMappingDto(2L, currentId2)))

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("MISSING_MAPPING_RELEASE")
        assertThat(nomisCount).isEqualTo(2)
        assertThat(dpsCount).isEqualTo(2)
        assertThat(unexpectedNomisIds).isEqualTo("[1]")
        assertThat(unexpectedDpsIds).isNull()
      }
      verify(telemetryClient).trackEvent(
        eq("release-schedule-reconciliation-mismatch"),
        check {
          assertThat(it).containsEntry("type", "MISSING_MAPPING_RELEASE").containsEntry("unexpected-nomis-ids", "[1]")
          assertThat(it).doesNotContainKey("unexpected-dps-ids")
        },
        isNull(),
      )
    }

    @Test
    fun `should report a booking mapped to a release that DPS does not have`() = runTest {
      stub(twoBookings, twoReleases, listOf(ReleaseDetailsBookingMappingDto(1L, UUID.randomUUID()), ReleaseDetailsBookingMappingDto(2L, currentId2)))

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseIds) {
        assertThat(type).isEqualTo("MISSING_MAPPING_RELEASE")
        assertThat(unexpectedNomisIds).isEqualTo("[1]")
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
