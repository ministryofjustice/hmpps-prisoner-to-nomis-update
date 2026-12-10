package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.microsoft.applicationinsights.TelemetryClient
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
  @param:Value($$"${reports.legal-status.reconciliation.page-size}") private val pageSize: Int = 100,
  @param:Value($$"${reports.legal-status.reconciliation.thread-count}") private val threadCount: Int = 15,
) {
  private val names = ReconciliationNames("legal-status-reconciliation", "Legal status")

  suspend fun generateReport(selection: PrisonerSelection) = PrisonerReconciliationReport(telemetryClient, nomisPrisonerApi, names, selection, pageSize, threadCount) { checkPrisonersMatch(it) }.run()

  // TODO: compare NOMIS and DPS legal statuses for the prisoner
  @Suppress("UNUSED_PARAMETER")
  suspend fun checkPrisonersMatch(offenderNo: String, suppressTelemetry: Boolean = false): List<MismatchedLegalStatus> = emptyList()
}

data class MismatchedLegalStatus(
  val offenderNo: String,
)
