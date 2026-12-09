package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.microsoft.applicationinsights.TelemetryClient
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent

@Service
class LegalStatusService(
  private val telemetryClient: TelemetryClient,
) {
  suspend fun imprisonmentStatusCreated(event: ImprisonmentStatusEvent) {
    telemetryClient.trackEvent("imprisonment-status-create-not-implemented", event.asTelemetry())
  }

  suspend fun imprisonmentStatusUpdated(event: ImprisonmentStatusEvent) {
    telemetryClient.trackEvent("imprisonment-status-update-not-implemented", event.asTelemetry())
  }

  suspend fun imprisonmentStatusDeleted(event: ImprisonmentStatusEvent) {
    telemetryClient.trackEvent("imprisonment-status-delete-not-implemented", event.asTelemetry())
  }
}

private fun ImprisonmentStatusEvent.asTelemetry(): Map<String, String> = buildMap {
  put("dpsImprisonmentStatusId", additionalInformation.imprisonmentStatusId.toString())
  personReference?.findNomsNumber()?.let { put("offenderNo", it) }
  additionalInformation.source?.let { put("source", it) }
}
