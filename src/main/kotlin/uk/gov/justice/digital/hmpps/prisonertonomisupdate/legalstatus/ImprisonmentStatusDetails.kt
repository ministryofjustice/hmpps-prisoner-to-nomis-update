package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.model.ImprisonmentStatusResponse as DpsImprisonmentStatus
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ImprisonmentStatusResponse as NomisImprisonmentStatus

/**
 * The imprisonment status fields compared between NOMIS and DPS during reconciliation.
 */
data class ImprisonmentStatusDetails(
  val status: String,
  val comment: String?,
  val prisonId: String,
) {
  fun differencesFrom(other: ImprisonmentStatusDetails): List<String> = listOfNotNull(
    "comment".takeIf { comment != other.comment },
    "prisonId".takeIf { prisonId != other.prisonId },
    "status".takeIf { status != other.status },
  )
}

fun NomisImprisonmentStatus.toImprisonmentStatusDetails() = ImprisonmentStatusDetails(
  status = status.code,
  comment = comment,
  prisonId = prisonId,
)

fun DpsImprisonmentStatus.toImprisonmentStatusDetails() = ImprisonmentStatusDetails(
  status = status,
  comment = comment,
  prisonId = prisonId,
)
