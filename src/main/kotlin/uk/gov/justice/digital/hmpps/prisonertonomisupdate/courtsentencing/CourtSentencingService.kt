package uk.gov.justice.digital.hmpps.prisonertonomisupdate.courtsentencing

import com.microsoft.applicationinsights.TelemetryClient
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.readValue
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.court.sentencing.model.CaseReferenceLegacyData
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.court.sentencing.model.LegacyCharge
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.court.sentencing.model.LegacyCourtAppearance
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.court.sentencing.model.LegacyCourtCase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.court.sentencing.model.LegacyPeriodLength
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.court.sentencing.model.LegacyRecall
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.court.sentencing.model.LegacySearchSentence
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.court.sentencing.model.LegacySentence
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.ParentEntityNotFoundRetry
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtAppearanceMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtAppearanceRecallMappingsDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtCaseAllMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtCaseBatchMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtCaseBatchUpdateAndCreateMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtCaseBatchUpdateMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtCaseBatchUpdateMappingResponseDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtCaseMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtChargeBatchUpdateMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtChargeMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtChargeNomisIdDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtSentenceIdPair
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CourtSentenceTermIdPair
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.SentenceMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.SentenceTermId
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.SentenceTermMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.SimpleCourtSentencingIdPair
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.BookingCourtCaseCloneResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CaseIdentifier
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CaseIdentifierRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ConvertToRecallRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ConvertToRecallResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CourtAppearanceRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CourtEventChargeRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateCourtAppearanceResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateCourtCaseRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateOrUpdateSentenceRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.DeleteRecallRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderChargeIdResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderChargeRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.RecallRelatedSentenceDetails
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ReturnToCustodyRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.RevertRecallRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.SentenceId
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.SentenceTermRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateCourtCaseRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateRecallRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.AwaitParentEntityRetry
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.CreateMappingRetryMessage
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.CreateMappingRetryable
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.CreatingSystem
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.PersonReferenceList
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.QueueService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.TelemetryEnabled
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.createMapping
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.synchronise
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.track
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.tryFetchParent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.tryUpdate
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.*

typealias MappingSentenceId = uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.SentenceId

@Service
class CourtSentencingService(
  private val courtSentencingApiService: CourtSentencingApiService,
  private val nomisApiService: CourtSentencingNomisApiService,
  private val courtCaseMappingService: CourtSentencingMappingService,
  private val courtSentencingRetryQueueService: CourtSentencingRetryQueueService,
  override val telemetryClient: TelemetryClient,
  private val jsonMapper: JsonMapper,
  private val queueService: QueueService,
  private val recallMappingAndDPSSynchronisationHandler: RecallMappingAndDPSSynchronisationHandler,
) : CreateMappingRetryable,
  TelemetryEnabled {

  private companion object {
    val log: Logger = LoggerFactory.getLogger(this::class.java)
  }

  enum class EntityType(val displayName: String) {
    COURT_CASE("court-case"),
    COURT_APPEARANCE("court-appearance"),
    COURT_APPEARANCE_RECALL("court-appearance-recall"),
    COURT_APPEARANCE_RECALL_UPDATE("court-appearance-recall-update"),
    COURT_APPEARANCE_COURT_CHARGE("court-appearance-court-charge"),
    COURT_CHARGE("charge"),
    SENTENCE("sentence"),
    SENTENCE_DELETED("sentence-deleted"),
    SENTENCE_TERM("sentence-term"),
    SENTENCE_TERM_DELETED("sentence-term-deleted"),
    COURT_CASE_CLONE("court-case-clone"),
  }

  suspend fun createCourtCase(createEvent: CourtCaseCreatedEvent) {
    val courtCaseId = createEvent.additionalInformation.courtCaseId
    val source = createEvent.additionalInformation.source
    val offenderNo: String = eventOffenderNo(createEvent.personReference)
    val telemetryMap = createEvent.asTelemetry()
    if (isDpsCreated(source)) {
      synchronise {
        name = EntityType.COURT_CASE.displayName
        telemetryClient = this@CourtSentencingService.telemetryClient
        retryQueueService = courtSentencingRetryQueueService
        eventTelemetry = telemetryMap

        checkMappingDoesNotExist {
          courtCaseMappingService.getMappingGivenCourtCaseIdOrNull(courtCaseId)
        }

        transform {
          val courtCase = courtSentencingApiService.getCourtCase(courtCaseId)
          telemetryMap["offenderNo"] = offenderNo
          val nomisResponse =
            nomisApiService.createCourtCase(offenderNo, courtCase.toNomisCourtCase())

          queueService.sendMessageTrackOnFailure(
            queueId = "fromnomiscourtsentencing",
            eventType = "courtsentencing.resync.case",
            message = OffenderCaseResynchronisationEvent(
              offenderNo = offenderNo,
              caseId = nomisResponse.id,
              dpsCaseUuid = courtCaseId,
            ),
          )

          CourtCaseAllMappingDto(
            nomisCourtCaseId = nomisResponse.id,
            dpsCourtCaseId = courtCaseId,
            courtCharges = emptyList(),
            courtAppearances = emptyList(),
            sentences = emptyList(),
          )
        }
        saveMapping { courtCaseMappingService.createMapping(it) }
      }
    } else {
      telemetryMap["reason"] = "Court case created in NOMIS"
      telemetryClient.trackEvent(
        "court-case-create-ignored",
        telemetryMap,
        null,
      )
    }
  }

  suspend fun updateCourtCase(createEvent: CourtCaseCreatedEvent) {
    val source = createEvent.additionalInformation.source
    val courtCaseId = createEvent.additionalInformation.courtCaseId
    val offenderNo: String = eventOffenderNo(createEvent.personReference)
    val telemetryMap = createEvent.asTelemetry()
    if (isDpsCreated(source)) {
      track("court-case-updated", telemetryMap) {
        courtSentencingApiService.getCourtCaseOrNull(id = courtCaseId)
          ?.also { dpsCourtCase ->

            val courtCaseMapping = retrieveParentCaseMapping(courtCaseId)
            telemetryMap["nomisCourtCaseId"] = courtCaseMapping.nomisCourtCaseId.toString()
            telemetryMap["dpsActive"] = dpsCourtCase.active.toString()

            nomisApiService.updateCourtCase(
              offenderNo = offenderNo,
              courtCaseId = courtCaseMapping.nomisCourtCaseId,
              request = dpsCourtCase.toNomisUpdateCourtCase(),
            )
          } ?: run {
          telemetryMap["reason"] = "DPS case $courtCaseId does not exist in RaS"
          telemetryClient.trackEvent("court-case-updated-ignored", telemetryMap, null)
        }
      }
    } else {
      telemetryMap["reason"] = "Court case updated in NOMIS"
      telemetryClient.trackEvent("court-case-updated-ignored", telemetryMap, null)
    }
  }

  private fun isDpsCreated(source: String) = source != CreatingSystem.NOMIS.name

  // also includes adding any charges that are associated with the appearance
  suspend fun createCourtAppearance(createEvent: CourtAppearanceCreatedEvent, forceClone: Boolean = false, forcePreventClone: Boolean = false) {
    val dpsCourtCaseId = createEvent.additionalInformation.courtCaseId
    val source = createEvent.additionalInformation.source
    val dpsCourtAppearanceId = createEvent.additionalInformation.courtAppearanceId
    val offenderNo: String = eventOffenderNo(createEvent.personReference)
    val telemetryMap = createEvent.asTelemetry()
    if (isDpsCreated(source)) {
      synchronise {
        name = EntityType.COURT_APPEARANCE.displayName
        telemetryClient = this@CourtSentencingService.telemetryClient
        retryQueueService = courtSentencingRetryQueueService
        eventTelemetry = telemetryMap

        checkMappingDoesNotExist {
          courtCaseMappingService.getMappingGivenCourtAppearanceIdOrNull(dpsCourtAppearanceId)
        }

        transform {
          val courtCaseMapping = tryFetchParent(message = "Missing DPS Case: $dpsCourtCaseId") {
            courtCaseMappingService.getMappingGivenCourtCaseIdOrNull(dpsCourtCaseId = dpsCourtCaseId)
          }
          telemetryMap["nomisCourtCaseId"] = courtCaseMapping.nomisCourtCaseId.toString()

          val courtAppearance = courtSentencingApiService.getCourtAppearance(dpsCourtAppearanceId)
          courtAppearance.nomisOutcomeCode.let { telemetryMap["nomisOutcomeCode"] = it.toString() }
          telemetryMap["nextAppearanceDate"] = courtAppearance.nextCourtAppearance?.appearanceDate.asStringOrBlank()

          val courtEventChargesToUpdate: MutableList<Long> = mutableListOf()
          val courtEventChargesToUpdateWithOutcomes: MutableList<CourtEventChargeRequest> = mutableListOf()
          courtAppearance.charges.forEach { charge ->
            val courtChargeMapping = tryFetchParent(message = "Missing DPS charge: ${charge.lifetimeUuid}") {
              courtCaseMappingService.getMappingGivenCourtChargeIdOrNull(charge.lifetimeUuid.toString())
            }
            courtEventChargesToUpdate.add(courtChargeMapping.nomisCourtChargeId)
            courtEventChargesToUpdateWithOutcomes.add(charge.toNomisCourtEventCharge(courtChargeMapping.nomisCourtChargeId))
          }
          telemetryMap["courtEventCharges"] = courtEventChargesToUpdate.toString()
          telemetryMap["courtEventChargesWithOutcomes"] = courtEventChargesToUpdateWithOutcomes.toString()

          tryUpdate {
            nomisApiService.createCourtAppearance(
              offenderNo,
              courtCaseMapping.nomisCourtCaseId,
              courtAppearance.toNomisCourtAppearance(
                courtEventChargesWithOutcomes = courtEventChargesToUpdateWithOutcomes,
                isOnFutureCourtAppearance = createEvent.additionalInformation.isOnFutureCourtAppearance,
                forceClone = forceClone,
                forcePreventClone = forcePreventClone,
              ),
            )
          }.also { response ->
            telemetryMap["nomisCourtAppearanceId"] = response.id.toString()
          }.toCourtCaseBatchMappingDto(dpsCourtAppearanceId = dpsCourtAppearanceId, offenderNo = offenderNo)
        }
        saveMapping {
          createAppearanceMappingsAndNotifyClonedCases(
            mappingsWrapper = it,
            offenderNo = offenderNo,
            telemetry = telemetryMap,
          )
        }
      }
    } else {
      telemetryMap["reason"] = "Court appearance created in NOMIS"
      telemetryClient.trackEvent(
        "court-appearance-create-ignored",
        telemetryMap,
        null,
      )
    }
  }

  private suspend fun CreateCourtAppearanceResponse.toCourtCaseBatchMappingDto(
    dpsCourtAppearanceId: String,
    offenderNo: String,
  ): CourtCaseBatchUpdateAndCreateMappingsWrapper = CourtCaseBatchUpdateAndCreateMappingsWrapper(
    mappings =
    CourtCaseBatchUpdateAndCreateMappingDto(
      mappingsToCreate = CourtCaseBatchMappingDto(
        courtAppearances = listOf(
          CourtAppearanceMappingDto(
            dpsCourtAppearanceId = dpsCourtAppearanceId,
            nomisCourtAppearanceId = this.id,
          ),
        ),
        courtCases = emptyList(),
        courtCharges = emptyList(),
        sentences = emptyList(),
        sentenceTerms = emptyList(),
        mappingType = CourtCaseBatchMappingDto.MappingType.DPS_CREATED,
      ),
      mappingsToUpdate = CourtCaseBatchUpdateMappingDto(
        courtCases = clonedCourtCases.toCourtCases(),
        courtAppearances = clonedCourtCases.toCourtAppearances(),
        courtCharges = clonedCourtCases.toCourtCharges(),
        sentences = clonedCourtCases.toSentences(),
        sentenceTerms = clonedCourtCases.toSentenceTerms(),
      ),
    ),
    offenderNo = offenderNo,
    clonedClonedCourtCaseDetails = clonedCourtCases?.toClonedCourtCaseDetails(),
  )

  private suspend fun OffenderChargeIdResponse.toCourtCaseBatchMappingDto(
    dpsChargeId: String,
    offenderNo: String,
  ): CourtCaseBatchUpdateAndCreateMappingsWrapper = CourtCaseBatchUpdateAndCreateMappingsWrapper(
    mappings =
    CourtCaseBatchUpdateAndCreateMappingDto(
      mappingsToCreate = CourtCaseBatchMappingDto(
        courtAppearances = emptyList(),
        courtCases = emptyList(),
        courtCharges = listOf(
          CourtChargeMappingDto(
            dpsCourtChargeId = dpsChargeId,
            nomisCourtChargeId = this.offenderChargeId,
          ),
        ),
        sentences = emptyList(),
        sentenceTerms = emptyList(),
        mappingType = CourtCaseBatchMappingDto.MappingType.DPS_CREATED,
      ),
      mappingsToUpdate = CourtCaseBatchUpdateMappingDto(
        courtCases = clonedCourtCases.toCourtCases(),
        courtAppearances = clonedCourtCases.toCourtAppearances(),
        courtCharges = clonedCourtCases.toCourtCharges(),
        sentences = clonedCourtCases.toSentences(),
        sentenceTerms = clonedCourtCases.toSentenceTerms(),
      ),
    ),
    offenderNo = offenderNo,
    clonedClonedCourtCaseDetails = clonedCourtCases?.toClonedCourtCaseDetails(),
  )

  private suspend fun ConvertToRecallResponse.toCourtCaseBatchMappingDto(
    dpsRecallId: String,
    offenderNo: String,
  ): RecallAppearanceAndCreateMappingsWrapper = RecallAppearanceAndCreateMappingsWrapper(
    mappings = CourtAppearanceRecallMappingsDto(
      nomisCourtAppearanceIds = this.courtEventIds,
      dpsRecallId = dpsRecallId,
      mappingsToUpdate = CourtCaseBatchUpdateMappingDto(
        courtCases = clonedCourtCases.toCourtCases(),
        courtAppearances = clonedCourtCases.toCourtAppearances(),
        courtCharges = clonedCourtCases.toCourtCharges(),
        sentences = clonedCourtCases.toSentences(),
        sentenceTerms = clonedCourtCases.toSentenceTerms(),
      ),
    ),
    sentenceAdjustmentsActivated = this.sentenceAdjustmentsActivated,
    offenderNo = offenderNo,
    clonedClonedCourtCaseDetails = this.clonedCourtCases?.toClonedCourtCaseDetails(),
  )

  suspend fun deleteCourtCase(caseEvent: CourtCaseCreatedEvent) {
    val dpsCaseId = caseEvent.additionalInformation.courtCaseId
    val offenderNo = caseEvent.personReference.identifiers.first { it.type == "NOMS" }.value
    val telemetryMap = mutableMapOf(
      "dpsCourtCaseId" to dpsCaseId,
      "offenderNo" to offenderNo,
    )
    if (isDpsCreated(caseEvent.additionalInformation.source)) {
      runCatching {
        courtCaseMappingService.getMappingGivenCourtCaseIdOrNull(dpsCaseId)?.also { mapping ->
          telemetryMap["nomisCourtCaseId"] = mapping.nomisCourtCaseId.toString()
          nomisApiService.deleteCourtCase(offenderNo = offenderNo, nomisCourtCaseId = mapping.nomisCourtCaseId)
          tryToDeleteMapping(dpsCaseId)
          telemetryClient.trackEvent("court-case-deleted-success", telemetryMap)
        } ?: also {
          telemetryClient.trackEvent("court-case-deleted-skipped", telemetryMap)
        }
      }.onFailure { e ->
        telemetryClient.trackEvent("court-case-deleted-failed", telemetryMap)
        throw e
      }
    } else {
      telemetryClient.trackEvent("court-case-deleted-ignored", telemetryMap)
    }
  }

  suspend fun deleteCourtAppearance(createdEvent: CourtAppearanceCreatedEvent) {
    val dpsAppearanceId = createdEvent.additionalInformation.courtAppearanceId
    val dpsCaseId = createdEvent.additionalInformation.courtCaseId
    val offenderNo = eventOffenderNo(createdEvent.personReference)
    val telemetryMap = createdEvent.asTelemetry()
    if (isDpsCreated(createdEvent.additionalInformation.source)) {
      runCatching {
        courtCaseMappingService.getMappingGivenCourtCaseIdOrNull(dpsCaseId)?.also { mapping ->
          telemetryMap["nomisCourtCaseId"] = mapping.nomisCourtCaseId.toString()
          courtCaseMappingService.getMappingGivenCourtAppearanceIdOrNull(dpsAppearanceId)?.also { appearanceMapping ->
            telemetryMap["nomisCourtAppearanceId"] = appearanceMapping.nomisCourtAppearanceId.toString()
            nomisApiService.deleteCourtAppearance(
              offenderNo = offenderNo,
              nomisCourtCaseId = mapping.nomisCourtCaseId,
              nomisEventId = appearanceMapping.nomisCourtAppearanceId,
            )
            tryToDeleteCourtAppearanceMapping(dpsAppearanceId)
            telemetryClient.trackEvent("court-appearance-deleted-success", telemetryMap)
          } ?: also {
            telemetryClient.trackEvent("court-appearance-deleted-skipped", telemetryMap)
          }
        } ?: also {
          telemetryClient.trackEvent("court-appearance-deleted-skipped", telemetryMap)
        }
      }.onFailure { e ->
        telemetryClient.trackEvent("court-appearance-deleted-failed", telemetryMap)
        throw e
      }
    } else {
      telemetryClient.trackEvent("court-appearance-deleted-ignored", telemetryMap)
    }
  }

  private suspend fun tryToDeleteMapping(dpsCaseId: String) = runCatching {
    courtCaseMappingService.deleteByDpsId(dpsCaseId)
  }.onFailure { e ->
    telemetryClient.trackEvent("court-case-mapping-deleted-failed", mapOf("dpsCourtCaseId" to dpsCaseId))
    log.warn("Unable to delete mapping for Court Case $dpsCaseId. Please delete manually", e)
  }

  private suspend fun tryToDeleteRecallMapping(dpsRecallId: String) = runCatching {
    courtCaseMappingService.deleteAppearanceRecallMappings(dpsRecallId)
  }.onFailure { e ->
    telemetryClient.trackEvent("recall-appearance-deleted-failed", mapOf("dpsRecallId" to dpsRecallId))
    log.warn("Unable to delete mapping for Recall $dpsRecallId. Please delete manually", e)
  }

  private suspend fun tryToDeleteCourtAppearanceMapping(dpsAppearanceId: String) = runCatching {
    courtCaseMappingService.deleteCourtAppearanceMappingByDpsId(dpsAppearanceId)
  }.onFailure { e ->
    telemetryClient.trackEvent(
      "court-appearance-mapping-deleted-failed",
      mapOf("dpsCourtAppearanceId" to dpsAppearanceId),
    )
    log.warn("Unable to delete mapping for Court Appearance $dpsAppearanceId. Please delete manually", e)
  }

  private suspend fun tryToDeleteSentenceMapping(offenderNo: String, dpsSentenceId: String) = runCatching {
    deleteSentenceMapping(dpsSentenceId)
  }.onFailure { e ->
    courtSentencingRetryQueueService.sendMessage(
      DeleteMappingDto(dpsSentenceId),
      mapOf("dpsSentenceId" to dpsSentenceId, "offenderNo" to offenderNo),
      EntityType.SENTENCE_DELETED.displayName,
    )
    telemetryClient.trackEvent(
      "sentence-mapping-deleted-failed",
      mapOf("dpsSentenceId" to dpsSentenceId, "offenderNo" to offenderNo),
    )
    log.warn("Unable to delete mapping for Sentence $dpsSentenceId for offender $offenderNo. Retrying", e)
  }

  data class DeleteMappingDto(val dpsId: String)

  private suspend fun tryToDeleteSentenceTermMapping(offenderNo: String, dpsTermId: String) = runCatching {
    deleteSentenceTermMapping(dpsTermId)
  }.onFailure { e ->
    courtSentencingRetryQueueService.sendMessage(
      DeleteMappingDto(dpsTermId),
      mapOf("dpsTermId" to dpsTermId, "offenderNo" to offenderNo),
      EntityType.SENTENCE_TERM_DELETED.displayName,
    )
    telemetryClient.trackEvent(
      "sentence-term-mapping-deleted-failed",
      mapOf("dpsTermId" to dpsTermId, "offenderNo" to offenderNo),
    )
    log.warn(
      "Unable to delete mapping for Sentence term $dpsTermId for offender $offenderNo. Please delete manually",
      e,
    )
  }

  private suspend fun deleteSentenceTermMapping(dpsTermId: String) {
    courtCaseMappingService.deleteSentenceTermMappingByDpsId(dpsTermId)
  }

  private suspend fun deleteSentenceMapping(dpsSentenceId: String) {
    courtCaseMappingService.deleteSentenceMappingByDpsId(dpsSentenceId)
  }

  suspend fun createCharge(createEvent: CourtChargeCreatedEvent) {
    val chargeId = createEvent.additionalInformation.courtChargeId
    val source = createEvent.additionalInformation.source
    val courtCaseId = createEvent.additionalInformation.courtCaseId
    val courtAppearanceId = createEvent.additionalInformation.courtAppearanceId
    val futureCourtAppearance = createEvent.additionalInformation.isOnFutureAppearance == true
    val offenderNo: String = eventOffenderNo(createEvent.personReference)
    val telemetryMap = createEvent.asTelemetry()
    if (isDpsCreated(source)) {
      synchronise {
        name = EntityType.COURT_CHARGE.displayName
        telemetryClient = this@CourtSentencingService.telemetryClient
        retryQueueService = courtSentencingRetryQueueService
        eventTelemetry = telemetryMap

        checkMappingDoesNotExist {
          courtCaseMappingService.getMappingGivenCourtChargeIdOrNull(chargeId)
        }

        transform {
          val courtCaseMapping = tryFetchParent(message = "Missing DPS Case: $courtCaseId") {
            courtCaseMappingService.getMappingGivenCourtCaseIdOrNull(dpsCourtCaseId = courtCaseId)
          }

          log.info("Retrieving charge details for charge id $chargeId with court appearance id $courtAppearanceId")
          val charge = courtAppearanceId?.let {
            courtSentencingApiService.getCourtChargeByAppearance(
              appearanceId = it,
              chargeId = chargeId,
            )
          } ?: courtSentencingApiService.getCourtCharge(chargeId)
          log.info("Charge id $chargeId with court appearance id $courtAppearanceId has an outcome code of ${charge.nomisOutcomeCode} and offence code of ${charge.offenceCode}")
          telemetryMap["nomisOutcomeCode"] = charge.nomisOutcomeCode ?: "null"
          telemetryMap["nomisOffenceCode"] = charge.offenceCode
          charge.value?.let { telemetryMap["propertyValue"] = it.toString() }

          nomisApiService.createCourtCharge(
            offenderNo,
            courtCaseMapping.nomisCourtCaseId,
            charge.toNomisCourtCharge(isOnFutureCourtAppearance = futureCourtAppearance, isBreach = createEvent.additionalInformation.isBreach == true),
          ).let { response ->
            telemetryMap["nomisChargeId"] = response.offenderChargeId.toString()
            telemetryMap["nomisCourtCaseId"] = courtCaseMapping.nomisCourtCaseId.toString()
            response.toCourtCaseBatchMappingDto(dpsChargeId = chargeId, offenderNo = offenderNo)
          }
        }
        saveMapping {
          createChargeMappingsAndNotifyClonedCases(
            mappingsWrapper = it,
            offenderNo = offenderNo,
            telemetry = telemetryMap,
          )
        }
      }
    } else {
      telemetryMap["reason"] = "Charge created in NOMIS"
      telemetryClient.trackEvent(
        "charge-create-ignored",
        telemetryMap,
        null,
      )
    }
  }

  suspend fun updateCharge(updateEvent: CourtChargeCreatedEvent) {
    val chargeId = updateEvent.additionalInformation.courtChargeId
    val source = updateEvent.additionalInformation.source
    val courtCaseId = updateEvent.additionalInformation.courtCaseId
    val courtAppearanceId = updateEvent.additionalInformation.courtAppearanceId!!
    val futureCourtAppearance = updateEvent.additionalInformation.isOnFutureAppearance == true
    val offenderNo: String = eventOffenderNo(updateEvent.personReference)
    val telemetryMap = updateEvent.asTelemetry()
    if (isDpsCreated(source)) {
      track("charge-updated", telemetryMap) {
        courtSentencingApiService.getCourtChargeByAppearanceOrNull(appearanceId = courtAppearanceId, chargeId = chargeId)
          ?.also { dpsCharge ->
            val courtCaseMapping = retrieveParentCaseMapping(courtCaseId)
            telemetryMap["nomisCourtCaseId"] = courtCaseMapping.nomisCourtCaseId.toString()

            val appearanceMapping = retrieveParentAppearanceMapping(courtAppearanceId)
            telemetryMap["nomisCourtAppearanceId"] = appearanceMapping.nomisCourtAppearanceId.toString()

            val chargeMapping = retrieveParentChargeMapping(chargeId)
            telemetryMap["nomisChargeId"] = chargeMapping.nomisCourtChargeId.toString()

            val nomisCourtCharge = dpsCharge.toNomisCourtCharge(isOnFutureCourtAppearance = futureCourtAppearance, isBreach = updateEvent.additionalInformation.isBreach == true)
            telemetryMap["nomisOutcomeCode"] = nomisCourtCharge.resultCode1 ?: "null"
            telemetryMap["nomisOffenceCode"] = nomisCourtCharge.offenceCode
            nomisCourtCharge.propertyValue?.let { telemetryMap["propertyValue"] = it.toString() }
            nomisApiService.updateCourtCharge(
              offenderNo = offenderNo,
              nomisCourtCaseId = courtCaseMapping.nomisCourtCaseId,
              chargeId = chargeMapping.nomisCourtChargeId,
              nomisCourtAppearanceId = appearanceMapping.nomisCourtAppearanceId,
              request = nomisCourtCharge,
            )
          } ?: run {
          telemetryMap["reason"] = "Charge with id $chargeId and court appearance id $courtAppearanceId does not exist in RaS"
          telemetryClient.trackEvent("charge-updated-ignored", telemetryMap, null)
        }
      }
    } else {
      telemetryMap["reason"] = "Charge updated in NOMIS"
      telemetryClient.trackEvent("charge-updated-ignored", telemetryMap, null)
    }
  }

  suspend fun updateCourtAppearance(createEvent: CourtAppearanceCreatedEvent) {
    val courtCaseId = createEvent.additionalInformation.courtCaseId
    val source = createEvent.additionalInformation.source
    val courtAppearanceId = createEvent.additionalInformation.courtAppearanceId
    val offenderNo: String = eventOffenderNo(createEvent.personReference)
    val telemetryMap: MutableMap<String, String> = createEvent.asTelemetry()

    if (isDpsCreated(source)) {
      track("court-appearance-updated", telemetryMap) {
        courtSentencingApiService.getCourtAppearanceOrNull(courtAppearanceId)?.also { dpsCourtAppearance ->

          val courtAppearanceMapping = retrieveParentAppearanceMapping(courtAppearanceId)

          val courtCaseMapping = retrieveParentCaseMapping(courtCaseId)
          telemetryMap["nomisCourtCaseId"] = courtCaseMapping.nomisCourtCaseId.toString()

          telemetryMap["nomisCourtAppearanceId"] = courtAppearanceMapping.nomisCourtAppearanceId.toString()
          telemetryMap["nomisOutcomeCode"] = dpsCourtAppearance.nomisOutcomeCode ?: "null"
          telemetryMap["dpsAppearanceDate"] = dpsCourtAppearance.appearanceDate.toString()

          val courtEventChargesToUpdate: MutableList<Long> = mutableListOf()
          val courtEventChargesWithOutcomesToUpdate: MutableList<CourtEventChargeRequest> = mutableListOf()

          dpsCourtAppearance.charges.forEach { charge ->
            courtCaseMappingService.getMappingGivenCourtChargeIdOrNull(charge.lifetimeUuid.toString())?.also { mapping ->
              courtEventChargesToUpdate.add(mapping.nomisCourtChargeId)
              courtEventChargesWithOutcomesToUpdate.add(charge.toNomisCourtEventCharge(mapping.nomisCourtChargeId))
            } ?: let {
              throw AwaitParentEntityRetry(
                "Missing Dps charge id: ${charge.lifetimeUuid}",
              )
            }
          }
          telemetryMap["courtEventChargesWithOutcomes"] = courtEventChargesWithOutcomesToUpdate.toString()
          val nomisResponse = nomisApiService.updateCourtAppearance(
            offenderNo = offenderNo,
            nomisCourtCaseId = courtCaseMapping.nomisCourtCaseId,
            nomisCourtAppearanceId = courtAppearanceMapping.nomisCourtAppearanceId,
            request = dpsCourtAppearance.toNomisCourtAppearance(
              courtEventChargesWithOutcomes = courtEventChargesWithOutcomesToUpdate,
              isOnFutureCourtAppearance = createEvent.additionalInformation.isOnFutureCourtAppearance,
            ),
          )
          telemetryMap["courtEventChargesResponse"] = nomisResponse.toString()

          CourtChargeBatchUpdateMappingDto(
            courtChargesToCreate = emptyList(),
            courtChargesToDelete = nomisResponse.deletedOffenderChargesIds.map {
              CourtChargeNomisIdDto(
                nomisCourtChargeId = it.offenderChargeId,
              )
            },
          ).takeIf { it.hasAnyMappingsToUpdate() }?.run {
            telemetryMap["deletedCourtChargeMappings"] =
              this.courtChargesToDelete.map { "nomisCourtChargeId: ${it.nomisCourtChargeId}" }.toString()
            createMapping(
              mapping = this,
              telemetryClient = telemetryClient,
              retryQueueService = courtSentencingRetryQueueService,
              eventTelemetry = telemetryMap,
              name = EntityType.COURT_APPEARANCE_COURT_CHARGE.displayName,
              postMapping = { courtCaseMappingService.createChargeBatchUpdateMapping(it) },
              log = log,
            )
          }
        } ?: run {
          telemetryMap["reason"] = "DPS court appearance $courtAppearanceId does not exist in RaS"
          telemetryClient.trackEvent("court-appearance-updated-ignored", telemetryMap, null)
        }
      }
    } else {
      telemetryMap["reason"] = "Court appearance updated in NOMIS"
      telemetryClient.trackEvent("court-appearance-updated-ignored", telemetryMap, null)
    }
  }

  suspend fun createRetry(message: CreateMappingRetryMessage<CourtCaseAllMappingDto>) = courtCaseMappingService.createMapping(message.mapping).also {
    telemetryClient.trackEvent(
      "court-case-create-mapping-retry-success",
      message.telemetryAttributes,
      null,
    )
  }

  suspend fun createAppearanceMappingsAndNotifyClonedCases(
    mappingsWrapper: CourtCaseBatchUpdateAndCreateMappingsWrapper,
    offenderNo: String,
    telemetry: Map<String, String>,
  ) {
    createAndUpdateMappingsAndNotifyClonedCases(
      mappingsWrapper = mappingsWrapper,
      offenderNo = offenderNo,
    )

    mappingsWrapper.clonedClonedCourtCaseDetails?.also { details ->
      telemetryClient.trackEvent(
        "court-appearance-create-cases-cloned",
        telemetry + ("nomisCourtCaseIds" to details.clonedCourtCaseIds.joinToString()),
        null,
      )
    }
  }

  suspend fun createChargeMappingsAndNotifyClonedCases(
    mappingsWrapper: CourtCaseBatchUpdateAndCreateMappingsWrapper,
    offenderNo: String,
    telemetry: Map<String, String>,
  ) {
    createAndUpdateMappingsAndNotifyClonedCases(
      mappingsWrapper = mappingsWrapper,
      offenderNo = offenderNo,
    )

    mappingsWrapper.clonedClonedCourtCaseDetails?.also { details ->
      telemetryClient.trackEvent(
        "charge-create-cases-cloned",
        telemetry + ("nomisCourtCaseIds" to details.clonedCourtCaseIds.joinToString()),
        null,
      )
    }
  }

  suspend fun updateAppearanceCreateChargeMappingsRetry(message: CreateMappingRetryMessage<CourtChargeBatchUpdateMappingDto>) = with(message) {
    courtCaseMappingService.createChargeBatchUpdateMapping(
      this.mapping.also {
        telemetryClient.trackEvent(
          "court-appearance-charge-create-mapping-retry-success",
          telemetryAttributes,
          null,
        )
      },
    )
  }

  suspend fun createChargeMappingsRetry(message: CreateMappingRetryMessage<CourtCaseBatchUpdateAndCreateMappingsWrapper>) = with(message) {
    createAppearanceMappingsAndNotifyClonedCases(
      mappingsWrapper = mapping,
      offenderNo = mapping.offenderNo,
      telemetry = telemetryAttributes,
    ).also {
      telemetryClient.trackEvent(
        "charge-create-mapping-retry-success",
        telemetryAttributes,
        null,
      )
    }
  }

  suspend fun createAppearanceMappingsRetry(message: CreateMappingRetryMessage<CourtCaseBatchUpdateAndCreateMappingsWrapper>) = with(message) {
    createAppearanceMappingsAndNotifyClonedCases(
      mappingsWrapper = mapping,
      offenderNo = mapping.offenderNo,
      telemetry = telemetryAttributes,
    ).also {
      telemetryClient.trackEvent(
        "court-appearance-create-mapping-retry-success",
        telemetryAttributes,
        null,
      )
    }
  }

  suspend fun tryUpdateCaseMappingsAndNotifyClonedCases(
    mappingsWrapper: CourtCaseBatchUpdateAndCreateMappingsWrapper,
    offenderNo: String,
    telemetry: MutableMap<String, String>,
  ) {
    try {
      telemetry["nomisCourtCaseIds"] = mappingsWrapper.clonedClonedCourtCaseDetails!!.clonedCourtCaseIds.joinToString()
      updateCaseMappingsAndNotifyClonedCases(
        mappingsWrapper = mappingsWrapper,
        offenderNo = offenderNo,
        telemetry = telemetry,
      )
    } catch (e: Exception) {
      telemetryClient.trackEvent(
        "court-case-cloned-repair-failed",
        telemetry + ("reason" to (e.message ?: "unknown")),
        null,
      )
      courtSentencingRetryQueueService.sendMessage(
        mapping = mappingsWrapper,
        telemetryAttributes = telemetry,
        entityName = EntityType.COURT_CASE_CLONE.displayName,
      )
    }
  }

  suspend fun updateCaseMappingsAndNotifyClonedCases(
    mappingsWrapper: CourtCaseBatchUpdateAndCreateMappingsWrapper,
    offenderNo: String,
    telemetry: Map<String, String>,
  ) {
    createAndUpdateMappingsAndNotifyClonedCases(
      mappingsWrapper = mappingsWrapper,
      offenderNo = offenderNo,
    )
    telemetryClient.trackEvent(
      "court-case-cloned-repair",
      telemetry,
      null,
    )
  }

  suspend fun createAndUpdateMappingsAndNotifyClonedCases(
    mappingsWrapper: CourtCaseBatchUpdateAndCreateMappingsWrapper,
    offenderNo: String,
  ) {
    val updatedMappings = courtCaseMappingService.updateAndCreateMappings(mappingsWrapper.mappings)
    mappingsWrapper.clonedClonedCourtCaseDetails?.also { details ->
      queueService.sendMessageTrackOnFailure(
        queueId = "fromnomiscourtsentencing",
        eventType = "courtsentencing.resync.case.booking",
        message = OffenderCaseBookingResynchronisationEvent(
          offenderNo = offenderNo,
          caseIds = details.clonedCourtCaseIds,
          fromBookingId = details.fromBookingId,
          toBookingId = details.toBookingId,
          casesMoved = details.casesMoved,
          updatedMappings = updatedMappings,
        ),
      )

      details.sentenceAdjustments.forEach { adjustment ->
        adjustment.adjustmentIds.forEach { adjustmentId ->
          // since these are new adjustments send these individually given creating
          // a batch of adjustments is not idempotent if there are failures
          queueService.sendMessageTrackOnFailure(
            queueId = "fromnomiscourtsentencing",
            eventType = "courtsentencing.resync.sentence-adjustments",
            message = SyncSentenceAdjustment(
              offenderNo = offenderNo,
              sentences = listOf(
                SentenceIdAndAdjustmentIds(
                  sentenceId = adjustment.sentenceId,
                  adjustmentIds = listOf(adjustmentId),
                ),
              ),
            ),
          )
        }
      }
    }
  }

  suspend fun createMappingsAndNotifyClonedCasesRetry(message: CreateMappingRetryMessage<CourtCaseBatchUpdateAndCreateMappingsWrapper>) = with(message) {
    createAndUpdateMappingsAndNotifyClonedCases(
      mappingsWrapper = mapping,
      offenderNo = mapping.offenderNo,
    ).also {
      telemetryClient.trackEvent(
        "court-case-cloned-repair",
        telemetryAttributes,
        null,
      )
    }
  }

  suspend fun createSentenceRetry(message: CreateMappingRetryMessage<SentenceMappingDto>) = courtCaseMappingService.createSentenceMapping(message.mapping).also {
    telemetryClient.trackEvent(
      "sentence-mapping-retry-success",
      message.telemetryAttributes,
      null,
    )
  }

  suspend fun createSentenceTermRetry(message: CreateMappingRetryMessage<SentenceTermMappingDto>) = courtCaseMappingService.createSentenceTermMapping(message.mapping).also {
    telemetryClient.trackEvent(
      "sentence-term-mapping-retry-success",
      message.telemetryAttributes,
      null,
    )
  }

  suspend fun deleteSentenceTermRetry(message: CreateMappingRetryMessage<DeleteMappingDto>) {
    deleteSentenceTermMapping(message.mapping.dpsId).also {
      telemetryClient.trackEvent(
        "sentence-term-delete-mapping-retry-success",
        message.telemetryAttributes,
        null,
      )
    }
  }

  suspend fun deleteSentenceRetry(message: CreateMappingRetryMessage<DeleteMappingDto>) {
    deleteSentenceMapping(message.mapping.dpsId).also {
      telemetryClient.trackEvent(
        "sentence-delete-mapping-retry-success",
        message.telemetryAttributes,
        null,
      )
    }
  }

  override suspend fun retryCreateMapping(message: String) {
    val baseMapping: CreateMappingRetryMessage<*> = message.fromJson()
    when (baseMapping.entityName) {
      EntityType.COURT_CASE.displayName -> createRetry(message.fromJson())

      EntityType.COURT_APPEARANCE.displayName -> createAppearanceMappingsRetry(message.fromJson())

      EntityType.COURT_APPEARANCE_RECALL.displayName -> recallMappingAndDPSSynchronisationHandler.createMappingsAndNotifyDPSRetry(
        message.fromJson(),
      )

      EntityType.COURT_APPEARANCE_RECALL_UPDATE.displayName -> recallMappingAndDPSSynchronisationHandler.updateMappingsAndNotifyDPSRetry(
        message.fromJson(),
      )

      EntityType.COURT_APPEARANCE_COURT_CHARGE.displayName -> updateAppearanceCreateChargeMappingsRetry(message.fromJson())

      EntityType.COURT_CHARGE.displayName -> createChargeMappingsRetry(message.fromJson())

      EntityType.SENTENCE.displayName -> createSentenceRetry(message.fromJson())

      EntityType.SENTENCE_TERM.displayName -> createSentenceTermRetry(message.fromJson())

      EntityType.COURT_CASE_CLONE.displayName -> createMappingsAndNotifyClonedCasesRetry(message.fromJson())

      EntityType.SENTENCE_TERM_DELETED.displayName -> deleteSentenceTermRetry(message.fromJson())

      EntityType.SENTENCE_DELETED.displayName -> deleteSentenceRetry(message.fromJson())

      else -> throw IllegalArgumentException("Unknown entity type: ${baseMapping.entityName}")
    }
  }

  suspend fun createSentence(createEvent: SentenceCreatedEvent) {
    val courtCaseId = createEvent.additionalInformation.courtCaseId
    val source = createEvent.additionalInformation.source
    val dpsSentenceId = createEvent.additionalInformation.sentenceId
    val dpsAppearanceId = createEvent.additionalInformation.courtAppearanceId
    val offenderNo: String = eventOffenderNo(createEvent.personReference)
    val telemetryMap = createEvent.asTelemetry()
    if (isDpsCreated(source)) {
      synchronise {
        name = EntityType.SENTENCE.displayName
        telemetryClient = this@CourtSentencingService.telemetryClient
        retryQueueService = courtSentencingRetryQueueService
        eventTelemetry = telemetryMap

        checkMappingDoesNotExist {
          courtCaseMappingService.getMappingGivenSentenceIdOrNull(dpsSentenceId)
        }

        transform {
          val courtCaseMapping = tryFetchParent(message = "Missing DPS Case: $courtCaseId") {
            courtCaseMappingService.getMappingGivenCourtCaseIdOrNull(dpsCourtCaseId = courtCaseId)
          }
          telemetryMap["nomisCourtCaseId"] = courtCaseMapping.nomisCourtCaseId.toString()

          val dpsSentence =
            courtSentencingApiService.getSentence(dpsSentenceId)
              .also {
                telemetryMap["dpsChargeId"] = it.chargeLifetimeUuid.toString()
                telemetryMap["dpsSentenceCategory"] = it.sentenceCategory
                telemetryMap["dpsSentenceCalcType"] = it.sentenceCalcType
                telemetryMap["active"] = it.active.toString()
              }

          val courtAppearanceMapping = tryFetchParent(message = "Missing DPS Appearance: $dpsAppearanceId") {
            courtCaseMappingService.getMappingGivenCourtAppearanceIdOrNull(dpsCourtAppearanceId = dpsAppearanceId)
          }
          telemetryMap["nomisCourtAppearanceId"] = courtAppearanceMapping.nomisCourtAppearanceId.toString()

          val chargeMapping = tryFetchParent(message = "Missing DPS Charge: ${dpsSentence.chargeLifetimeUuid}") {
            courtCaseMappingService.getMappingGivenCourtChargeIdOrNull(dpsSentence.chargeLifetimeUuid.toString())
          }

          val consecutiveSentenceSeq = dpsSentence.consecutiveToLifetimeUuid?.let {
            tryFetchParent(message = "Missing DPS consecutive sentence id: $dpsSentence") {
              getNomisConsecutiveSentenceSeqOrNull(
                dpsSentence,
                telemetryMap,
              )
            }
          }

          val nomisSentenceResponse =
            nomisApiService.createSentence(
              offenderNo,
              request = dpsSentence.toNomisSentence(
                nomisChargeId = chargeMapping.nomisCourtChargeId,
                nomisConsecutiveToSentenceSeq = consecutiveSentenceSeq,
                nomisEventId = courtAppearanceMapping.nomisCourtAppearanceId,
                isBreach = createEvent.additionalInformation.isBreach == true,
              ),
              caseId = courtCaseMapping.nomisCourtCaseId,
            )
          queueService.sendMessageTrackOnFailure(
            queueId = "fromnomiscourtsentencing",
            eventType = "courtsentencing.resync.sentence",
            message = OffenderSentenceResynchronisationEvent(
              offenderNo = offenderNo,
              dpsSentenceUuid = dpsSentence.lifetimeUuid.toString(),
              dpsAppearanceUuid = createEvent.additionalInformation.courtAppearanceId,
              dpsConsecutiveSentenceUuid = dpsSentence.consecutiveToLifetimeUuid?.toString(),
              bookingId = nomisSentenceResponse.bookingId,
              sentenceSeq = nomisSentenceResponse.sentenceSeq.toInt(),
              caseId = courtCaseMapping.nomisCourtCaseId,
            ),
          )
          telemetryMap["nomisSentenceSeq"] = nomisSentenceResponse.sentenceSeq.toString()
          telemetryMap["nomisbookingId"] = nomisSentenceResponse.bookingId.toString()
          telemetryMap["nomisChargeId"] = chargeMapping.nomisCourtChargeId.toString()
          telemetryMap["nomisConsecutiveSentenceSequence"] = consecutiveSentenceSeq.toString()
          telemetryMap["dpsConsecutiveSentenceUuid"] = consecutiveSentenceSeq.toString()

          SentenceMappingDto(
            nomisBookingId = nomisSentenceResponse.bookingId,
            nomisSentenceSequence = nomisSentenceResponse.sentenceSeq.toInt(),
            dpsSentenceId = dpsSentence.lifetimeUuid.toString(),
          )
        }

        saveMapping { courtCaseMappingService.createSentenceMapping(it) }
      }
    } else {
      telemetryMap["reason"] = "Sentence created in NOMIS"
      telemetryClient.trackEvent(
        "sentence-create-ignored",
        telemetryMap,
        null,
      )
    }
  }

  suspend fun createSentenceTerm(createEvent: PeriodLengthCreatedEvent) {
    val dpsCourtCaseId = createEvent.additionalInformation.courtCaseId
    val source = createEvent.additionalInformation.source
    val dpsSentenceId = createEvent.additionalInformation.sentenceId
    val dpsTermId = createEvent.additionalInformation.periodLengthId
    val offenderNo: String = eventOffenderNo(createEvent.personReference)
    val telemetryMap = createEvent.asTelemetry()
    if (isDpsCreated(source)) {
      synchronise {
        name = EntityType.SENTENCE_TERM.displayName
        telemetryClient = this@CourtSentencingService.telemetryClient
        retryQueueService = courtSentencingRetryQueueService
        eventTelemetry = telemetryMap

        checkMappingDoesNotExist {
          courtCaseMappingService.getMappingGivenSentenceTermIdOrNull(dpsTermId)
        }

        transform {
          val courtCaseMapping = tryFetchParent(message = "Missing DPS Case: $dpsCourtCaseId") {
            courtCaseMappingService.getMappingGivenCourtCaseIdOrNull(dpsCourtCaseId = dpsCourtCaseId)
          }
          telemetryMap["nomisCourtCaseId"] = courtCaseMapping.nomisCourtCaseId.toString()

          val sentenceMapping = tryFetchParent(message = "Missing DPS Sentence: $dpsSentenceId") {
            courtCaseMappingService.getMappingGivenSentenceIdOrNull(dpsSentenceId = dpsSentenceId)
          }

          telemetryMap["nomisSentenceSequence"] = sentenceMapping.nomisSentenceSequence.toString()
          telemetryMap["nomisBookingId"] = sentenceMapping.nomisBookingId.toString()
          val dpsPeriodLength =
            courtSentencingApiService.getPeriodLength(dpsTermId)
              .also {
                telemetryMap["dpsTermId"] = it.periodLengthUuid.toString()
                telemetryMap["termCode"] = it.sentenceTermCode
              }
          val nomisSentenceTermResponse = tryUpdate {
            nomisApiService.createSentenceTerm(
              offenderNo,
              request = dpsPeriodLength.toNomisSentenceTerm(isBreach = createEvent.additionalInformation.isBreach == true),
              caseId = courtCaseMapping.nomisCourtCaseId,
              sentenceSeq = sentenceMapping.nomisSentenceSequence,
            )
          }
          telemetryMap["nomisSentenceSeq"] = nomisSentenceTermResponse.sentenceSeq.toString()
          telemetryMap["nomisbookingId"] = nomisSentenceTermResponse.bookingId.toString()

          SentenceTermMappingDto(
            nomisBookingId = nomisSentenceTermResponse.bookingId,
            nomisSentenceSequence = nomisSentenceTermResponse.sentenceSeq.toInt(),
            nomisTermSequence = nomisSentenceTermResponse.termSeq.toInt(),
            dpsTermId = dpsTermId,
          )
        }
        saveMapping { courtCaseMappingService.createSentenceTermMapping(it) }
      }
    } else {
      telemetryMap["reason"] = "Sentence term created in NOMIS"
      telemetryClient.trackEvent(
        "sentence-term-create-ignored",
        telemetryMap,
        null,
      )
    }
  }

  private suspend fun getNomisConsecutiveSentenceSeqOrNull(
    dpsSentence: LegacySentence,
    telemetryMap: MutableMap<String, String>,
  ): Long? = dpsSentence.consecutiveToLifetimeUuid?.let { consecutiveSentenceId ->
    telemetryMap["dpsConsecutiveSentenceId"] = consecutiveSentenceId.toString()
    courtCaseMappingService.getMappingGivenSentenceIdOrNull(consecutiveSentenceId.toString())?.nomisSentenceSequence?.toLong()
      ?: let {
        telemetryMap["reason"] = "Parent entity not found: consecutive sentence id: $consecutiveSentenceId"
        throw ParentEntityNotFoundRetry(
          "Attempt to make sentence consecutive to a sentence without a nomis mapping. Missing sentence id: $consecutiveSentenceId not found for DPS Sentence ${dpsSentence.lifetimeUuid}",
        )
      }
  }

  suspend fun updateSentence(createEvent: SentenceCreatedEvent) {
    val courtCaseId = createEvent.additionalInformation.courtCaseId
    val source = createEvent.additionalInformation.source
    val sentenceId = createEvent.additionalInformation.sentenceId
    val courtAppearanceId = createEvent.additionalInformation.courtAppearanceId
    val offenderNo: String = eventOffenderNo(createEvent.personReference)
    val telemetryMap = createEvent.asTelemetry()

    if (isDpsCreated(source)) {
      track("sentence-updated", telemetryMap) {
        courtSentencingApiService.getSentenceOrNull(sentenceId)?.also { dpsSentence ->
          telemetryMap["dpsSentenceCategory"] = dpsSentence.sentenceCategory
          telemetryMap["dpsSentenceCalcType"] = dpsSentence.sentenceCalcType
          val sentenceMapping = retrieveParentSentenceMapping(sentenceId)
          telemetryMap["nomisSentenceSeq"] = sentenceMapping.nomisSentenceSequence.toString()
          telemetryMap["nomisBookingId"] = sentenceMapping.nomisBookingId.toString()
          telemetryMap["active"] = dpsSentence.active.toString()

          val courtCaseMapping = retrieveParentCaseMapping(courtCaseId)
          telemetryMap["nomisCourtCaseId"] = courtCaseMapping.nomisCourtCaseId.toString()

          val appearanceMapping = retrieveParentAppearanceMapping(courtAppearanceId)
          telemetryMap["nomisCourtAppearanceId"] = appearanceMapping.nomisCourtAppearanceId.toString()

          val chargeMapping = retrieveParentChargeMapping(dpsSentence.chargeLifetimeUuid.toString())
          val consecutiveSentenceSeq = dpsSentence.consecutiveToLifetimeUuid?.let { consecutiveSentenceId ->
            telemetryMap["dpsConsecutiveSentenceId"] = consecutiveSentenceId.toString()
            retrieveParentSentenceMapping(
              consecutiveSentenceId.toString(),
              "Missing DPS consecutive sentence id:",
            ).nomisSentenceSequence.toLong()
          }
          tryUpdate {
            nomisApiService.updateSentence(
              offenderNo = offenderNo,
              caseId = courtCaseMapping.nomisCourtCaseId,
              sentenceSeq = sentenceMapping.nomisSentenceSequence,
              request = dpsSentence.toNomisSentence(
                nomisChargeId = chargeMapping.nomisCourtChargeId,
                nomisConsecutiveToSentenceSeq = consecutiveSentenceSeq,
                nomisEventId = appearanceMapping.nomisCourtAppearanceId,
                isBreach = createEvent.additionalInformation.isBreach == true,
              ),
            )
          }
        } ?: run {
          telemetryMap["reason"] = "DPS sentence $sentenceId does not exist in RaS"
          telemetryClient.trackEvent("sentence-updated-ignored", telemetryMap, null)
        }
      }
    } else {
      telemetryMap["reason"] = "Sentence updated in NOMIS"
      telemetryClient.trackEvent("sentence-updated-ignored", telemetryMap, null)
    }
  }

  suspend fun createRecallSentences(recallInsertedEvent: RecallEvent) {
    val source = recallInsertedEvent.additionalInformation.source
    val recallId = recallInsertedEvent.additionalInformation.recallId
    val sentenceIds = recallInsertedEvent.additionalInformation.sentenceIds
    val offenderNo: String = eventOffenderNo(recallInsertedEvent.personReference)
    val telemetryMap = recallInsertedEvent.asTelemetry()

    if (isDpsCreated(source) && sentenceIds.isNotEmpty()) {
      runCatching {
        val recall = courtSentencingApiService.getRecall(recallId).also {
          telemetryMap["recallType"] = it.recallType.name
        }
        val sentenceAndMappings = getSentenceAndMappings(sentenceIds).also { telemetryMap.toTelemetry(it) }

        val response = nomisApiService.recallSentences(
          offenderNo,
          ConvertToRecallRequest(
            sentences = sentenceAndMappings.map { sentence ->
              RecallRelatedSentenceDetails(
                sentenceId =
                SentenceId(
                  offenderBookingId = sentence.nomisBookingId,
                  sentenceSequence = sentence.nomisSentenceSequence,
                ),
                sentenceCategory = sentence.dpsSentence.sentenceCategory,
                sentenceCalcType = sentence.dpsSentence.sentenceCalcType,
                active = sentence.dpsSentence.active,
              )
            },
            returnToCustody = recall.takeIf { recall.recallType.isFixedTermRecall() && recall.hasReturnToCustodyDate() }
              ?.let {
                ReturnToCustodyRequest(
                  returnToCustodyDate = it.returnToCustodyDate ?: it.revocationDate!!,
                  enteredByStaffUsername = recall.recallBy,
                  recallLength = recall.recallType.toDays()!!,
                )
              },
            // should always be present for recalls from DPS
            recallRevocationDate = recall.revocationDate!!,
          ),
        )

        recallMappingAndDPSSynchronisationHandler.tryCreateMappingsAndNotifyDPS(
          response.toCourtCaseBatchMappingDto(
            dpsRecallId = recallId,
            offenderNo = offenderNo,
          ),
          offenderNo = offenderNo,
          telemetry = telemetryMap,
        )

        telemetryClient.trackEvent(
          "recall-inserted-success",
          telemetryMap,
        )
      }.onFailure { e ->
        telemetryClient.trackEvent("recall-inserted-failed", telemetryMap, null)
        throw e
      }
    } else {
      telemetryMap["reason"] = "Recall inserted in NOMIS"
      telemetryClient.trackEvent("recall-inserted-ignored", telemetryMap, null)
    }
  }

  suspend fun updateRecallSentences(recallUpdateEvent: UpdateRecallEvent) {
    val source = recallUpdateEvent.additionalInformation.source
    val recallId = recallUpdateEvent.additionalInformation.recallId
    val offenderNo: String = recallUpdateEvent.personReference.identifiers.first { it.type == "NOMS" }.value
    val telemetryMap = mutableMapOf(
      "dpsRecallId" to recallId,
      "offenderNo" to offenderNo,
      "dpsSentenceIds" to recallUpdateEvent.additionalInformation.sentenceIds.joinToString(),
    )

    if (isDpsCreated(source)) {
      runCatching {
        val recall = courtSentencingApiService.getRecall(recallId).also {
          telemetryMap["recallType"] = it.recallType.name
        }
        val dpsSentenceIds = recall.sentenceIds.map { it.toString() }
        val dpsRemovedSentenceIds =
          recallUpdateEvent.additionalInformation.previousSentenceIds.subtract(dpsSentenceIds).toList()
        val sentenceAndMappings = getSentenceAndMappings(dpsSentenceIds).also { telemetryMap.toTelemetry(it) }
        val sentenceAndMappingsToRemove =
          getSentenceAndMappings(dpsRemovedSentenceIds).also { telemetryMap.toRemovedTelemetry(it) }
        val breachCourtAppearanceIds =
          courtCaseMappingService.getAppearanceRecallMappings(recallId).map { it.nomisCourtAppearanceId }
        val recallUpdateResponse = nomisApiService.updateRecallSentences(
          offenderNo,
          UpdateRecallRequest(
            sentences = sentenceAndMappings.map { it.toRecallRelatedSentenceDetails() },
            sentencesRemoved = sentenceAndMappingsToRemove.map { it.toRecallRelatedSentenceDetails() },
            returnToCustody = recall.takeIf { recall.recallType.isFixedTermRecall() && recall.hasReturnToCustodyDate() }
              ?.let {
                ReturnToCustodyRequest(
                  returnToCustodyDate = it.returnToCustodyDate ?: it.revocationDate!!,
                  enteredByStaffUsername = recall.recallBy,
                  recallLength = recall.recallType.toDays()!!,
                )
              },
            // should always be present for recalls from DPS
            recallRevocationDate = recall.revocationDate!!,
            beachCourtEventIds = breachCourtAppearanceIds,
          ),
        )

        recallMappingAndDPSSynchronisationHandler.tryUpdateMappingsAndNotifyDPS(
          mappingsWrapper = RecallAppearanceUpdateMappingsWrapper(
            createdCourtEventIds = recallUpdateResponse.createdCourtEventIds,
            updatedCourtEventIds = recallUpdateResponse.updatedCourtEventIds,
            dpsRecallId = recallId,
            offenderNo = offenderNo,
          ),
          telemetry = telemetryMap,
        )

        telemetryClient.trackEvent(
          "recall-updated-success",
          telemetryMap,
        )
      }.onFailure { e ->
        telemetryClient.trackEvent("recall-updated-failed", telemetryMap, null)
        throw e
      }
    } else {
      telemetryMap["reason"] = "Recall updated in NOMIS"
      telemetryClient.trackEvent("recall-updated-ignored", telemetryMap, null)
    }
  }

  suspend fun deleteRecallSentences(recallDeletedEvent: RecallEvent) {
    val source = recallDeletedEvent.additionalInformation.source
    val recallId = recallDeletedEvent.additionalInformation.recallId
    val previousRecallId = recallDeletedEvent.additionalInformation.previousRecallId
    val offenderNo: String = recallDeletedEvent.personReference.identifiers.first { it.type == "NOMS" }.value
    val telemetryMap = mutableMapOf(
      "dpsRecallId" to recallId,
      "offenderNo" to offenderNo,
      "dpsSentenceIds" to recallDeletedEvent.additionalInformation.sentenceIds.joinToString(),
    )

    if (isDpsCreated(source)) {
      runCatching {
        if (previousRecallId != null) {
          telemetryMap["dpsPreviousRecallId"] = previousRecallId
          val recall = courtSentencingApiService.getRecall(previousRecallId).also {
            telemetryMap["recallType"] = it.recallType.name
            telemetryMap["dpsSentenceIds"] = it.sentenceIds.joinToString()
            telemetryMap["dpsOriginalSentenceIds"] = recallDeletedEvent.additionalInformation.sentenceIds.joinToString()
          }
          val dpsSentenceIdsOnPreviousRecall = recall.sentenceIds.map { it.toString() }
          val dpsSentenceIds =
            (dpsSentenceIdsOnPreviousRecall + recallDeletedEvent.additionalInformation.sentenceIds).distinct()
          val sentenceAndMappings = getSentenceAndMappings(dpsSentenceIds).also { telemetryMap.toTelemetry(it) }
          val breachCourtAppearanceIds =
            courtCaseMappingService.getAppearanceRecallMappings(recallId).map { it.nomisCourtAppearanceId }
          nomisApiService.revertRecallSentences(
            offenderNo,
            RevertRecallRequest(
              sentences = sentenceAndMappings.map { sentence ->
                RecallRelatedSentenceDetails(
                  sentenceId =
                  SentenceId(
                    offenderBookingId = sentence.nomisBookingId,
                    sentenceSequence = sentence.nomisSentenceSequence,
                  ),
                  sentenceCategory = sentence.dpsSentence.sentenceCategory,
                  sentenceCalcType = sentence.dpsSentence.sentenceCalcType,
                  active = sentence.dpsSentence.active,
                )
              },
              returnToCustody = recall.takeIf { recall.recallType.isFixedTermRecall() && recall.hasReturnToCustodyDate() }
                ?.let {
                  ReturnToCustodyRequest(
                    returnToCustodyDate = it.returnToCustodyDate ?: it.revocationDate!!,
                    enteredByStaffUsername = recall.recallBy,
                    recallLength = recall.recallType.toDays()!!,
                  )
                },
              beachCourtEventIds = breachCourtAppearanceIds,
            ),
          )
        } else {
          val dpsSentenceIds = recallDeletedEvent.additionalInformation.sentenceIds
          val sentenceAndMappings = getSentenceAndMappings(dpsSentenceIds).also { telemetryMap.toTelemetry(it) }
          val breachCourtAppearanceIds =
            courtCaseMappingService.getAppearanceRecallMappings(recallId).map { it.nomisCourtAppearanceId }
          nomisApiService.deleteRecallSentences(
            offenderNo,
            DeleteRecallRequest(
              sentences = sentenceAndMappings.map { sentence ->
                RecallRelatedSentenceDetails(
                  sentenceId =
                  SentenceId(
                    offenderBookingId = sentence.nomisBookingId,
                    sentenceSequence = sentence.nomisSentenceSequence,
                  ),
                  sentenceCategory = sentence.dpsSentence.sentenceCategory,
                  sentenceCalcType = sentence.dpsSentence.sentenceCalcType,
                  active = sentence.dpsSentence.active,
                )
              },
              beachCourtEventIds = breachCourtAppearanceIds,
            ),
          )
        }

        tryToDeleteRecallMapping(recallId)
        telemetryClient.trackEvent(
          "recall-deleted-success",
          telemetryMap,
        )
      }.onFailure { e ->
        telemetryClient.trackEvent("recall-deleted-failed", telemetryMap)
        throw e
      }
    } else {
      telemetryMap["reason"] = "Recall deleted in NOMIS"
      telemetryClient.trackEvent("recall-deleted-ignored", telemetryMap, null)
    }
  }

  data class DpsSentenceWithNomisKey(
    val dpsSentence: LegacySentence,
    val nomisBookingId: Long,
    val nomisSentenceSequence: Long,
  )

  fun DpsSentenceWithNomisKey.toRecallRelatedSentenceDetails() = RecallRelatedSentenceDetails(
    sentenceId =
    SentenceId(
      offenderBookingId = this.nomisBookingId,
      sentenceSequence = this.nomisSentenceSequence,
    ),
    sentenceCategory = this.dpsSentence.sentenceCategory,
    sentenceCalcType = this.dpsSentence.sentenceCalcType,
    active = this.dpsSentence.active,
  )

  private suspend fun getSentenceAndMappings(dpsSentenceIds: List<String>): List<DpsSentenceWithNomisKey> = dpsSentenceIds.takeIf { it.isNotEmpty() }?.let {
    courtSentencingApiService.getSentences(LegacySearchSentence(dpsSentenceIds.map { UUID.fromString(it) }))
      .let { dpsSentences ->
        val mappings = courtCaseMappingService.getMappingsGivenSentenceIds(dpsSentenceIds)
        dpsSentences.map { sentence ->
          val mapping = mappings.find { it.dpsSentenceId == sentence.lifetimeUuid.toString() }
            ?: throw IllegalStateException("Not all sentences have a mapping: ${mappings.map { it.dpsSentenceId }}")
          DpsSentenceWithNomisKey(
            dpsSentence = sentence,
            nomisBookingId = mapping.nomisBookingId,
            nomisSentenceSequence = mapping.nomisSentenceSequence.toLong(),
          )
        }
      }
  } ?: emptyList()

  private fun MutableMap<String, String>.toTelemetry(sentence: List<DpsSentenceWithNomisKey>) {
    this["nomisSentenceSeq"] = sentence.joinToString { it.nomisSentenceSequence.toString() }
    this["nomisBookingId"] = sentence.map { it.nomisBookingId }.toSortedSet().joinToString()
    this["dpsSentenceTypes"] = sentence.map { it.dpsSentence.sentenceCalcType }.toSortedSet().joinToString()
  }

  private fun MutableMap<String, String>.toRemovedTelemetry(sentences: List<DpsSentenceWithNomisKey>) = this.takeIf { sentences.isNotEmpty() }?.apply {
    this["removedNomisSentenceSeq"] = sentences.joinToString { it.nomisSentenceSequence.toString() }
    this["removedNomisBookingId"] = sentences.map { it.nomisBookingId }.toSortedSet().joinToString()
    this["removedDpsSentenceTypes"] = sentences.map { it.dpsSentence.sentenceCalcType }.toSortedSet().joinToString()
    this["removedDpsSentenceIds"] = sentences.map { it.dpsSentence.lifetimeUuid }.toSortedSet().joinToString()
  }

  private fun LegacyRecall.RecallType.toDays(): Int? = when (this) {
    LegacyRecall.RecallType.LR -> null
    LegacyRecall.RecallType.FTR_14 -> 14
    LegacyRecall.RecallType.FTR_28 -> 28
    LegacyRecall.RecallType.FTR_HDC_14 -> 14
    LegacyRecall.RecallType.FTR_HDC_28 -> 28
    LegacyRecall.RecallType.CUR_HDC -> null
    LegacyRecall.RecallType.IN_HDC -> null
    LegacyRecall.RecallType.FTR_56 -> 56
  }

  private fun LegacyRecall.RecallType.isFixedTermRecall(): Boolean = when (this) {
    LegacyRecall.RecallType.LR -> false
    LegacyRecall.RecallType.FTR_14 -> true
    LegacyRecall.RecallType.FTR_28 -> true
    LegacyRecall.RecallType.FTR_HDC_14 -> true
    LegacyRecall.RecallType.FTR_HDC_28 -> true
    LegacyRecall.RecallType.CUR_HDC -> false
    LegacyRecall.RecallType.IN_HDC -> false
    LegacyRecall.RecallType.FTR_56 -> true
  }

  suspend fun updateSentenceTerm(updateEvent: PeriodLengthCreatedEvent) {
    val courtCaseId = updateEvent.additionalInformation.courtCaseId
    val source = updateEvent.additionalInformation.source
    val termId = updateEvent.additionalInformation.periodLengthId
    val offenderNo: String = eventOffenderNo(updateEvent.personReference)
    val telemetryMap = updateEvent.asTelemetry()

    if (isDpsCreated(source)) {
      track("sentence-term-updated", telemetryMap) {
        courtSentencingApiService.getPeriodLengthOrNull(termId)?.also { dpsPeriodLength ->
          val courtCaseMapping = retrieveParentCaseMapping(courtCaseId)
          telemetryMap["nomisCourtCaseId"] = courtCaseMapping.nomisCourtCaseId.toString()
          val sentenceTermMapping = retrieveParentSentenceTermMapping(termId)
          telemetryMap["nomisSentenceSeq"] = sentenceTermMapping.nomisSentenceSequence.toString()
          telemetryMap["nomisTermSeq"] = sentenceTermMapping.nomisTermSequence.toString()
          telemetryMap["nomisBookingId"] = sentenceTermMapping.nomisBookingId.toString()
          telemetryMap["termCode"] = dpsPeriodLength.sentenceTermCode

          nomisApiService.updateSentenceTerm(
            offenderNo = offenderNo,
            caseId = courtCaseMapping.nomisCourtCaseId,
            sentenceSeq = sentenceTermMapping.nomisSentenceSequence,
            termSeq = sentenceTermMapping.nomisTermSequence,
            request = dpsPeriodLength.toNomisSentenceTerm(isBreach = updateEvent.additionalInformation.isBreach == true),
          )
        } ?: run {
          telemetryMap["reason"] = "DPS sentence term $termId does not exist in RaS"
          telemetryClient.trackEvent("sentence-term-updated-ignored", telemetryMap, null)
        }
      }
    } else {
      telemetryMap["reason"] = "Sentence term updated in NOMIS"
      telemetryClient.trackEvent("sentence-term-updated-ignored", telemetryMap, null)
    }
  }

  suspend fun deleteSentence(createdEvent: SentenceCreatedEvent) {
    val dpsSentenceId = createdEvent.additionalInformation.sentenceId
    val dpsCaseId = createdEvent.additionalInformation.courtCaseId
    val offenderNo = createdEvent.personReference.identifiers.first { it.type == "NOMS" }.value
    val telemetryMap = mutableMapOf(
      "dpsCourtCaseId" to dpsCaseId,
      "dpsSentenceId" to dpsSentenceId,
      "offenderNo" to offenderNo,
    )
    if (isDpsCreated(createdEvent.additionalInformation.source)) {
      runCatching {
        courtCaseMappingService.getMappingGivenCourtCaseIdOrNull(dpsCaseId)?.also { mapping ->
          telemetryMap["nomisCourtCaseId"] = mapping.nomisCourtCaseId.toString()
          courtCaseMappingService.getMappingGivenSentenceIdOrNull(dpsSentenceId)?.also { sentenceMapping ->
            telemetryMap["nomisSentenceSeq"] = sentenceMapping.nomisSentenceSequence.toString()
            telemetryMap["nomisBookingId"] = sentenceMapping.nomisBookingId.toString()
            nomisApiService.deleteSentence(
              offenderNo = offenderNo,
              caseId = mapping.nomisCourtCaseId,
              sentenceSeq = sentenceMapping.nomisSentenceSequence,
            )
            tryToDeleteSentenceMapping(offenderNo, dpsSentenceId)
            telemetryClient.trackEvent("sentence-deleted-success", telemetryMap)
          } ?: also {
            telemetryMap["reason"] = "sentence mapping not found"
            telemetryClient.trackEvent("sentence-deleted-skipped", telemetryMap)
          }
        } ?: also {
          telemetryMap["reason"] = "no case mapping found for sentence - required for deletion"
          telemetryClient.trackEvent("sentence-deleted-skipped", telemetryMap)
        }
      }.onFailure { e ->
        telemetryClient.trackEvent("sentence-deleted-failed", telemetryMap)
        throw e
      }
    } else {
      telemetryMap["reason"] = "sentence deleted in nomis"
      telemetryClient.trackEvent("sentence-deleted-ignored", telemetryMap)
    }
  }

  suspend fun deleteSentenceTerm(createdEvent: PeriodLengthCreatedEvent) {
    val dpsSentenceId = createdEvent.additionalInformation.sentenceId
    val dpsTermId = createdEvent.additionalInformation.periodLengthId
    val dpsCaseId = createdEvent.additionalInformation.courtCaseId
    val offenderNo = createdEvent.personReference.identifiers.first { it.type == "NOMS" }.value
    val telemetryMap = mutableMapOf(
      "dpsCourtCaseId" to dpsCaseId,
      "dpsSentenceId" to dpsSentenceId,
      "dpsTermId" to dpsTermId,
      "offenderNo" to offenderNo,
    )
    if (isDpsCreated(createdEvent.additionalInformation.source)) {
      runCatching {
        courtCaseMappingService.getMappingGivenCourtCaseIdOrNull(dpsCaseId)?.also { mapping ->
          telemetryMap["nomisCourtCaseId"] = mapping.nomisCourtCaseId.toString()
          courtCaseMappingService.getMappingGivenSentenceTermIdOrNull(dpsTermId)?.also { sentenceTermMapping ->
            telemetryMap["nomisSentenceSeq"] = sentenceTermMapping.nomisSentenceSequence.toString()
            telemetryMap["nomisTermSeq"] = sentenceTermMapping.nomisTermSequence.toString()
            telemetryMap["nomisBookingId"] = sentenceTermMapping.nomisBookingId.toString()
            nomisApiService.deleteSentenceTerm(
              offenderNo = offenderNo,
              caseId = mapping.nomisCourtCaseId,
              sentenceSeq = sentenceTermMapping.nomisSentenceSequence,
              termSeq = sentenceTermMapping.nomisTermSequence,
            )
            tryToDeleteSentenceTermMapping(offenderNo, dpsTermId)
            telemetryClient.trackEvent("sentence-term-deleted-success", telemetryMap)
          } ?: also {
            telemetryMap["reason"] = "sentence term mapping not found"
            telemetryClient.trackEvent("sentence-term-deleted-skipped", telemetryMap)
          }
        } ?: also {
          telemetryMap["reason"] = "Parent entity case not found - required for deletion"
          telemetryClient.trackEvent("sentence-term-deleted-skipped", telemetryMap)
        }
      }.onFailure { e ->
        telemetryClient.trackEvent("sentence-term-deleted-failed", telemetryMap)
        throw e
      }
    } else {
      telemetryMap["reason"] = "sentence term deleted in nomis"
      telemetryClient.trackEvent("sentence-term-deleted-ignored", telemetryMap)
    }
  }

  private inline fun <reified T> String.fromJson(): T = jsonMapper.readValue(this)

  suspend fun refreshCaseReferences(createEvent: CaseReferencesUpdatedEvent) {
    val dpsCourtCaseId = createEvent.additionalInformation.courtCaseId
    val offenderNo = createEvent.personReference.identifiers.first { it.type == "NOMS" }.value
    val telemetryMap = mutableMapOf(
      "dpsCourtCaseId" to dpsCourtCaseId,
      "offenderNo" to offenderNo,
    )

    courtSentencingApiService.getCourtCaseOrNull(dpsCourtCaseId)?.also { dpsCourtCase ->
      courtCaseMappingService.getMappingGivenCourtCaseIdOrNull(dpsCourtCaseId = dpsCourtCaseId)
        ?.also { courtCaseMapping ->
          telemetryMap["nomisCourtCaseId"] = courtCaseMapping.nomisCourtCaseId.toString()
          val caseIdentifiers = dpsCourtCase.getNomisCaseIdentifiers()
          nomisApiService.refreshCaseReferences(
            offenderNo = offenderNo,
            nomisCourtCaseId = courtCaseMapping.nomisCourtCaseId,
            request = CaseIdentifierRequest(caseIdentifiers = caseIdentifiers),
          )
          telemetryMap["caseReferences"] = caseIdentifiers.toString()
          telemetryClient.trackEvent(
            "case-references-refreshed-success",
            telemetryMap,
            null,
          )
        } ?: let {
        telemetryMap["reason"] = "Missing DPS Case: $dpsCourtCaseId"
        telemetryClient.trackEvent(
          "case-references-refreshed-awaiting-parent",
          telemetryMap,
          null,
        )
        throw ParentEntityNotFoundRetry(
          "Attempt to refresh case references on a dps court case without a nomis mapping. Dps court case id: $dpsCourtCaseId not found",
        )
      }
    } ?: let {
      telemetryMap["reason"] = "DPS court case not found, possibly deleted"
      telemetryClient.trackEvent(
        "case-references-refreshed-ignored",
        telemetryMap,
        null,
      )
    }
  }

  fun LegacyCourtCase.getNomisCaseIdentifiers(): List<CaseIdentifier> {
    val caseReferences: List<CaseReferenceLegacyData> = this.caseReferences
    return caseReferences.map { caseReference ->
      CaseIdentifier(
        reference = caseReference.offenderCaseReference,
        createdDate = caseReference.updatedDate,
      )
    }
  }

  data class AdditionalInformation(
    val courtCaseId: String,
    val source: String,
  )

  data class CourtAppearanceAdditionalInformation(
    val courtAppearanceId: String,
    val source: String,
    val courtCaseId: String,
    val isOnFutureCourtAppearance: Boolean,
    val isBreach: Boolean? = false,
  )

  data class CourtChargeAdditionalInformation(
    val courtChargeId: String,
    val courtAppearanceId: String?,
    val source: String,
    val courtCaseId: String,
    val isOnFutureAppearance: Boolean? = false,
    val isBreach: Boolean? = false,
  )

  data class SentenceAdditionalInformation(
    val sentenceId: String,
    val courtAppearanceId: String,
    val source: String,
    val courtCaseId: String,
    val isBreach: Boolean? = false,
  )

  data class PeriodLengthAdditionalInformation(
    val sentenceId: String,
    val periodLengthId: String,
    val courtAppearanceId: String,
    val source: String,
    val courtCaseId: String,
    val isBreach: Boolean? = false,
  )

  data class CaseReferencesAdditionalInformation(
    val courtCaseId: String,
    val source: String,
  )

  data class RecallAdditionalInformation(
    val recallId: String,
    val previousRecallId: String?,
    val sentenceIds: List<String>,
    val source: String,
  )

  data class UpdateRecallAdditionalInformation(
    val recallId: String,
    val previousRecallId: String?,
    val sentenceIds: List<String>,
    val previousSentenceIds: List<String> = emptyList(),
    val source: String,
  )

  data class CourtCaseCreatedEvent(
    val additionalInformation: AdditionalInformation,
    val personReference: PersonReferenceList,
  )

  data class CourtAppearanceCreatedEvent(
    val additionalInformation: CourtAppearanceAdditionalInformation,
    val personReference: PersonReferenceList,
  )

  data class CourtChargeCreatedEvent(
    val additionalInformation: CourtChargeAdditionalInformation,
    val personReference: PersonReferenceList,
  )

  data class CaseReferencesUpdatedEvent(
    val additionalInformation: CaseReferencesAdditionalInformation,
    val personReference: PersonReferenceList,
  )

  data class SentenceCreatedEvent(
    val additionalInformation: SentenceAdditionalInformation,
    val personReference: PersonReferenceList,
  )

  data class PeriodLengthCreatedEvent(
    val additionalInformation: PeriodLengthAdditionalInformation,
    val personReference: PersonReferenceList,
  )

  data class RecallEvent(
    val additionalInformation: RecallAdditionalInformation,
    val personReference: PersonReferenceList,
  )

  data class UpdateRecallEvent(
    val additionalInformation: UpdateRecallAdditionalInformation,
    val personReference: PersonReferenceList,
  )

  private suspend fun retrieveParentCaseMapping(dpsCaseId: String): CourtCaseMappingDto {
    val mapping = courtCaseMappingService.getMappingGivenCourtCaseIdOrNull(dpsCaseId)
    return if (mapping != null) {
      mapping
    } else {
      throw AwaitParentEntityRetry(
        "Missing Dps case id: $dpsCaseId",
      )
    }
  }

  private suspend fun retrieveParentAppearanceMapping(dpsAppearanceId: String): CourtAppearanceMappingDto {
    val mapping = courtCaseMappingService.getMappingGivenCourtAppearanceIdOrNull(dpsAppearanceId)
    return if (mapping != null) {
      mapping
    } else {
      throw AwaitParentEntityRetry(
        "Missing Dps appearance id: $dpsAppearanceId",
      )
    }
  }

  private suspend fun retrieveParentChargeMapping(dpsChargeId: String): CourtChargeMappingDto {
    val mapping = courtCaseMappingService.getMappingGivenCourtChargeIdOrNull(dpsChargeId)
    return if (mapping != null) {
      mapping
    } else {
      throw AwaitParentEntityRetry(
        "Missing Dps charge id: $dpsChargeId",
      )
    }
  }

  private suspend fun retrieveParentSentenceMapping(dpsSentenceId: String, awaitParentLogText: String = "Missing Dps sentence id:"): SentenceMappingDto {
    val mapping = courtCaseMappingService.getMappingGivenSentenceIdOrNull(dpsSentenceId)
    return if (mapping != null) {
      mapping
    } else {
      throw AwaitParentEntityRetry(
        "$awaitParentLogText $dpsSentenceId",
      )
    }
  }

  private suspend fun retrieveParentSentenceTermMapping(dpsPeriodLengthId: String): SentenceTermMappingDto {
    val mapping = courtCaseMappingService.getMappingGivenSentenceTermIdOrNull(dpsPeriodLengthId)
    return if (mapping != null) {
      mapping
    } else {
      throw AwaitParentEntityRetry(
        "Missing Dps period length id: $dpsPeriodLengthId",
      )
    }
  }
}

fun LegacyCourtCase.toNomisCourtCase(): CreateCourtCaseRequest = CreateCourtCaseRequest(
  // shared dto - will always be present,
  startDate = this.startDate!!,
  // shared dto - will always be present,
  courtId = this.courtId!!,
  caseReference = this.caseReference,
  // new LEG_CASE_TYP on NOMIS - "Not Entered"
  legalCaseType = "NE",
  status = if (this.active) {
    "A"
  } else {
    "I"
  },
)

fun LegacyCourtCase.toNomisUpdateCourtCase(): UpdateCourtCaseRequest = UpdateCourtCaseRequest(
  status = if (this.active) {
    "A"
  } else {
    "I"
  },
)

fun LegacyCourtAppearance.toNomisCourtAppearance(
  courtEventChargesWithOutcomes: List<CourtEventChargeRequest>,
  isOnFutureCourtAppearance: Boolean,
  forceClone: Boolean = false,
  forcePreventClone: Boolean = false,
): CourtAppearanceRequest = CourtAppearanceRequest(
  eventDateTime = LocalDateTime.of(
    this.appearanceDate,
    LocalTime.parse(this.appearanceTime),
  ),
  courtEventType = this.nomisAppearanceTypeCode,
  courtId = this.courtCode,
  outcomeReasonCode = this.nomisOutcomeCode,
  nextEventDateTime = this.nextCourtAppearance?.let { next ->
    next.appearanceTime?.let {
      LocalDateTime.of(
        next.appearanceDate,
        LocalTime.parse(it),
      )
    } ?: LocalDateTime.of(
      next.appearanceDate,
      LocalTime.MIDNIGHT,
    )
  },
  courtEventChargesWithOutcomes = courtEventChargesWithOutcomes,
  nextCourtId = this.nextCourtAppearance?.courtId,
  comment = this.comments,
  futureAppearance = isOnFutureCourtAppearance,
  forceClone = forceClone,
  forcePreventClone = forcePreventClone,
  nextEventRequestFlag = this.dateToBeFixed,
)

fun LegacyCharge.toNomisCourtCharge(isOnFutureCourtAppearance: Boolean, isBreach: Boolean): OffenderChargeRequest = OffenderChargeRequest(
  offenceCode = this.offenceCode,
  offenceDate = this.offenceStartDate,
  offenceEndDate = this.offenceEndDate,
  resultCode1 = this.nomisOutcomeCode,
  futureAppearance = isOnFutureCourtAppearance,
  isBreach = isBreach,
  propertyValue = this.value,
)

fun LegacyCharge.toNomisCourtEventCharge(nomisChargeId: Long): CourtEventChargeRequest = CourtEventChargeRequest(
  offenderChargeId = nomisChargeId,
  resultCode1 = this.nomisOutcomeCode,
)

const val SENTENCE_LEVEL_IND = "IND"

fun LegacySentence.toNomisSentence(
  nomisChargeId: Long,
  nomisConsecutiveToSentenceSeq: Long?,
  nomisEventId: Long,
  isBreach: Boolean = false,
): CreateOrUpdateSentenceRequest = CreateOrUpdateSentenceRequest(
  offenderChargeIds = listOf(nomisChargeId),
  startDate = sentenceStartDate,
  // no end date provided,
  status = if (this.active) {
    "A"
  } else {
    "I"
  },
  sentenceCategory = this.sentenceCategory,
  sentenceCalcType = this.sentenceCalcType,
  sentenceLevel = SENTENCE_LEVEL_IND,
  fine = this.fineAmount,
  consecutiveToSentenceSeq = nomisConsecutiveToSentenceSeq,
  eventId = nomisEventId,
  isBreach = isBreach,
)

fun LegacyPeriodLength.toNomisSentenceTerm(isBreach: Boolean): SentenceTermRequest = SentenceTermRequest(
  years = this.periodYears,
  months = this.periodMonths,
  days = this.periodDays,
  weeks = this.periodWeeks,
  sentenceTermType = this.sentenceTermCode,
  lifeSentenceFlag = this.isLifeSentence ?: false,
  isBreach = isBreach,
)

private fun CourtChargeBatchUpdateMappingDto.hasAnyMappingsToUpdate(): Boolean = this.courtChargesToCreate.isNotEmpty() || this.courtChargesToDelete.isNotEmpty()

data class SentenceIdAndAdjustmentIds(
  val sentenceId: SentenceId,
  val adjustmentIds: List<Long>,
)

data class SyncSentenceAdjustment(
  val offenderNo: String,
  val sentences: List<SentenceIdAndAdjustmentIds>,
)

data class OffenderSentenceResynchronisationEvent(
  val sentenceSeq: Int,
  val dpsSentenceUuid: String,
  val offenderNo: String,
  val bookingId: Long,
  val caseId: Long,
  val dpsAppearanceUuid: String,
  val dpsConsecutiveSentenceUuid: String?,
)

data class OffenderCaseBookingResynchronisationEvent(
  val offenderNo: String,
  val fromBookingId: Long,
  val toBookingId: Long,
  val caseIds: List<Long>,
  val casesMoved: List<CaseBookingChanged>,
  val updatedMappings: CourtCaseBatchUpdateMappingResponseDto,
)

data class CaseBookingChanged(
  val caseId: Long,
  val sentences: List<SentenceBookingChanged>,
)

data class SentenceBookingChanged(
  val sentenceSequence: Int,
)

data class OffenderCaseResynchronisationEvent(
  val dpsCaseUuid: String,
  val offenderNo: String,
  val caseId: Long,
)

data class CourtCaseBatchUpdateAndCreateMappingsWrapper(
  val mappings: CourtCaseBatchUpdateAndCreateMappingDto,
  val offenderNo: String,
  val clonedClonedCourtCaseDetails: ClonedCourtCaseDetails?,
)

data class RecallAppearanceAndCreateMappingsWrapper(
  val sentenceAdjustmentsActivated: List<uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.SentenceIdAndAdjustmentIds>,
  val mappings: CourtAppearanceRecallMappingsDto,
  val offenderNo: String,
  val clonedClonedCourtCaseDetails: ClonedCourtCaseDetails?,
)

data class RecallAppearanceUpdateMappingsWrapper(
  val createdCourtEventIds: List<Long>,
  val updatedCourtEventIds: List<Long>,
  val dpsRecallId: String,
  val offenderNo: String,
)

data class ClonedCourtCaseDetails(
  val clonedCourtCaseIds: List<Long>,
  val fromBookingId: Long,
  val toBookingId: Long,
  val sentenceAdjustments: List<SentenceIdAndAdjustmentType>,
  val casesMoved: List<CaseBookingChanged>,
)

data class SentenceIdAndAdjustmentType(
  val sentenceId: SentenceId,
  val adjustmentIds: List<Long>,
)

data class SyncRecallBreachCourtAppearanceEvent(
  val offenderNo: String,
  val courtAppearanceId: Long,
)

fun BookingCourtCaseCloneResponse.toClonedCourtCaseDetails() = ClonedCourtCaseDetails(
  clonedCourtCaseIds = courtCases.map { it.sourceCourtCase.id },
  // there must always be at least once case cloned else we would never have a clone operation
  fromBookingId = courtCases.first().sourceCourtCase.bookingId,
  toBookingId = courtCases.first().courtCase.bookingId,
  sentenceAdjustments = sentenceAdjustments.map {
    SentenceIdAndAdjustmentType(
      sentenceId = it.sentenceId,
      adjustmentIds = it.adjustmentIds,
    )
  },
  casesMoved = courtCases.map {
    CaseBookingChanged(
      caseId = it.courtCase.id,
      sentences = it.courtCase.sentences.map { sentence ->
        SentenceBookingChanged(
          sentenceSequence = sentence.sentenceSeq.toInt(),
        )
      },
    )
  },
)

fun BookingCourtCaseCloneResponse.toCourtCaseBatchMappingDto(offenderNo: String): CourtCaseBatchUpdateAndCreateMappingsWrapper = CourtCaseBatchUpdateAndCreateMappingsWrapper(
  mappings =
  CourtCaseBatchUpdateAndCreateMappingDto(
    mappingsToCreate = CourtCaseBatchMappingDto(
      courtAppearances = emptyList(),
      courtCases = emptyList(),
      courtCharges = emptyList(),
      sentences = emptyList(),
      sentenceTerms = emptyList(),
      mappingType = CourtCaseBatchMappingDto.MappingType.DPS_CREATED,
    ),
    mappingsToUpdate = CourtCaseBatchUpdateMappingDto(
      courtCases = this.toCourtCases(),
      courtAppearances = this.toCourtAppearances(),
      courtCharges = this.toCourtCharges(),
      sentences = this.toSentences(),
      sentenceTerms = this.toSentenceTerms(),
    ),
  ),
  offenderNo = offenderNo,
  clonedClonedCourtCaseDetails = this.toClonedCourtCaseDetails(),
)

private fun BookingCourtCaseCloneResponse?.toCourtCases(): List<SimpleCourtSentencingIdPair> {
  val sourceCourtCases = this?.courtCases?.map { it.sourceCourtCase }
  val clonedCourtCases = this?.courtCases?.map { it.courtCase }

  return sourceCourtCases?.zip(clonedCourtCases!!)?.map { (source, cloned) ->
    SimpleCourtSentencingIdPair(
      fromNomisId = source.id,
      toNomisId = cloned.id,
    )
  } ?: emptyList()
}

private fun BookingCourtCaseCloneResponse?.toCourtCharges(): List<SimpleCourtSentencingIdPair> {
  val sourceCourtCharges = this?.courtCases?.flatMap { it.sourceCourtCase.offenderCharges }
  val clonedCourtCharges = this?.courtCases?.flatMap { it.courtCase.offenderCharges }

  return sourceCourtCharges?.zip(clonedCourtCharges!!)?.map { (source, cloned) ->
    SimpleCourtSentencingIdPair(
      fromNomisId = source.id,
      toNomisId = cloned.id,
    )
  } ?: emptyList()
}

private fun BookingCourtCaseCloneResponse?.toCourtAppearances(): List<SimpleCourtSentencingIdPair> {
  val sourceCourtAppearances = this?.courtCases?.flatMap { it.sourceCourtCase.courtEvents }
  val clonedCourtAppearances = this?.courtCases?.flatMap { it.courtCase.courtEvents }

  return sourceCourtAppearances?.zip(clonedCourtAppearances!!)?.map { (source, cloned) ->
    SimpleCourtSentencingIdPair(
      fromNomisId = source.id,
      toNomisId = cloned.id,
    )
  } ?: emptyList()
}

private fun BookingCourtCaseCloneResponse?.toSentences(): List<CourtSentenceIdPair> {
  val sourceSentences = this?.courtCases?.flatMap { it.sourceCourtCase.sentences }
  val clonedSentences = this?.courtCases?.flatMap { it.courtCase.sentences }

  return sourceSentences?.zip(clonedSentences!!)?.map { (source, cloned) ->
    CourtSentenceIdPair(
      fromNomisId = MappingSentenceId(
        nomisBookingId = source.bookingId,
        nomisSequence = source.sentenceSeq.toInt(),
      ),
      toNomisId = MappingSentenceId(
        nomisBookingId = cloned.bookingId,
        nomisSequence = cloned.sentenceSeq.toInt(),
      ),
    )
  } ?: emptyList()
}

private fun BookingCourtCaseCloneResponse?.toSentenceTerms(): List<CourtSentenceTermIdPair> {
  val sourceSentences = this?.courtCases?.flatMap { it.sourceCourtCase.sentences }
  val clonedSentences = this?.courtCases?.flatMap { it.courtCase.sentences }

  return sourceSentences?.zip(clonedSentences!!)?.flatMap { (source, cloned) ->
    source.sentenceTerms.zip(cloned.sentenceTerms).map { (sourceTerm, clonedTerm) ->
      CourtSentenceTermIdPair(
        fromNomisId = SentenceTermId(
          nomisSequence = sourceTerm.termSequence.toInt(),
          nomisSentenceId = MappingSentenceId(
            nomisBookingId = source.bookingId,
            nomisSequence = source.sentenceSeq.toInt(),
          ),
        ),
        toNomisId = SentenceTermId(
          nomisSequence = clonedTerm.termSequence.toInt(),
          nomisSentenceId = MappingSentenceId(
            nomisBookingId = cloned.bookingId,
            nomisSequence = cloned.sentenceSeq.toInt(),
          ),
        ),
      )
    }
  } ?: emptyList()
}

fun LocalDate?.asStringOrBlank(): String = this?.format(DateTimeFormatter.ISO_DATE) ?: ""
private fun LegacyRecall.hasReturnToCustodyDate() = returnToCustodyDate != null || revocationDate != null

fun CourtSentencingService.CourtCaseCreatedEvent.asTelemetry() = mutableMapOf(
  "dpsCourtCaseId" to additionalInformation.courtCaseId,
  "offenderNo" to eventOffenderNo(personReference),
)

fun CourtSentencingService.CourtAppearanceCreatedEvent.asTelemetry() = mutableMapOf(
  "dpsCourtCaseId" to additionalInformation.courtCaseId,
  "dpsCourtAppearanceId" to additionalInformation.courtAppearanceId,
  "offenderNo" to eventOffenderNo(personReference),
  "isBreach" to (additionalInformation.isBreach == true).toString(),
)

fun CourtSentencingService.CourtChargeCreatedEvent.asTelemetry() = mutableMapOf(
  "dpsChargeId" to additionalInformation.courtChargeId,
  "dpsCourtCaseId" to additionalInformation.courtCaseId,
  "isOnFutureAppearance" to (additionalInformation.isOnFutureAppearance == true).toString(),
  "dpsCourtAppearanceId" to (additionalInformation.courtAppearanceId ?: "null"),
  "offenderNo" to eventOffenderNo(personReference),
  "isBreach" to (additionalInformation.isBreach == true).toString(),
)

fun CourtSentencingService.SentenceCreatedEvent.asTelemetry() = mutableMapOf(
  "dpsCourtCaseId" to additionalInformation.courtCaseId,
  "dpsSentenceId" to additionalInformation.sentenceId,
  "dpsCourtAppearanceId" to additionalInformation.courtAppearanceId,
  "offenderNo" to eventOffenderNo(personReference),
)

fun CourtSentencingService.PeriodLengthCreatedEvent.asTelemetry() = mutableMapOf(
  "dpsCourtCaseId" to additionalInformation.courtCaseId,
  "dpsSentenceId" to additionalInformation.sentenceId,
  "dpsCourtAppearanceId" to additionalInformation.courtAppearanceId,
  "dpsTermId" to additionalInformation.periodLengthId,
  "offenderNo" to eventOffenderNo(personReference),
  "isBreach" to (additionalInformation.isBreach == true).toString(),
)

fun CourtSentencingService.RecallEvent.asTelemetry() = mutableMapOf(
  "dpsRecallId" to additionalInformation.recallId,
  "dpsPreviousRecallId" to (additionalInformation.previousRecallId ?: ""),
  "dpsSentenceIds" to additionalInformation.sentenceIds.joinToString(),
  "offenderNo" to eventOffenderNo(personReference),
)

fun eventOffenderNo(personRef: PersonReferenceList) = personRef.identifiers.first { it.type == "NOMS" }.value
