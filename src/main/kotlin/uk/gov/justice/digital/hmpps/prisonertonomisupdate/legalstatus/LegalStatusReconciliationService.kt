package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.microsoft.applicationinsights.TelemetryClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerReconciliationReport
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.ReconciliationNames
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.NomisApiService

@Service
class LegalStatusReconciliationService(
  private val telemetryClient: TelemetryClient,
  private val nomisPrisonerApi: NomisApiService,
  private val nomisApiService: LegalStatusNomisApiService,
  private val dpsApiService: LegalStatusDpsApiService,
  @param:Value($$"${reports.legal-status.reconciliation.page-size}") private val pageSize: Int = 100,
  @param:Value($$"${reports.legal-status.reconciliation.thread-count}") private val threadCount: Int = 15,
) {
  private val names = ReconciliationNames("legal-status-reconciliation", "Legal status")

  suspend fun generateReport(selection: PrisonerSelection) = PrisonerReconciliationReport(telemetryClient, nomisPrisonerApi, names, selection, pageSize, threadCount) { checkPrisonersMatch(it) }.run()

  suspend fun checkPrisonersMatch(offenderNo: String, suppressTelemetry: Boolean = false): List<MismatchedLegalStatus> {
    val (nomis, dps) = withContext(Dispatchers.Unconfined) {
      val nomis = async { nomisApiService.getLatestImprisonmentStatus(offenderNo) }
      val dps = async { dpsApiService.getLatestImprisonmentStatus(offenderNo) }
      nomis.await()?.toImprisonmentStatusDetails() to dps.await()?.toImprisonmentStatusDetails()
    }

    val differences = if (nomis != null && dps != null) nomis.differencesFrom(dps) else emptyList()
    val reason = when {
      nomis == null && dps == null -> null
      nomis == null -> "imprisonment-status-missing-from-nomis"
      dps == null -> "imprisonment-status-missing-from-dps"
      differences.isNotEmpty() -> "imprisonment-status-different"
      else -> null
    }

    return listOfNotNull(reason?.let { MismatchedLegalStatus(offenderNo, it, differences, nomis, dps) })
      .also { mismatches -> if (!suppressTelemetry) mismatches.forEach { it.trackTelemetry() } }
  }

  private fun MismatchedLegalStatus.trackTelemetry() = telemetryClient.trackEvent(
    "${names.telemetryPrefix}-mismatch",
    mapOf(
      "offenderNo" to offenderNo,
      "reason" to reason,
      "differences" to differences.joinToString(),
    ),
    null,
  )
}

data class MismatchedLegalStatus(
  val offenderNo: String,
  val reason: String,
  val differences: List<String> = emptyList(),
  val nomis: ImprisonmentStatusDetails? = null,
  val dps: ImprisonmentStatusDetails? = null,
)
