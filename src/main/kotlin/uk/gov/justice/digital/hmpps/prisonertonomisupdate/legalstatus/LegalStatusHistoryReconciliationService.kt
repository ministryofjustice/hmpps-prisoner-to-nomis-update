package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.microsoft.applicationinsights.TelemetryClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerReconciliationReport
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection.ALL_PRISONERS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.ReconciliationNames
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.NomisApiService

@Service
class LegalStatusHistoryReconciliationService(
  private val telemetryClient: TelemetryClient,
  private val nomisPrisonerApi: NomisApiService,
  private val nomisApiService: LegalStatusNomisApiService,
  private val dpsApiService: LegalStatusDpsApiService,
  @param:Value($$"${reports.legal-status-history.reconciliation.page-size}") private val pageSize: Int = 100,
  @param:Value($$"${reports.legal-status-history.reconciliation.thread-count}") private val threadCount: Int = 15,
) {
  private val names = ReconciliationNames("legal-status-history-reconciliation", "Legal status history")

  suspend fun generateReport() = PrisonerReconciliationReport(telemetryClient, nomisPrisonerApi, names, ALL_PRISONERS, pageSize, threadCount) { checkPrisonersMatch(it) }.run()

  suspend fun checkPrisonersMatch(offenderNo: String, suppressTelemetry: Boolean = false): List<MismatchedLegalStatusHistory> {
    // there is no shared key so records are matched on their position when both histories are ordered by creation time
    val (nomisHistory, dpsHistory) = withContext(Dispatchers.Unconfined) {
      val nomis = async { nomisApiService.getImprisonmentStatuses(offenderNo) }
      val dps = async { dpsApiService.getImprisonmentStatuses(offenderNo) }
      nomis.await().sortedBy { it.createdAt }.map { it.toImprisonmentStatusDetails() } to
        dps.await().sortedBy { it.createdAt }.map { it.toImprisonmentStatusDetails() }
    }

    val mismatches = if (nomisHistory.size != dpsHistory.size) {
      listOf(
        MismatchedLegalStatusHistory(
          offenderNo = offenderNo,
          reason = "imprisonment-status-count-different",
          nomisCount = nomisHistory.size,
          dpsCount = dpsHistory.size,
        ),
      )
    } else {
      nomisHistory.zip(dpsHistory).mapIndexedNotNull { index, (nomis, dps) ->
        nomis.differencesFrom(dps).takeIf { it.isNotEmpty() }?.let { differences ->
          MismatchedLegalStatusHistory(
            offenderNo = offenderNo,
            reason = "imprisonment-status-different",
            nomisCount = nomisHistory.size,
            dpsCount = dpsHistory.size,
            index = index,
            differences = differences,
            nomis = nomis,
            dps = dps,
          )
        }
      }
    }

    return mismatches.also { if (!suppressTelemetry) it.forEach { mismatch -> mismatch.trackTelemetry() } }
  }

  private fun MismatchedLegalStatusHistory.trackTelemetry() = telemetryClient.trackEvent(
    "${names.telemetryPrefix}-mismatch",
    buildMap {
      put("offenderNo", offenderNo)
      put("reason", reason)
      put("nomisCount", nomisCount.toString())
      put("dpsCount", dpsCount.toString())
      index?.let { put("index", it.toString()) }
      if (differences.isNotEmpty()) put("differences", differences.joinToString())
    },
    null,
  )
}

data class MismatchedLegalStatusHistory(
  val offenderNo: String,
  val reason: String,
  val nomisCount: Int,
  val dpsCount: Int,
  val index: Int? = null,
  val differences: List<String> = emptyList(),
  val nomis: ImprisonmentStatusDetails? = null,
  val dps: ImprisonmentStatusDetails? = null,
)
