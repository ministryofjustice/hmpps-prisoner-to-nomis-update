package uk.gov.justice.digital.hmpps.prisonertonomisupdate.staff

import com.microsoft.applicationinsights.TelemetryClient
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.readValue
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.TelemetryEnabled
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.track
import java.util.UUID

@Service
class StaffSynchronisationService(
  override val telemetryClient: TelemetryClient,
  private val dpsApiService: StaffDpsApiService,
  private val nomisApiService: StaffNomisApiService,
  private val jsonMapper: JsonMapper,
) : TelemetryEnabled {
  companion object {
    val log: Logger = LoggerFactory.getLogger(this::class.java)
  }

  suspend fun userCreated(event: StaffEvent) = notImplemented(event.additionalInformation.toTelemetry(), "staff-user-created")

  suspend fun usernameUpdated(event: StaffEvent) = notImplemented(event.additionalInformation.toTelemetry(), "staff-username-updated")

  suspend fun emailUpdated(event: StaffEvent) {
    val nomisStaffId = event.additionalInformation.legacyStaffId

    track("staff-email-updated", event.additionalInformation.toTelemetry()) {
      val dpsStaff = dpsApiService.getStaffOrNull(nomisStaffId)
        ?: throw IllegalStateException("Staff with nomisStaffId=$nomisStaffId not found in DPS")
      // TODO Check with DPS if the primary email is only ever  - so we are not
      // expecting another email (as nomis-prisoner-api only supports one email address per staff member)
      nomisApiService.updateEmail(nomisStaffId, dpsStaff.emails[0].email)
    }
  }

  suspend fun activeCaseloadUpdated(event: StaffEvent) = notImplemented(event.additionalInformation.toTelemetry(), "staff-active-caseload-updated")

  suspend fun accessibleCaseloadsUpdated(event: StaffEvent) = notImplemented(event.additionalInformation.toTelemetry(), "staff-accessible-caseloads-updated")

  suspend fun logonDateRecorded(event: StaffEvent) = notImplemented(event.additionalInformation.toTelemetry(), "staff-logon-date-recorded")

  private fun notImplemented(telemetry: Map<String, String>, telemetryName: String) {
    log.debug("Not yet implemented - {} - {}", telemetryName, telemetry)
    telemetryClient.trackEvent("$telemetryName-not-implemented", telemetry)
  }

  suspend fun accountLocked(event: StaffEvent) {
    val username = event.additionalInformation.username!!
    track("staff-account-locked", event.additionalInformation.toTelemetry()) {
      nomisApiService.lockStaffUser(username)
    }
  }

  suspend fun accountUnlocked(event: StaffEvent) {
    val username = event.additionalInformation.username!!
    track("staff-account-unlocked", event.additionalInformation.toTelemetry()) {
      nomisApiService.unlockStaffUser(username)
    }
  }

  private inline fun <reified T> String.fromJson(): T = jsonMapper.readValue(this)
}

data class StaffAdditionalInformation(
  val legacyStaffId: Long,
  val userId: UUID,
  val username: String? = null,
)

private fun StaffAdditionalInformation.toTelemetry() = mutableMapOf(
  "nomisStaffId" to legacyStaffId.toString(),
  "dpsStaffId" to userId.toString(),
).apply { username?.let { put("username", it) } }

data class StaffEvent(
  val eventType: String,
  val additionalInformation: StaffAdditionalInformation,
)
