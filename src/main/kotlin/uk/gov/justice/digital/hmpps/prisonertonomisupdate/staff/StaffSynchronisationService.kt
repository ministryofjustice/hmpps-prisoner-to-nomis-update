package uk.gov.justice.digital.hmpps.prisonertonomisupdate.staff

import com.microsoft.applicationinsights.TelemetryClient
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.TelemetryEnabled
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.track
import java.util.UUID

@Service
class StaffSynchronisationService(
  override val telemetryClient: TelemetryClient,
  private val dpsApiService: StaffDpsApiService,
  private val nomisApiService: StaffNomisApiService,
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

  suspend fun activeCaseloadUpdated(event: StaffEvent) {
    val nomisStaffId = event.additionalInformation.legacyStaffId
    val username = event.additionalInformation.username!!
    val telemetry = event.additionalInformation.toTelemetry()

    track("staff-active-caseload-updated", telemetry) {
      val dpsStaff = dpsApiService.getStaffOrNull(nomisStaffId)
        ?: throw IllegalStateException("Staff with nomisStaffId=$nomisStaffId not found in DPS")
      val account = dpsStaff.accounts.find { it.username == username }
        ?: throw IllegalStateException("Account $username not found in DPS for nomisStaffId=$nomisStaffId")
      // TODO confirm whether DPS can clear the active caseload - nomis-user-roles endpoint requires one to be set
      val activeCaseloadId = account.activeCaseloadId
        ?: throw IllegalStateException("No active caseload set in DPS for account $username")

      telemetry["activeCaseloadId"] = activeCaseloadId
      nomisApiService.updateActiveCaseload(username, activeCaseloadId)
    }
  }

  suspend fun accessibleCaseloadsUpdated(event: StaffEvent) = notImplemented(event.additionalInformation.toTelemetry(), "staff-accessible-caseloads-updated")

  suspend fun logonDateRecorded(event: StaffEvent) {
    val username = event.additionalInformation.username!!
    track("staff-logon-date-recorded", event.additionalInformation.toTelemetry()) {
      nomisApiService.updateLastLogonDate(username)
    }
  }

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
