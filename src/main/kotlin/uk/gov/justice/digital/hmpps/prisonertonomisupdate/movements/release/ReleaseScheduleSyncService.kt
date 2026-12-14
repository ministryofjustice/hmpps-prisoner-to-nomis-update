package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.microsoft.applicationinsights.TelemetryClient
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleRetryService.Companion.MappingTypes.RELEASE_SCHEDULE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpsertReleaseDetails
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.SyncReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.CreateMappingRetryMessage
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.TelemetryEnabled
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.createMapping
import java.util.UUID

@Service
class ReleaseScheduleSyncService(
  private val mappingApi: ReleaseScheduleMappingApiService,
  private val dpsApi: ReleaseScheduleDpsApiService,
  private val nomisApi: ReleaseScheduleNomisApiService,
  private val retryQueueService: ReleaseScheduleRetryQueueService,
  override val telemetryClient: TelemetryClient,
) : TelemetryEnabled {
  companion object {
    private const val TELEMETRY_KEY = "release-schedule"
    private const val TELEMETRY_KEY_CREATE = "$TELEMETRY_KEY-create"
    private const val TELEMETRY_KEY_UPDATE = "$TELEMETRY_KEY-update"

    val log: Logger = LoggerFactory.getLogger(this::class.java)
  }

  suspend fun releaseScheduleChanged(event: ReleaseScheduleEvent) {
    val prisonerNumber = event.personReference.prisonerNumber()
    val dpsReleaseId = event.additionalInformation.id
    val telemetryMap = mutableMapOf(
      "offenderNo" to prisonerNumber,
      "dpsReleaseId" to dpsReleaseId.toString(),
    )
    if (event.additionalInformation.source != "DPS") {
      telemetryClient.trackEvent("release-schedule-ignored", telemetryMap)
      return
    }
    var telemetryKey = TELEMETRY_KEY_CREATE

    runCatching {
      val existingMapping = mappingApi.getReleaseDetailsMapping(dpsReleaseId)
      if (existingMapping != null) {
        telemetryKey = TELEMETRY_KEY_UPDATE
      }
      val dps = dpsApi.getRelease(dpsReleaseId)
      val nomis = nomisApi.upsertReleaseDetails(prisonerNumber, dps.toNomisUpsertRequest(existingMapping?.nomisBookingId))
        .also { telemetryMap["bookingId"] = it.bookingId.toString() }

      if (existingMapping == null) {
        upsertReleaseScheduleMapping(nomis.bookingId, dpsReleaseId, telemetryMap)
      } else {
        telemetryClient.trackEvent("$telemetryKey-success", telemetryMap)
      }
    }
      .onFailure {
        telemetryMap["error"] = it.message ?: "Unknown error"
        telemetryClient.trackEvent("$telemetryKey-error", telemetryMap)
        throw it
      }
  }

  private suspend fun upsertReleaseScheduleMapping(
    bookingId: Long,
    dpsReleaseId: UUID,
    telemetryMap: MutableMap<String, String>,
  ) = ReleaseDetailsMappingDto(
    nomisBookingId = bookingId,
    dpsId = dpsReleaseId,
    mappingType = ReleaseDetailsMappingDto.MappingType.DPS_CREATED,
  ).also {
    createMapping(
      it,
      telemetryClient,
      { upsertReleaseScheduleMapping(it, telemetryMap) },
      telemetryMap,
      retryQueueService,
      RELEASE_SCHEDULE.entityName,
      log,
      failureSuffix = "error",
      failureReasonKey = "error",
    )
  }

  suspend fun upsertReleaseScheduleMapping(message: CreateMappingRetryMessage<ReleaseDetailsMappingDto>) {
    upsertReleaseScheduleMapping(message.mapping, message.telemetryAttributes)
  }

  suspend fun upsertReleaseScheduleMapping(mapping: ReleaseDetailsMappingDto, telemetry: Map<String, String>) {
    mappingApi.upsertReleaseDetailsMapping(mapping).also {
      telemetryClient.trackEvent("$TELEMETRY_KEY_CREATE-success", telemetry)
    }
  }
}

private fun SyncReleaseResponse.toNomisUpsertRequest(bookingId: Long?) = UpsertReleaseDetails(
  bookingId = bookingId,
  releaseDate = release.releaseDate,
  movementReasonCode = release.reasonCode,
  comment = release.comments,
  verified = release.verified,
  eventStatus = requireNotNull(release.statusCode) { "Release ${release.dpsId} has no status code" },
  username = username,
)
