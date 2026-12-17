package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsBookingMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.ReconciliationResponse

@Service
class ReleaseScheduleReconciliationService(
  private val nomisApi: ReleaseScheduleNomisApiService,
  private val dpsApi: ReleaseScheduleDpsApiService,
  private val mappingApi: ReleaseScheduleMappingApiService,
) {
  suspend fun checkPrisonersMatch(offenderNo: String, suppressTelemetry: Boolean = false): List<MismatchedPrisonerReleases> = withContext(Dispatchers.Unconfined) {
    val nomisReleases = async { nomisApi.getOffenderReleaseOrNull(offenderNo) }
    val dpsReleases = async { dpsApi.getReconciliation(offenderNo) }
    val nomis = nomisReleases.await()
      ?: throw IllegalStateException("Cannot perform reconciliation for a prisoner that doesn't exist in NOMIS - has the prisoner been merged or deleted recently?")

    val mappings = mappingApi.getMappings(nomis.bookings.map { it.bookingId })
    checkPrisonersMatch(offenderNo, nomis, dpsReleases.await(), mappings, suppressTelemetry)
  }

  @Suppress("UNUSED_PARAMETER")
  private fun checkPrisonersMatch(
    offenderNo: String,
    nomisReleases: OffenderReleaseResponse,
    dpsReleases: ReconciliationResponse,
    mappings: List<ReleaseDetailsBookingMappingDto>,
    suppressTelemetry: Boolean,
  ): List<MismatchedPrisonerReleases> = emptyList()
}

abstract class MismatchedPrisonerReleases(
  val offenderNo: String,
  val type: String,
)
