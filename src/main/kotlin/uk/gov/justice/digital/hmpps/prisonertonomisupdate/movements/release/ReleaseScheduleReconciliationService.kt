package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.microsoft.applicationinsights.TelemetryClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerReconciliationReport
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.ReconciliationNames
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.findMatches
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.findMissing
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseDetails.Type.RELEASE_APPROVED_DATE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseDetails.Type.RELEASE_AUTO_DATE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseDetails.Type.RELEASE_COMMENT
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseDetails.Type.RELEASE_DATE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseDetails.Type.RELEASE_REASON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseDetails.Type.RELEASE_VERIFIED
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseIds.Type.CURRENT_RELEASE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseIds.Type.MISSING_MAPPING_RELEASE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseIds.Type.RELEASE_HISTORY
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsBookingMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.BookingReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ReleaseDetailsResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.ReconciliationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.SyncRelease
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.NomisApiService
import java.time.LocalDateTime
import java.util.UUID

@Service
class ReleaseScheduleReconciliationService(
  private val telemetryClient: TelemetryClient,
  private val nomisApi: ReleaseScheduleNomisApiService,
  private val dpsApi: ReleaseScheduleDpsApiService,
  private val mappingApi: ReleaseScheduleMappingApiService,
  private val nomisPrisonerApi: NomisApiService,
  @param:Value($$"${reports.release-schedule.reconciliation.page-size}") private val pageSize: Int = 100,
  @param:Value($$"${reports.release-schedule.reconciliation.thread-count}") private val threadCount: Int = 15,
) {
  companion object {
    /**
     * Latest bookings whose mismatches are known bad data and not reported. Only excluded while still the latest booking.
     * 182123: a 2013 data import left a 2010 release only in the booking's history, so DPS treats it as current.
     */
    val EXCLUDED_LATEST_BOOKING_IDS = setOf(182123L)
  }

  private val names = ReconciliationNames("release-schedule-reconciliation", "Release schedule")

  suspend fun generateReport(selection: PrisonerSelection) = PrisonerReconciliationReport(telemetryClient, nomisPrisonerApi, names, selection, pageSize, threadCount) { checkPrisonersMatch(it) }.run()

  suspend fun checkPrisonersMatch(offenderNo: String, suppressTelemetry: Boolean = false): List<MismatchedPrisonerReleases> = withContext(Dispatchers.Unconfined) {
    val nomisReleases = async { nomisApi.getOffenderReleaseOrNull(offenderNo) }
    val dpsReleases = async { dpsApi.getReconciliation(offenderNo) }
    val nomis = nomisReleases.await()
      ?: throw IllegalStateException("Cannot perform reconciliation for a prisoner that doesn't exist in NOMIS - has the prisoner been merged or deleted recently?")

    val mappings = mappingApi.getMappings(nomis.bookings.map { it.bookingId })
    checkPrisonersMatch(offenderNo, nomis, dpsReleases.await(), mappings, suppressTelemetry)
  }

  private fun checkPrisonersMatch(
    offenderNo: String,
    nomisReleases: OffenderReleaseResponse,
    dpsReleases: ReconciliationResponse,
    mappings: List<ReleaseDetailsBookingMappingDto>,
    suppressTelemetry: Boolean,
  ): List<MismatchedPrisonerReleases> {
    val mismatchedEntities = findMismatchedEntities(offenderNo, nomisReleases, dpsReleases, mappings)
    val mismatchedMappings = findMissingMappings(offenderNo, nomisReleases, dpsReleases, mappings)
    val mismatchedDetails = findMismatchedDetails(offenderNo, nomisReleases, dpsReleases, mappings)

    nomisReleases.latestBooking()?.bookingId
      ?.takeIf { it in EXCLUDED_LATEST_BOOKING_IDS }
      ?.also { latestBookingId ->
        val mismatched = mismatchedEntities.isNotEmpty() || mismatchedMappings.isNotEmpty() || mismatchedDetails.isNotEmpty()
        reportMismatchExclusions(mismatched, suppressTelemetry, offenderNo, latestBookingId)
        return emptyList()
      }

    if (!suppressTelemetry) {
      (mismatchedEntities + mismatchedMappings).forEach {
        telemetryClient.trackEvent(
          "${names.telemetryPrefix}-mismatch",
          mapOf(
            "offenderNo" to offenderNo,
            "type" to it.type,
            "nomisCount" to it.nomisCount.toString(),
            "dpsCount" to it.dpsCount.toString(),
          ) + listOfNotNull(
            it.unexpectedNomisIds?.let { ids -> "unexpected-nomis-ids" to ids },
            it.unexpectedDpsIds?.let { ids -> "unexpected-dps-ids" to ids },
          ),
        )
      }
    }

    if (!suppressTelemetry) {
      mismatchedDetails.forEach {
        telemetryClient.trackEvent(
          "${names.telemetryPrefix}-mismatch",
          buildMap {
            put("offenderNo", offenderNo)
            put("type", it.type)
            put("nomisBookingId", "${it.nomisBookingId}")
            it.nomisSequence?.let { sequence -> put("nomisSequence", "$sequence") }
            put("dpsId", "${it.dpsId}")
          },
        )
      }
    }

    return buildList {
      addAll(mismatchedEntities)
      addAll(mismatchedMappings)
      addAll(mismatchedDetails)
    }
  }

  private fun reportMismatchExclusions(
    mismatched: Boolean,
    suppressTelemetry: Boolean,
    offenderNo: String,
    latestBookingId: Long,
  ) {
    if (!suppressTelemetry) {
      telemetryClient.trackEvent(
        if (mismatched) "${names.telemetryPrefix}-excluded-booking" else "${names.telemetryPrefix}-mismatch-excluded-booking-resolved",
        mapOf(
          "offenderNo" to offenderNo,
          "bookingId" to "$latestBookingId",
          "reason" to if (mismatched) {
            "Excluding reconciliation mismatches for booking id $latestBookingId"
          } else {
            "No reconciliation mismatches found for excluded booking id $latestBookingId. Remove from EXCLUDED_LATEST_BOOKING_IDS."
          },
        ),
      )
    }
  }

  private fun findMismatchedEntities(
    offenderNo: String,
    nomisReleases: OffenderReleaseResponse,
    dpsReleases: ReconciliationResponse,
    mappings: List<ReleaseDetailsBookingMappingDto>,
  ): List<MismatchedPrisonerReleaseIds> {
    val mismatches = mutableListOf<MismatchedPrisonerReleaseIds>()

    // Check for the current release only in 1 system
    val nomisBookingIds = listOfNotNull(nomisReleases.currentBookingId())
    val dpsReleaseIds = listOfNotNull(dpsReleases.currentRelease(nomisReleases.latestBooking()?.bookingId, mappings)?.dpsId)
    val unexpectedNomisReleases = mappings.unexpectedNomisReleases(nomisBookingIds, dpsReleaseIds)
    val unexpectedDpsReleases = mappings.unexpectedDpsReleases(dpsReleaseIds, nomisBookingIds)
    if (unexpectedNomisReleases.isNotEmpty() || unexpectedDpsReleases.isNotEmpty()) {
      mismatches.add(
        MismatchedPrisonerReleaseIds(
          offenderNo = offenderNo,
          type = CURRENT_RELEASE,
          nomisCount = nomisBookingIds.size,
          dpsCount = dpsReleaseIds.size,
          unexpectedNomisIds = unexpectedNomisReleases.toString(),
          unexpectedDpsIds = unexpectedDpsReleases.toString(),
        ),
      )
    }

    // History has no ids in common, so is compared by position once ordered by creation time
    val nomisHistoryCount = nomisReleases.history().size
    val dpsHistoryCount = dpsReleases.history(nomisReleases.latestBooking()?.bookingId, mappings).size
    if (nomisHistoryCount != dpsHistoryCount) {
      mismatches.add(
        MismatchedPrisonerReleaseIds(
          offenderNo = offenderNo,
          type = RELEASE_HISTORY,
          nomisCount = nomisHistoryCount,
          dpsCount = dpsHistoryCount,
        ),
      )
    }

    return mismatches
  }

  private fun findMismatchedDetails(
    offenderNo: String,
    nomisReleases: OffenderReleaseResponse,
    dpsReleases: ReconciliationResponse,
    mappings: List<ReleaseDetailsBookingMappingDto>,
  ): List<MismatchedPrisonerReleaseDetails> {
    val latestBookingId = nomisReleases.latestBooking()?.bookingId
    val pairs = mutableListOf<Pair<NomisRelease, SyncRelease>>()

    // The current release is compared when it is mapped to the current DPS release; otherwise it is an entity or mapping mismatch
    val nomisCurrent = nomisReleases.latestBooking()?.releaseDetails
    val dpsCurrent = dpsReleases.currentRelease(latestBookingId, mappings)
    if (nomisCurrent != null && dpsCurrent != null && mappings.find { it.bookingId == nomisCurrent.bookingId }?.dpsId == dpsCurrent.dpsId) {
      pairs.add(NomisRelease(null, nomisCurrent) to dpsCurrent)
    }

    // History is compared by position, which is only meaningful if both sides have the same number
    val nomisHistory = nomisReleases.history()
    val dpsHistory = dpsReleases.history(latestBookingId, mappings)
    if (nomisHistory.size == dpsHistory.size) {
      nomisHistory.zip(dpsHistory).forEach { (nomis, dps) -> pairs.add(nomis to dps) }
    }

    return pairs.flatMap { (nomis, dps) -> mismatchedFields(offenderNo, nomis, dps) }
  }

  private fun mismatchedFields(offenderNo: String, nomis: NomisRelease, dps: SyncRelease): List<MismatchedPrisonerReleaseDetails> {
    val details = nomis.details
    fun mismatch(type: MismatchedPrisonerReleaseDetails.Type, nomisValue: Any?, dpsValue: Any?) = MismatchedPrisonerReleaseDetails(offenderNo, type, details.bookingId, nomis.sequence, dps.dpsId, nomisValue?.toString(), dpsValue?.toString())

    return listOfNotNull(
      if (details.releaseDate != dps.releaseDate) mismatch(RELEASE_DATE, details.releaseDate, dps.releaseDate) else null,
      if (details.reasonCode != dps.reasonCode) mismatch(RELEASE_REASON, details.reasonCode, dps.reasonCode) else null,
      if (details.comments != dps.comments) mismatch(RELEASE_COMMENT, details.comments, dps.comments) else null,
      if (details.verified != dps.verified) mismatch(RELEASE_VERIFIED, details.verified, dps.verified) else null,
      if (details.approvedReleaseDate != dps.approvedReleaseDate) mismatch(RELEASE_APPROVED_DATE, details.approvedReleaseDate, dps.approvedReleaseDate) else null,
      if (details.autoReleaseDate != dps.autoReleaseDate) mismatch(RELEASE_AUTO_DATE, details.autoReleaseDate, dps.autoReleaseDate) else null,
    )
  }

  // Every booking's current release is mapped, including those of earlier bookings (which are history when reconciling entities)
  private fun findMissingMappings(
    offenderNo: String,
    nomisReleases: OffenderReleaseResponse,
    dpsReleases: ReconciliationResponse,
    mappings: List<ReleaseDetailsBookingMappingDto>,
  ): List<MismatchedPrisonerReleaseIds> {
    val nomisBookingIds = nomisReleases.bookings.filter { it.releaseDetails != null }.map { it.bookingId }
    val dpsReleaseIds = dpsReleases.releases.mapNotNull { it.release.dpsId }
    val unmatchedBookingIds = nomisBookingIds - mappings.matchingReleases(nomisBookingIds, dpsReleaseIds).map { it.first }.toSet()
    if (unmatchedBookingIds.isEmpty()) return emptyList()

    return listOf(
      MismatchedPrisonerReleaseIds(
        offenderNo = offenderNo,
        type = MISSING_MAPPING_RELEASE,
        nomisCount = nomisBookingIds.size,
        dpsCount = dpsReleaseIds.size,
        unexpectedNomisIds = unmatchedBookingIds.toString(),
      ),
    )
  }

  private fun List<ReleaseDetailsBookingMappingDto>.matchingReleases(
    nomisBookingIds: List<Long>,
    dpsReleaseIds: List<UUID>,
  ) = findMatches(nomisBookingIds, dpsReleaseIds) { nomisId ->
    this.find { it.bookingId == nomisId }?.dpsId
  }

  private fun List<ReleaseDetailsBookingMappingDto>.unexpectedNomisReleases(
    nomisBookingIds: List<Long>,
    dpsReleaseIds: List<UUID>,
  ) = findMissing(nomisBookingIds, dpsReleaseIds) { nomisId ->
    this.find { it.bookingId == nomisId }?.dpsId
  }

  private fun List<ReleaseDetailsBookingMappingDto>.unexpectedDpsReleases(
    dpsReleaseIds: List<UUID>,
    nomisBookingIds: List<Long>,
  ) = findMissing(dpsReleaseIds, nomisBookingIds) { dpsId ->
    this.find { it.dpsId == dpsId }?.bookingId
  }

  // The sequence is only known for releases in the booking's history
  private data class NomisRelease(val sequence: Int?, val details: ReleaseDetailsResponse)

  // Only the release of the latest booking is current in NOMIS; the releases of earlier bookings are history
  private fun OffenderReleaseResponse.latestBooking() = bookings.find { it.latestBooking }
  private fun OffenderReleaseResponse.currentBookingId() = latestBooking()?.takeIf { it.releaseDetails != null }?.bookingId
  private fun OffenderReleaseResponse.history() = bookings
    .flatMap { bk ->
      listOfNotNull(bk.releaseDetails?.takeUnless { bk.latestBooking }?.let { NomisRelease(null, it) to it.audit.createDatetime }) + bk.historyWithMigratedCreatedTimes()
    }
    .sortedBy { (_, created) -> created }
    .map { (release, _) -> release }

  /**
   * Mirrors the migration to DPS: NOMIS stamps a history row with the time it was moved to history, which is when the next
   * release was created. So the migration treats each row as created when the previous row was moved, and the first when the booking began.
   */
  private fun BookingReleaseResponse.historyWithMigratedCreatedTimes(): List<Pair<NomisRelease, LocalDateTime>> {
    val sorted = history.sortedBy { it.sequence }
    return sorted.mapIndexed { index, row ->
      NomisRelease(row.sequence, row.details) to (sorted.getOrNull(index - 1)?.details?.audit?.createDatetime ?: bookingBeginDate)
    }
  }

  /**
   * The DPS release mapped to the latest booking is current. Bookings are not always created in date order, so the latest booking's
   * release may be older than an earlier booking's. Without a mapping, the newest DPS release is current unless it is mapped to an
   * earlier booking because the latest booking has no release.
   */
  private fun ReconciliationResponse.currentRelease(latestBookingId: Long?, mappings: List<ReleaseDetailsBookingMappingDto>): SyncRelease? {
    mappings.find { it.bookingId == latestBookingId }?.dpsId
      ?.let { mappedDpsId -> releases.find { it.release.dpsId == mappedDpsId }?.release }
      ?.let { return it }
    val newest = releases.maxByOrNull { it.anchorDateTime }?.release ?: return null
    val mappedBookingId = mappings.find { it.dpsId == newest.dpsId }?.bookingId
    return newest.takeIf { mappedBookingId == null || mappedBookingId == latestBookingId }
  }

  private fun ReconciliationResponse.history(latestBookingId: Long?, mappings: List<ReleaseDetailsBookingMappingDto>): List<SyncRelease> {
    val current = currentRelease(latestBookingId, mappings)
    return releases.sortedBy { it.anchorDateTime }.map { it.release }.filter { it !== current }
  }
}

abstract class MismatchedPrisonerReleases(
  val offenderNo: String,
  val type: String,
)

class MismatchedPrisonerReleaseIds(
  offenderNo: String,
  type: Type,
  val nomisCount: Int,
  val dpsCount: Int,
  val unexpectedNomisIds: String? = null,
  val unexpectedDpsIds: String? = null,
) : MismatchedPrisonerReleases(offenderNo, type.name) {
  override fun toString() = "MismatchedPrisonerReleaseIds(offenderNo=$offenderNo, type=$type, nomisCount=$nomisCount, dpsCount=$dpsCount, unexpectedNomisIds=$unexpectedNomisIds, unexpectedDpsIds=$unexpectedDpsIds)"

  enum class Type {
    CURRENT_RELEASE,
    RELEASE_HISTORY,
    MISSING_MAPPING_RELEASE,
  }
}

class MismatchedPrisonerReleaseDetails(
  offenderNo: String,
  type: Type,
  val nomisBookingId: Long,
  val nomisSequence: Int?,
  val dpsId: UUID?,
  val nomisValue: String?,
  val dpsValue: String?,
) : MismatchedPrisonerReleases(offenderNo, type.name) {
  override fun toString() = "MismatchedPrisonerReleaseDetails(offenderNo=$offenderNo, type=$type, nomisBookingId=$nomisBookingId, nomisSequence=$nomisSequence, dpsId=$dpsId, nomisValue=$nomisValue, dpsValue=$dpsValue)"

  enum class Type {
    RELEASE_DATE,
    RELEASE_REASON,
    RELEASE_COMMENT,
    RELEASE_VERIFIED,
    RELEASE_APPROVED_DATE,
    RELEASE_AUTO_DATE,
  }
}
