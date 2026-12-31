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
import org.mockito.kotlin.times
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
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleNomisApiMockServer.Companion.releaseDetailsResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsBookingMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.BookingReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ReleaseDetailsHistoryResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.ReconciliationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.SyncRelease
import java.time.LocalDate
import java.time.LocalDateTime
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
    fun `should use the mapping to find the current release when an earlier booking has a newer release`() = runTest {
      stub(
        nomis = listOf(
          bookingReleaseResponse(1L, history = listOf(), latestBooking = false),
          bookingReleaseResponse(2L, history = listOf()),
        ),
        dps = listOf(syncRelease(2L, null, currentId2), syncRelease(1L, null, currentId1)),
        mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId1), ReleaseDetailsBookingMappingDto(2L, currentId2)),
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
  inner class ExcludedLatestBooking {
    private val offenderNo = "A1234AB"
    private val excludedBookingId = 182123L
    private val releaseId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
      mappingApi.stubGetReleaseDetailsMappings(response = listOf())
    }

    @Nested
    inner class WhenMismatched {
      @BeforeEach
      fun setUp() {
        // The latest booking's only release is in its history, which DPS treats as current
        nomisApi.stubGetOffenderRelease(offenderNo, offenderReleaseResponse(offenderNo, listOf(bookingReleaseResponse(excludedBookingId, releaseDetails = null, history = listOf(historyResponse(1, excludedBookingId))))))
        dpsApi.stubReconciliation(offenderNo, reconciliationResponse(syncRelease(excludedBookingId, 1, releaseId)))
      }

      @Test
      fun `should not report mismatches`() = runTest {
        assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
        verify(telemetryClient, never()).trackEvent(eq("release-schedule-reconciliation-mismatch"), any(), isNull())
      }

      @Test
      fun `should report the booking was excluded`() = runTest {
        reconciliationService.checkPrisonersMatch(offenderNo)

        verify(telemetryClient).trackEvent(
          eq("release-schedule-reconciliation-excluded-booking"),
          check { assertThat(it).containsEntry("offenderNo", offenderNo).containsEntry("bookingId", "$excludedBookingId") },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenMatched {
      @Test
      fun `should report the exclusion can be removed`() = runTest {
        nomisApi.stubGetOffenderRelease(offenderNo, offenderReleaseResponse(offenderNo, listOf(bookingReleaseResponse(excludedBookingId, releaseDetails = null, history = listOf()))))
        dpsApi.stubReconciliation(offenderNo, ReconciliationResponse(releases = listOf()))

        assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
        verify(telemetryClient).trackEvent(
          eq("release-schedule-reconciliation-mismatch-excluded-booking-resolved"),
          check { assertThat(it).containsEntry("offenderNo", offenderNo).containsEntry("bookingId", "$excludedBookingId") },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenNoLongerLatestBooking {
      @Test
      fun `should report mismatches`() = runTest {
        nomisApi.stubGetOffenderRelease(
          offenderNo,
          offenderReleaseResponse(
            offenderNo,
            listOf(
              bookingReleaseResponse(excludedBookingId, releaseDetails = null, history = listOf(historyResponse(1, excludedBookingId)), latestBooking = false),
              bookingReleaseResponse(1L, releaseDetails = null, history = listOf()),
            ),
          ),
        )
        dpsApi.stubReconciliation(offenderNo, ReconciliationResponse(releases = listOf()))

        assertThat(reconciliationService.checkPrisonersMatch(offenderNo).map { it.type }).containsExactly("RELEASE_HISTORY")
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
  inner class MismatchedDetails {
    private val offenderNo = "A0001TZ"
    private val currentId = UUID.randomUUID()
    private val historyId = UUID.randomUUID()
    private val mappings = listOf(ReleaseDetailsBookingMappingDto(1L, currentId))

    private val nomisPopulated = releaseDetailsResponse(1L).copy(
      approvedReleaseDate = LocalDate.parse("2027-01-10"),
      autoReleaseDate = LocalDate.parse("2027-01-11"),
      dtoApprovedDate = LocalDate.parse("2027-01-12"),
      dtoMidTermDate = LocalDate.parse("2027-01-13"),
    )
    private val dpsPopulated = syncRelease(1L, null, currentId).copy(
      releaseDate = LocalDate.parse("2027-01-15"),
      reasonCode = "CR",
      statusCode = "SCH",
      comments = "Some release comment",
      approvedReleaseDate = LocalDate.parse("2027-01-10"),
      autoReleaseDate = LocalDate.parse("2027-01-11"),
      dtoApprovedDate = LocalDate.parse("2027-01-12"),
      dtoMidTermDate = LocalDate.parse("2027-01-13"),
    )

    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
    }

    private fun stub(nomis: BookingReleaseResponse, dps: List<SyncRelease>) {
      nomisApi.stubGetOffenderRelease(offenderNo, offenderReleaseResponse(offenderNo, listOf(nomis)))
      dpsApi.stubReconciliation(offenderNo, reconciliationResponse(*dps.toTypedArray()))
      mappingApi.stubGetReleaseDetailsMappings(response = mappings)
    }

    @Test
    fun `should report no mismatches when every field matches, including nullable fields`() = runTest {
      stub(bookingReleaseResponse(1L, releaseDetails = nomisPopulated, history = listOf()), listOf(dpsPopulated))

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
    }

    @Test
    fun `should report every field that differs`() = runTest {
      stub(
        bookingReleaseResponse(1L, releaseDetails = nomisPopulated, history = listOf()),
        listOf(
          dpsPopulated.copy(
            releaseDate = LocalDate.parse("2028-01-15"),
            reasonCode = "TAP",
            statusCode = "CANC",
            comments = "Different",
            verified = false,
            approvedReleaseDate = LocalDate.parse("2028-01-10"),
            autoReleaseDate = LocalDate.parse("2028-01-11"),
            dtoApprovedDate = LocalDate.parse("2028-01-12"),
            dtoMidTermDate = LocalDate.parse("2028-01-13"),
          ),
        ),
      )

      val mismatches = reconciliationService.checkPrisonersMatch(offenderNo).map { it as MismatchedPrisonerReleaseDetails }
      assertThat(mismatches.map { it.type }).containsExactlyInAnyOrder(
        "RELEASE_DATE",
        "RELEASE_REASON",
        "RELEASE_COMMENT",
        "RELEASE_VERIFIED",
        "RELEASE_APPROVED_DATE",
        "RELEASE_AUTO_DATE",
      )
      with(mismatches.single { it.type == "RELEASE_COMMENT" }) {
        assertThat(nomisValue).isEqualTo("Some release comment")
        assertThat(dpsValue).isEqualTo("Different")
      }
      verify(telemetryClient, times(6)).trackEvent(eq("release-schedule-reconciliation-mismatch"), any(), isNull())
      verify(telemetryClient).trackEvent(
        eq("release-schedule-reconciliation-mismatch"),
        check {
          assertThat(it).containsEntry("type", "RELEASE_AUTO_DATE").containsEntry("nomisBookingId", "1").containsEntry("dpsId", "$currentId")
          assertThat(it).doesNotContainKey("nomisSequence")
        },
        isNull(),
      )
    }

    @Test
    fun `should report nullable fields that are set in NOMIS but null in DPS`() = runTest {
      stub(
        bookingReleaseResponse(1L, releaseDetails = nomisPopulated, history = listOf()),
        listOf(dpsPopulated.copy(releaseDate = null, reasonCode = null, statusCode = null, comments = null, approvedReleaseDate = null, autoReleaseDate = null, dtoApprovedDate = null, dtoMidTermDate = null)),
      )

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo).map { it.type }).containsExactlyInAnyOrder(
        "RELEASE_DATE",
        "RELEASE_REASON",
        "RELEASE_COMMENT",
        "RELEASE_APPROVED_DATE",
        "RELEASE_AUTO_DATE",
      )
    }

    @Test
    fun `should report nullable fields that are null in NOMIS but set in DPS`() = runTest {
      stub(
        bookingReleaseResponse(1L, releaseDetails = releaseDetailsResponse(1L).copy(releaseDate = null, reasonCode = null, comments = null), history = listOf()),
        listOf(dpsPopulated),
      )

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo).map { it.type }).containsExactlyInAnyOrder(
        "RELEASE_DATE",
        "RELEASE_REASON",
        "RELEASE_COMMENT",
        "RELEASE_APPROVED_DATE",
        "RELEASE_AUTO_DATE",
      )
    }

    @Test
    fun `should compare history releases by position and report the sequence`() = runTest {
      stub(
        bookingReleaseResponse(1L, releaseDetails = nomisPopulated, history = listOf(historyResponse(1, 1L), historyResponse(2, 1L))),
        listOf(
          syncRelease(1L, 1, historyId),
          syncRelease(1L, 2, UUID.randomUUID()).copy(comments = "Different"),
          dpsPopulated,
        ),
      )

      with(reconciliationService.checkPrisonersMatch(offenderNo).single() as MismatchedPrisonerReleaseDetails) {
        assertThat(type).isEqualTo("RELEASE_COMMENT")
        assertThat(nomisSequence).isEqualTo(2)
      }
      verify(telemetryClient).trackEvent(
        eq("release-schedule-reconciliation-mismatch"),
        check { assertThat(it).containsEntry("type", "RELEASE_COMMENT").containsEntry("nomisSequence", "2") },
        isNull(),
      )
    }

    @Test
    fun `should order history as migrated, where the first history release was created when the booking began`() = runTest {
      val earlierBookingCurrentId = UUID.randomUUID()
      // The history release was moved to history after the earlier booking's release was created, but its booking began before it
      val earlierBooking = bookingReleaseResponse(
        2L,
        releaseDetails = releaseDetailsResponse(2L, createdAt = LocalDateTime.parse("2011-06-30T11:06:10")).copy(releaseDate = LocalDate.parse("2012-09-07")),
        history = listOf(),
        latestBooking = false,
      )
      val latestBooking = bookingReleaseResponse(
        1L,
        releaseDetails = nomisPopulated,
        history = listOf(
          ReleaseDetailsHistoryResponse(1, releaseDetailsResponse(1L, createdAt = LocalDateTime.parse("2013-08-24T15:54:14")).copy(releaseDate = LocalDate.parse("2013-04-08"))),
        ),
        bookingBeginDate = LocalDateTime.parse("2010-10-09T14:37:45"),
      )
      nomisApi.stubGetOffenderRelease(offenderNo, offenderReleaseResponse(offenderNo, listOf(latestBooking, earlierBooking)))
      dpsApi.stubReconciliation(
        offenderNo,
        reconciliationResponse(
          syncRelease(1L, 1, historyId).copy(releaseDate = LocalDate.parse("2013-04-08")),
          syncRelease(2L, null, earlierBookingCurrentId).copy(releaseDate = LocalDate.parse("2012-09-07")),
          dpsPopulated,
        ),
      )
      mappingApi.stubGetReleaseDetailsMappings(response = mappings + ReleaseDetailsBookingMappingDto(2L, earlierBookingCurrentId))

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
    }

    @Test
    fun `should order later history as migrated, where each history release was created when the previous one was moved to history`() = runTest {
      val earlierBookingCurrentId = UUID.randomUUID()
      val history2Id = UUID.randomUUID()
      // The earlier booking's release was created after history sequence 1 was moved, but before sequence 2 was moved
      val earlierBooking = bookingReleaseResponse(
        2L,
        releaseDetails = releaseDetailsResponse(2L, createdAt = LocalDateTime.parse("2011-06-01T10:00:00")).copy(releaseDate = LocalDate.parse("2011-09-01")),
        history = listOf(),
        latestBooking = false,
      )
      val latestBooking = bookingReleaseResponse(
        1L,
        releaseDetails = nomisPopulated,
        history = listOf(
          ReleaseDetailsHistoryResponse(2, releaseDetailsResponse(1L, createdAt = LocalDateTime.parse("2012-01-01T10:00:00")).copy(releaseDate = LocalDate.parse("2011-03-01"))),
          ReleaseDetailsHistoryResponse(1, releaseDetailsResponse(1L, createdAt = LocalDateTime.parse("2011-01-01T10:00:00")).copy(releaseDate = LocalDate.parse("2010-06-01"))),
        ),
        bookingBeginDate = LocalDateTime.parse("2010-01-01T10:00:00"),
      )
      nomisApi.stubGetOffenderRelease(offenderNo, offenderReleaseResponse(offenderNo, listOf(latestBooking, earlierBooking)))
      dpsApi.stubReconciliation(
        offenderNo,
        reconciliationResponse(
          syncRelease(1L, 1, historyId).copy(releaseDate = LocalDate.parse("2010-06-01")),
          syncRelease(1L, 2, history2Id).copy(releaseDate = LocalDate.parse("2011-03-01")),
          syncRelease(2L, null, earlierBookingCurrentId).copy(releaseDate = LocalDate.parse("2011-09-01")),
          dpsPopulated,
        ),
      )
      mappingApi.stubGetReleaseDetailsMappings(response = mappings + ReleaseDetailsBookingMappingDto(2L, earlierBookingCurrentId))

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
    }

    @Test
    fun `should not compare history details when the number of history releases differs`() = runTest {
      stub(
        bookingReleaseResponse(1L, releaseDetails = nomisPopulated, history = listOf(historyResponse(1, 1L))),
        listOf(syncRelease(1L, 1, historyId).copy(comments = "Different"), syncRelease(1L, 2, UUID.randomUUID()), dpsPopulated),
      )

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo).single().type).isEqualTo("RELEASE_HISTORY")
    }

    @Test
    fun `should not compare the current release when it is not mapped to the DPS release`() = runTest {
      stub(
        bookingReleaseResponse(1L, releaseDetails = nomisPopulated, history = listOf()),
        listOf(dpsPopulated.copy(comments = "Different", dpsId = UUID.randomUUID())),
      )

      assertThat(reconciliationService.checkPrisonersMatch(offenderNo).map { it.type }).doesNotContain("RELEASE_COMMENT")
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
