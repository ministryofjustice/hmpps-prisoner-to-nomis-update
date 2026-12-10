package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.microsoft.applicationinsights.TelemetryClient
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
  @param:Value($$"${reports.legal-status-history.reconciliation.page-size}") private val pageSize: Int = 100,
  @param:Value($$"${reports.legal-status-history.reconciliation.thread-count}") private val threadCount: Int = 15,
) {
  private val names = ReconciliationNames("legal-status-history-reconciliation", "Legal status history")

  suspend fun generateReport() = PrisonerReconciliationReport(telemetryClient, nomisPrisonerApi, names, ALL_PRISONERS, pageSize, threadCount) { checkPrisonersMatch(it) }.run()

  // TODO: compare NOMIS and DPS imprisonment status history for the prisoner
  @Suppress("UNUSED_PARAMETER")
  suspend fun checkPrisonersMatch(offenderNo: String, suppressTelemetry: Boolean = false): List<MismatchedLegalStatusHistory> = emptyList()
}

data class MismatchedLegalStatusHistory(
  val offenderNo: String,
)
