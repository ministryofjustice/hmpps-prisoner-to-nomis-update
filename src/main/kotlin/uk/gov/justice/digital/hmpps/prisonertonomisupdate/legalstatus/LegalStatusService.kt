package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.microsoft.applicationinsights.TelemetryClient
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.readValue
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.model.ImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ImprisonmentStatusMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ImprisonmentStatusRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.CreateMappingRetryMessage
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.CreateMappingRetryable
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.synchronise
import java.util.UUID

@Service
class LegalStatusService(
  private val telemetryClient: TelemetryClient,
  private val dpsApiService: LegalStatusDpsApiService,
  private val nomisApiService: LegalStatusNomisApiService,
  private val mappingApiService: LegalStatusMappingApiService,
  private val retryQueueService: LegalStatusRetryQueueService,
  private val jsonMapper: JsonMapper,
) : CreateMappingRetryable {
  private companion object {
    val log: Logger = LoggerFactory.getLogger(this::class.java)
    const val TELEMETRY_PREFIX = "imprisonment-status"
  }

  suspend fun imprisonmentStatusCreated(event: ImprisonmentStatusEvent) {
    val dpsId = event.additionalInformation.imprisonmentStatusId
    val telemetry = event.asTelemetry()

    if (!event.wasRaisedInDps()) {
      telemetryClient.trackEvent("$TELEMETRY_PREFIX-create-ignored", telemetry)
      return
    }

    synchronise {
      name = TELEMETRY_PREFIX
      telemetryClient = this@LegalStatusService.telemetryClient
      retryQueueService = this@LegalStatusService.retryQueueService
      eventTelemetry = telemetry

      checkMappingDoesNotExist {
        mappingApiService.getMappingByDpsIdOrNull(dpsId)
      }
      transform {
        val dpsStatus = dpsApiService.getImprisonmentStatus(dpsId)
        val bookingId = nomisApiService.getLatestBookingId(dpsStatus.prisonNumber)
        val nomisStatus = nomisApiService.createImprisonmentStatus(bookingId, dpsStatus.toNomisRequest())
        ImprisonmentStatusMappingDto(
          dpsId = dpsId,
          nomisBookingId = nomisStatus.bookingId,
          nomisSequenceNumber = nomisStatus.sequence.toInt(),
          mappingType = ImprisonmentStatusMappingDto.MappingType.DPS_CREATED,
        )
      }
      saveMapping { mappingApiService.create(it) }
    }
  }

  suspend fun imprisonmentStatusUpdated(event: ImprisonmentStatusEvent) {
    val dpsId = event.additionalInformation.imprisonmentStatusId
    val telemetry = event.asTelemetry().toMutableMap()

    if (!event.wasRaisedInDps()) {
      telemetryClient.trackEvent("$TELEMETRY_PREFIX-update-ignored", telemetry)
      return
    }

    runCatching {
      val mapping = mappingApiService.getMappingByDpsIdOrNull(dpsId)
        ?: throw IllegalStateException("Tried to update an imprisonment status that has never been created")
      telemetry.addMapping(mapping)

      val dpsStatus = dpsApiService.getImprisonmentStatus(dpsId)
      nomisApiService.updateImprisonmentStatus(
        bookingId = mapping.nomisBookingId,
        sequence = mapping.nomisSequenceNumber.toLong(),
        request = dpsStatus.toNomisRequest(),
      )
      telemetryClient.trackEvent("$TELEMETRY_PREFIX-update-success", telemetry)
    }.onFailure { e ->
      telemetryClient.trackEvent("$TELEMETRY_PREFIX-update-failed", telemetry + ("reason" to (e.message ?: e.javaClass.name)))
      throw e
    }
  }

  suspend fun imprisonmentStatusDeleted(event: ImprisonmentStatusEvent) {
    val dpsId = event.additionalInformation.imprisonmentStatusId
    val telemetry = event.asTelemetry().toMutableMap()

    if (!event.wasRaisedInDps()) {
      telemetryClient.trackEvent("$TELEMETRY_PREFIX-delete-ignored", telemetry)
      return
    }

    runCatching {
      val mapping = mappingApiService.getMappingByDpsIdOrNull(dpsId)
      if (mapping == null) {
        telemetryClient.trackEvent("$TELEMETRY_PREFIX-delete-skipped", telemetry)
      } else {
        telemetry.addMapping(mapping)
        nomisApiService.deleteImprisonmentStatus(
          bookingId = mapping.nomisBookingId,
          sequence = mapping.nomisSequenceNumber.toLong(),
        )
        tryToDeleteMapping(dpsId)
        telemetryClient.trackEvent("$TELEMETRY_PREFIX-delete-success", telemetry)
      }
    }.onFailure { e ->
      telemetryClient.trackEvent("$TELEMETRY_PREFIX-delete-failed", telemetry + ("reason" to (e.message ?: e.javaClass.name)))
      throw e
    }
  }

  override suspend fun retryCreateMapping(message: String) {
    val (mapping, telemetryAttributes) = message.fromJson<CreateMappingRetryMessage<ImprisonmentStatusMappingDto>>()
    mappingApiService.create(mapping)
    telemetryClient.trackEvent("$TELEMETRY_PREFIX-mapping-create-success", telemetryAttributes)
  }

  private suspend fun tryToDeleteMapping(dpsId: UUID) = runCatching {
    mappingApiService.deleteByDpsId(dpsId)
  }.onFailure { e ->
    telemetryClient.trackEvent("$TELEMETRY_PREFIX-mapping-delete-failed", mapOf("dpsImprisonmentStatusId" to dpsId.toString()))
    log.warn("Unable to delete mapping for imprisonment status $dpsId. Please delete manually", e)
  }

  private inline fun <reified T> String.fromJson(): T = jsonMapper.readValue(this)
}

private fun ImprisonmentStatusEvent.wasRaisedInDps() = additionalInformation.source == "DPS"

private fun MutableMap<String, String>.addMapping(mapping: ImprisonmentStatusMappingDto) {
  put("nomisBookingId", mapping.nomisBookingId.toString())
  put("nomisSequenceNumber", mapping.nomisSequenceNumber.toString())
}

// DPS does not hold an effective date or active flag: the record's creation time is when it became effective,
// and DPS only records the current status so it is always the active one
private fun ImprisonmentStatusResponse.toNomisRequest() = ImprisonmentStatusRequest(
  statusCode = status,
  effectiveDateTime = createdAt,
  prisonId = prisonId,
  active = true,
  comment = comment,
)

private fun ImprisonmentStatusEvent.asTelemetry(): Map<String, String> = buildMap {
  put("dpsImprisonmentStatusId", additionalInformation.imprisonmentStatusId.toString())
  personReference?.findNomsNumber()?.let { put("offenderNo", it) }
  additionalInformation.source?.let { put("source", it) }
}
