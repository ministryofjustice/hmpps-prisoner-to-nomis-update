package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.microsoft.applicationinsights.TelemetryClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.ReconciliationNames
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.NomisMovementId
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.findMissing
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseIds.Type.CURRENT_RELEASE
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
    if (!suppressTelemetry) {
      mismatchedEntities.forEach {
        telemetryClient.trackEvent(
          "${names.telemetryPrefix}-mismatch",
          mapOf(
            "offenderNo" to offenderNo,
            "type" to it.type,
            "nomisCount" to it.nomisCount.toString(),
            "dpsCount" to it.dpsCount.toString(),
            "unexpected-nomis-ids" to it.unexpectedNomisIds,
            "unexpected-dps-ids" to it.unexpectedDpsIds,
          ),
        )
      }
    }

    return buildList {
      addAll(mismatchedEntities)
    }
  }

  private fun findMismatchedEntities(
    offenderNo: String,
    nomisReleases: OffenderReleaseResponse,
    dpsReleases: ReconciliationResponse,
    mappings: List<ReleaseDetailsBookingMappingDto>,
  ): List<MismatchedPrisonerReleaseIds> {
    val mismatches = mutableListOf<MismatchedPrisonerReleaseIds>()

    // Check for current releases only in 1 system
    val nomisBookingIds = nomisReleases.currentReleaseBookingIds()
    val dpsReleaseIds = dpsReleases.currentReleaseIds()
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

    // Check for history only in 1 system
    val nomisHistoryIds = nomisReleases.historyIds()
    val dpsHistoryIds = dpsReleases.historyIds()
    val unexpectedNomisHistory = dpsReleases.unexpectedNomisHistory(nomisHistoryIds, dpsHistoryIds)
    val unexpectedDpsHistory = dpsReleases.unexpectedDpsHistory(dpsHistoryIds, nomisHistoryIds)
    if (unexpectedNomisHistory.isNotEmpty() || unexpectedDpsHistory.isNotEmpty()) {
      mismatches.add(
        MismatchedPrisonerReleaseIds(
          offenderNo = offenderNo,
          type = RELEASE_HISTORY,
          nomisCount = nomisHistoryIds.size,
          dpsCount = dpsHistoryIds.size,
          unexpectedNomisIds = unexpectedNomisHistory.toString(),
          unexpectedDpsIds = unexpectedDpsHistory.toString(),
        ),
      )
    }

    return mismatches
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

  // History isn't mapped, so is matched on the booking and sequence that DPS keeps for each release
  private fun ReconciliationResponse.unexpectedNomisHistory(
    nomisHistoryIds: List<NomisMovementId>,
    dpsHistoryIds: List<UUID>,
  ) = findMissing(nomisHistoryIds, dpsHistoryIds) { nomisId ->
    releases.map { it.release }.find { it.nomisId() == nomisId }?.dpsId
  }

  private fun ReconciliationResponse.unexpectedDpsHistory(
    dpsHistoryIds: List<UUID>,
    nomisHistoryIds: List<NomisMovementId>,
  ) = findMissing(dpsHistoryIds, nomisHistoryIds) { dpsId ->
    releases.map { it.release }.find { it.dpsId == dpsId }?.nomisId()
  }

  // NOMIS release details are the current release; DPS has sequence 0 (or none yet when created in DPS) for the current release
  private fun OffenderReleaseResponse.currentReleaseBookingIds() = bookings.filter { it.releaseDetails != null }.map { it.bookingId }
  private fun OffenderReleaseResponse.historyIds() = bookings.flatMap { bk -> bk.history.map { NomisMovementId(bk.bookingId, it.sequence) } }
  private fun ReconciliationResponse.currentReleaseIds() = releases.map { it.release }.filter { it.isCurrent() }.map { it.dpsId!! }
  private fun ReconciliationResponse.historyIds() = releases.map { it.release }.filterNot { it.isCurrent() }.map { it.dpsId!! }
  private fun SyncRelease.isCurrent() = legacySequenceNumber == null || legacySequenceNumber == 0

  private fun SyncRelease.nomisId(): NomisMovementId? {
    val bookingId = legacyBookingId ?: return null
    val sequence = legacySequenceNumber ?: return null
    return NomisMovementId(bookingId, sequence)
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
  val unexpectedNomisIds: String,
  val unexpectedDpsIds: String,
) : MismatchedPrisonerReleases(offenderNo, type.name) {
  override fun toString() = "MismatchedPrisonerReleaseIds(offenderNo=$offenderNo, type=$type, nomisCount=$nomisCount, dpsCount=$dpsCount, unexpectedNomisIds=$unexpectedNomisIds, unexpectedDpsIds=$unexpectedDpsIds)"

  enum class Type {
    CURRENT_RELEASE,
    RELEASE_HISTORY,
  }
}
