package uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates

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
class CalculateReleaseDatesReconciliationService(
  private val telemetryClient: TelemetryClient,
  private val nomisPrisonerApi: NomisApiService,
  private val nomisApiService: CalculateReleaseDatesNomisApiService,
  private val dpsApiService: CalculateReleaseDatesApiService,
  @param:Value($$"${reports.calculate-release-dates.reconciliation.page-size}") private val pageSize: Int = 100,
  @param:Value($$"${reports.calculate-release-dates.reconciliation.thread-count}") private val threadCount: Int = 15,
) {
  private val names = ReconciliationNames("calculate-release-dates-reconciliation", "Calculate release dates")

  suspend fun generateReport(selection: PrisonerSelection) = PrisonerReconciliationReport(telemetryClient, nomisPrisonerApi, names, selection, pageSize, threadCount) { checkPrisonersMatch(it) }.run()

  suspend fun checkPrisonersMatch(offenderNo: String, suppressTelemetry: Boolean = false): List<MismatchedPrisonerSentenceCalculation> {
    val (nomisCalculations, dpsCalculations) = withContext(Dispatchers.Unconfined) {
      val nomis = async { nomisApiService.getOffenderSentenceCalculations(offenderNo) }
      val dps = async { dpsApiService.getLegacySentenceCalculations(offenderNo) }
      nomis.await().map { it.toSentenceCalculation() }.associateBy { it.nomisCalculationId } to
        dps.await().map { it.toSentenceCalculation() }.associateBy { it.nomisCalculationId }
    }

    return (nomisCalculations.keys + dpsCalculations.keys).sorted().mapNotNull { calculationId ->
      val nomis = nomisCalculations[calculationId]
      val dps = dpsCalculations[calculationId]
      val differences = if (nomis != null && dps != null) nomis.differencesFrom(dps) else emptyList()
      val reason = when {
        nomis == null -> "calculation-missing-from-nomis"
        dps == null -> "calculation-missing-from-dps"
        differences.isNotEmpty() -> "calculation-different"
        else -> null
      }
      reason?.let { MismatchedPrisonerSentenceCalculation(offenderNo, calculationId, it, differences, nomis, dps) }
    }.also { mismatches ->
      if (!suppressTelemetry) mismatches.forEach { it.trackTelemetry() }
    }
  }

  private fun MismatchedPrisonerSentenceCalculation.trackTelemetry() = telemetryClient.trackEvent(
    "${names.telemetryPrefix}-mismatch",
    mapOf(
      "offenderNo" to offenderNo,
      "nomisCalculationId" to nomisCalculationId.toString(),
      "reason" to reason,
      "differences" to differences.joinToString(),
    ),
    null,
  )
}

data class MismatchedPrisonerSentenceCalculation(
  val offenderNo: String,
  val nomisCalculationId: Long,
  val reason: String,
  val differences: List<String> = emptyList(),
  val nomis: SentenceCalculation? = null,
  val dps: SentenceCalculation? = null,
)
