package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.microsoft.applicationinsights.TelemetryClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.ReconciliationNames
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.findMatches
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.findMissing
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseIds.Type.CURRENT_RELEASE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseIds.Type.MISSING_MAPPING_RELEASE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseIds.Type.RELEASE_HISTORY
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsBookingMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.ReconciliationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.SyncRelease
import java.util.UUID

@Service
class ReleaseScheduleReconciliationService(
  private val telemetryClient: TelemetryClient,
  private val nomisApi: ReleaseScheduleNomisApiService,
  private val dpsApi: ReleaseScheduleDpsApiService,
  private val mappingApi: ReleaseScheduleMappingApiService,
) {
  private val names = ReconciliationNames("release-schedule-reconciliation", "Release schedule")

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

    return buildList {
      addAll(mismatchedEntities)
      addAll(mismatchedMappings)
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

  // Only the release of the latest booking is current in NOMIS; the releases of earlier bookings are history
  private fun OffenderReleaseResponse.latestBooking() = bookings.find { it.latestBooking }
  private fun OffenderReleaseResponse.currentBookingId() = latestBooking()?.takeIf { it.releaseDetails != null }?.bookingId
  private fun OffenderReleaseResponse.history() = bookings
    .flatMap { bk -> listOfNotNull(bk.releaseDetails?.takeUnless { bk.latestBooking }) + bk.history.map { it.details } }
    .sortedBy { it.audit.createDatetime }

  // The newest DPS release is current, unless it is mapped to an earlier booking because the latest booking has no release
  private fun ReconciliationResponse.currentRelease(latestBookingId: Long?, mappings: List<ReleaseDetailsBookingMappingDto>): SyncRelease? {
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
