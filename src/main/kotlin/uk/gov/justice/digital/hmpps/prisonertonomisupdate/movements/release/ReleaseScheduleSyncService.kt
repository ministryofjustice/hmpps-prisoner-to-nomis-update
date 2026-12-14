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

    val log: Logger = LoggerFactory.getLogger(this::class.java)
  }

  suspend fun releaseScheduleChanged(event: ReleaseScheduleEvent) {
    val prisonerNumber = event.personReference.prisonerNumber()
    val dpsReleaseId = event.additionalInformation.id
    val telemetryMap = mutableMapOf(
      "offenderNo" to prisonerNumber,
      "dpsReleaseId" to dpsReleaseId.toString(),
    )

    runCatching {
      // TODO SDIT-4541 update NOMIS when a mapping already exists
      mappingApi.getReleaseDetailsMapping(dpsReleaseId)
        ?.also { throw ReleaseScheduleSyncException("Release schedule mapping already exists for $dpsReleaseId") }
      val dps = dpsApi.getRelease(dpsReleaseId)
      val nomis = nomisApi.upsertReleaseDetails(prisonerNumber, dps.toNomisUpsertRequest())
        .also { telemetryMap["bookingId"] = it.bookingId.toString() }

      createReleaseScheduleMapping(nomis.bookingId, dpsReleaseId, telemetryMap)
    }
      .onFailure {
        telemetryMap["error"] = it.message ?: "Unknown error"
        telemetryClient.trackEvent("$TELEMETRY_KEY_CREATE-error", telemetryMap)
        throw it
      }
  }

  private suspend fun createReleaseScheduleMapping(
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
      { createReleaseScheduleMapping(it, telemetryMap) },
      telemetryMap,
      retryQueueService,
      RELEASE_SCHEDULE.entityName,
      log,
      failureSuffix = "error",
      failureReasonKey = "error",
    )
  }

  suspend fun createReleaseScheduleMapping(message: CreateMappingRetryMessage<ReleaseDetailsMappingDto>) {
    createReleaseScheduleMapping(message.mapping, message.telemetryAttributes)
  }

  suspend fun createReleaseScheduleMapping(mapping: ReleaseDetailsMappingDto, telemetry: Map<String, String>) {
    mappingApi.upsertReleaseDetailsMapping(mapping).also {
      telemetryClient.trackEvent("$TELEMETRY_KEY_CREATE-success", telemetry)
    }
  }
}

private fun SyncReleaseResponse.toNomisUpsertRequest() = UpsertReleaseDetails(
  releaseDate = release.releaseDate,
  movementReasonCode = release.reasonCode,
  comment = release.comments,
  verified = release.verified,
  eventStatus = requireNotNull(release.statusCode) { "Release ${release.dpsId} has no status code" },
  username = username,
)

class ReleaseScheduleSyncException(message: String) : RuntimeException(message)
