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

  suspend fun usernameUpdated(event: StaffEvent) {
    val staffId = event.additionalInformation.legacyStaffId
    val dpsStaffId = event.additionalInformation.userId
    val username = event.additionalInformation.username
    val telemetry = mutableMapOf(
      "nomisStaffId" to staffId.toString(),
      "dpsStaffId" to dpsStaffId.toString(),
      "username" to username,
    )
    log.debug(
      "Not yet implemented - usernameUpdated - Synchronising staff username update for nomisStaffId: {}, dpsStaffId: {}, username: {}",
      staffId,
      dpsStaffId,
      username,
    )
    telemetryClient.trackEvent("staff-username-updated-not-implemented", telemetry)
  }

  suspend fun accountLocked(event: StaffEvent) {
    val staffId = event.additionalInformation.legacyStaffId
    val dpsStaffId = event.additionalInformation.userId
    val username = event.additionalInformation.username
    val telemetry = mutableMapOf(
      "nomisStaffId" to staffId.toString(),
      "dpsStaffId" to dpsStaffId.toString(),
      "username" to username,
    )
    track("staff-account-locked", telemetry) {
      nomisApiService.lockStaffUser(username)
    }
  }

  suspend fun accountUnlocked(event: StaffEvent) {
    val staffId = event.additionalInformation.legacyStaffId
    val dpsStaffId = event.additionalInformation.userId
    val username = event.additionalInformation.username
    val telemetry = mutableMapOf(
      "nomisStaffId" to staffId.toString(),
      "dpsStaffId" to dpsStaffId.toString(),
      "username" to username,
    )
    track("staff-account-unlocked", telemetry) {
      nomisApiService.unlockStaffUser(username)
    }
  }

  private inline fun <reified T> String.fromJson(): T = jsonMapper.readValue(this)
}

data class StaffAdditionalInformation(
  val legacyStaffId: Long,
  val userId: UUID,
  val username: String,
  // TODO do we need this override val source: String,
) // /: SourcedAdditionalData

data class StaffEvent(
  val eventType: String,
  val additionalInformation: StaffAdditionalInformation,
)
