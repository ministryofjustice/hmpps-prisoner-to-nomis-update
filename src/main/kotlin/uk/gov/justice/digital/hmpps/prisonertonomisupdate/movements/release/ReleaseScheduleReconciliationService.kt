package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.microsoft.applicationinsights.TelemetryClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.ReconciliationNames
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.NomisMovementId
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseIds.Type.CURRENT_RELEASE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.MismatchedPrisonerReleaseIds.Type.RELEASE_HISTORY
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsBookingMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.ReconciliationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.SyncRelease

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
    @Suppress("UNUSED_PARAMETER") mappings: List<ReleaseDetailsBookingMappingDto>,
    suppressTelemetry: Boolean,
  ): List<MismatchedPrisonerReleases> {
    val mismatchedEntities = findMismatchedEntities(offenderNo, nomisReleases, dpsReleases)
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

  // A NOMIS release is identified by booking and sequence, where DPS uses sequence 0 for the current release and the NOMIS history sequence for history
  private fun findMismatchedEntities(
    offenderNo: String,
    nomisReleases: OffenderReleaseResponse,
    dpsReleases: ReconciliationResponse,
  ): List<MismatchedPrisonerReleaseIds> {
    val nomisIds = nomisReleases.releaseIds()
    val dpsReleaseIds = dpsReleases.releases.map { it.release }
    val dpsIds = dpsReleaseIds.mapNotNull { it.nomisId() }

    return listOf(CURRENT_RELEASE to { id: NomisMovementId -> id.sequence == 0 }, RELEASE_HISTORY to { id: NomisMovementId -> id.sequence != 0 })
      .mapNotNull { (type, isType) ->
        val nomisOfType = nomisIds.filter(isType)
        val dpsOfType = dpsIds.filter(isType)
        val unexpectedNomis = nomisOfType - dpsOfType.toSet()
        // DPS releases without a NOMIS booking can't be identified by sequence so are always unexpected
        val unexpectedDps = dpsOfType - nomisOfType.toSet()
        val unidentifiedDpsIds = if (type == CURRENT_RELEASE) dpsReleaseIds.filter { it.nomisId() == null }.map { it.dpsId } else listOf()
        if (unexpectedNomis.isEmpty() && unexpectedDps.isEmpty() && unidentifiedDpsIds.isEmpty()) {
          null
        } else {
          MismatchedPrisonerReleaseIds(
            offenderNo = offenderNo,
            type = type,
            nomisCount = nomisOfType.size,
            dpsCount = dpsOfType.size + unidentifiedDpsIds.size,
            unexpectedNomisIds = unexpectedNomis.toString(),
            unexpectedDpsIds = (unexpectedDps.map { it.toString() } + unidentifiedDpsIds.map { it.toString() }).toString(),
          )
        }
      }
  }

  private fun OffenderReleaseResponse.releaseIds() = bookings.flatMap { booking ->
    listOfNotNull(booking.releaseDetails?.let { NomisMovementId(booking.bookingId, 0) }) +
      booking.history.map { NomisMovementId(booking.bookingId, it.sequence) }
  }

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
