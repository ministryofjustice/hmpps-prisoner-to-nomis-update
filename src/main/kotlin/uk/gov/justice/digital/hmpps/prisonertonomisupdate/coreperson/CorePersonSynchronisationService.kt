package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson

import com.microsoft.applicationinsights.TelemetryClient
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.readValue
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonSynchronisationService.Companion.MappingTypes.CORE_PERSON_ADDRESS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonSynchronisationService.Companion.MappingTypes.CORE_PERSON_ALIAS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonSynchronisationService.Companion.MappingTypes.CORE_PERSON_CONTACT
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonSynchronisationService.Companion.MappingTypes.CORE_PERSON_IDENTIFIER
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonSynchronisationService.Companion.MappingTypes.CORE_PERSON_IDENTIFIER_MOVE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonSynchronisationService.Companion.MappingTypes.CORE_PERSON_RELIGION
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonIdentifierResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonReligionReadResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncPrisonAddress
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncPrisonAlias
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncPrisonContact
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.ParentEntityNotFoundRetry
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CorePersonAddressMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CorePersonAddressUsageMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CorePersonContactMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CorePersonContactMappingDto.NomisContactType
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.MovedOffenderIdentifierMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.OffenderAliasMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.OffenderIdentifierMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReligionMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CorePersonInsertReligionRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CorePersonMergeRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CorePersonReligionRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateCorePersonAliasRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateOffenderAddressRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateOffenderEmailRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateOffenderIdentifierRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateOffenderIdentifiersRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateOffenderPhoneRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.MovedOffenderIdentifier
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateCorePersonAliasRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateOffenderEmailRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateOffenderIdentifierRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateOffenderPhoneRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.CreateMappingRetryMessage
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.CreateMappingRetryable
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.PersonReferenceList
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.createMapping
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.synchronise
import java.util.UUID

@Service
class CorePersonSynchronisationService(
  private val telemetryClient: TelemetryClient,
  private val corePersonCprApiService: CorePersonCprApiService,
  private val corePersonNomisApiService: CorePersonNomisApiService,
  private val corePersonMappingApiService: CorePersonMappingApiService,
  private val corePersonRetryQueueService: CorePersonRetryQueueService,
  private val jsonMapper: JsonMapper,
) : CreateMappingRetryable {
  companion object {
    private val log: Logger = LoggerFactory.getLogger(this::class.java)

    enum class MappingTypes(val entityName: String) {
      CORE_PERSON_RELIGION("core-person-religion"),
      CORE_PERSON_ADDRESS("core-person-address"),
      CORE_PERSON_CONTACT("core-person-contact"),
      CORE_PERSON_IDENTIFIER("core-person-identifier"),
      CORE_PERSON_ALIAS("core-person-alias"),
      CORE_PERSON_IDENTIFIER_MOVE("core-person-identifier-move"),
      ;

      companion object {
        fun fromEntityName(entityName: String) = entries.find { it.entityName == entityName }
          ?: throw IllegalStateException("Mapping type $entityName does not exist")
      }
    }
  }

  suspend fun religionCreated(event: ReligionEvent, eventSource: EventSource?) {
    val prisonNumber = event.personReference.identifiers.first { it.type == "prisonNumber" }.value
    val cprReligionId = event.additionalInformation.cprReligionId.toString()
    val telemetryMap = mutableMapOf(
      "prisonNumber" to prisonNumber,
      "cprReligionId" to cprReligionId,
    )

    if (eventSource.didOriginateInCpr()) {
      synchronise {
        name = CORE_PERSON_RELIGION.entityName
        telemetryClient = this@CorePersonSynchronisationService.telemetryClient
        retryQueueService = corePersonRetryQueueService
        eventTelemetry = telemetryMap

        checkMappingDoesNotExist {
          corePersonMappingApiService.getReligionByCprIdOrNull(cprReligionId)
        }
        transform {
          val religion = corePersonCprApiService.getReligion(prisonNumber, cprReligionId)

          val nomisBeliefId = corePersonNomisApiService.insertReligion(prisonNumber, religion.toNomisCreateRequest())
          telemetryMap["nomisBeliefId"] = nomisBeliefId.toString()
          ReligionMappingDto(
            cprId = cprReligionId,
            nomisId = nomisBeliefId,
            nomisPrisonNumber = prisonNumber,
            mappingType = ReligionMappingDto.MappingType.DPS_CREATED,
          )
        }
        saveMapping { corePersonMappingApiService.createReligionMapping(it) }
      }
    } else {
      telemetryClient.trackEvent("${CORE_PERSON_RELIGION.entityName}-create-ignored", telemetryMap)
    }
  }

  suspend fun mergeReligions(toPrisonNumber: String) {
    val telemetryMap = mutableMapOf(
      "prisonNumber" to toPrisonNumber,
    )
    val cprReligions = corePersonCprApiService.getCorePersonReligionHistory(toPrisonNumber)
    if (cprReligions.isEmpty()) {
      telemetryClient.trackEvent("${CORE_PERSON_RELIGION.entityName}-merge-ignored", telemetryMap)
      return
    }
    val cprReligionIds = cprReligions.map { it.cprReligionId!! }
    val mappings = corePersonMappingApiService.updatePrisonNumberOnReligionMappingsByCprIds(toPrisonNumber, cprReligionIds)
    val missingMappings = cprReligionIds.toSet() - mappings.map { it.cprId }.toSet()
    if (missingMappings.isNotEmpty()) {
      throw IllegalStateException("Missing religion mappings for cpr religion ids: ${missingMappings.joinToString(", ")}")
    }
    val corePersonReligionRequests =
      mappings.map { outer ->
        CorePersonReligionRequest(outer.nomisId, cprReligions.first { it.cprReligionId == outer.cprId }.endDate)
      }
    if (corePersonReligionRequests.isNotEmpty()) {
      corePersonNomisApiService.mergeReligions(toPrisonNumber, CorePersonMergeRequest(corePersonReligionRequests))
    }
    telemetryClient.trackEvent("${CORE_PERSON_RELIGION.entityName}-merged-success", telemetryMap)
  }

  suspend fun addressCreated(event: AddressEvent, eventSource: EventSource?) {
    val prisonNumber = event.personReference.identifiers.first { it.type == "prisonNumber" }.value
    val cprAddressId = event.additionalInformation.cprAddressId.toString()
    val telemetryMap = mutableMapOf(
      "prisonNumber" to prisonNumber,
      "cprAddressId" to cprAddressId,
    )

    if (!eventSource.didOriginateInCpr()) {
      telemetryClient.trackEvent("${CORE_PERSON_ADDRESS.entityName}-create-ignored", telemetryMap)
      return
    }

    synchronise {
      name = CORE_PERSON_ADDRESS.entityName
      telemetryClient = this@CorePersonSynchronisationService.telemetryClient
      retryQueueService = corePersonRetryQueueService
      eventTelemetry = telemetryMap

      checkMappingDoesNotExist {
        corePersonMappingApiService.getByCprAddressIdOrNull(cprAddressId)
      }
      transform {
        val cprAddress = corePersonCprApiService.getPrisonerAddress(prisonNumber, cprAddressId)
        val nomisAddressId = corePersonNomisApiService.createOffenderAddress(prisonNumber, cprAddress.toNomisCreateRequest()).addressId
        telemetryMap["nomisAddressId"] = nomisAddressId.toString()

        CorePersonAddressMappingDto(
          cprId = cprAddressId,
          nomisId = nomisAddressId,
          nomisPrisonNumber = prisonNumber,
          mappingType = CorePersonAddressMappingDto.MappingType.CPR_CREATED,
          addressUsageMappings = cprAddress.addressUsage.map {
            CorePersonAddressUsageMappingDto(
              it.cprAddressUsageId!!,
              nomisAddressId,
              addressUsageCode = it.addressUsageCode.name,
              nomisPrisonNumber = prisonNumber,
              mappingType = CorePersonAddressUsageMappingDto.MappingType.CPR_CREATED,
            )
          },
        )
      }
      saveMapping { corePersonMappingApiService.createAddressMapping(it) }
    }
  }

  suspend fun contactCreated(event: ContactEvent, eventSource: EventSource?) {
    val prisonNumber = event.personReference.identifiers.first { it.type == "prisonNumber" }.value
    val cprContactId = event.additionalInformation.cprContactId.toString()
    val telemetryMap = mutableMapOf(
      "prisonNumber" to prisonNumber,
      "cprContactId" to cprContactId,
    )

    if (!eventSource.didOriginateInCpr()) {
      telemetryClient.trackEvent("${CORE_PERSON_CONTACT.entityName}-create-ignored", telemetryMap)
      return
    }

    synchronise {
      name = CORE_PERSON_CONTACT.entityName
      telemetryClient = this@CorePersonSynchronisationService.telemetryClient
      retryQueueService = corePersonRetryQueueService
      eventTelemetry = telemetryMap

      checkMappingDoesNotExist {
        corePersonMappingApiService.getByCprContactIdOrNull(cprContactId)
      }
      transform {
        val cprContact = corePersonCprApiService.getPrisonerContact(prisonNumber, cprContactId)
        val contactValue = cprContact.value ?: throw IllegalStateException("Contact $cprContactId for $prisonNumber has no value")
        val (nomisContactType, nomisId) = if (cprContact.type == SyncPrisonContact.Type.EMAIL) {
          NomisContactType.EMAIL to corePersonNomisApiService.createOffenderEmail(
            prisonNumber,
            CreateOffenderEmailRequest(email = contactValue),
          ).emailAddressId
        } else {
          val phoneRequest = CreateOffenderPhoneRequest(
            number = contactValue,
            extension = cprContact.extension,
            typeCode = cprContact.type.toNomisPhoneType(),
          )
          if (cprContact.cprAddressId != null) {
            val mapping = corePersonMappingApiService.getByCprAddressIdOrNull(cprContact.cprAddressId)
              ?: throw ParentEntityNotFoundRetry("No mapping found for CPR address ID ${cprContact.cprAddressId}")
            NomisContactType.PHONE to corePersonNomisApiService.createOffenderAddressPhone(
              prisonNumber,
              mapping.nomisId,
              phoneRequest,
            ).phoneId
          } else {
            NomisContactType.PHONE to corePersonNomisApiService.createOffenderPhone(
              prisonNumber,
              phoneRequest,
            ).phoneId
          }
        }
        telemetryMap["nomisContactType"] = nomisContactType.value
        telemetryMap["nomisId"] = nomisId.toString()

        CorePersonContactMappingDto(
          cprId = cprContactId,
          nomisId = nomisId,
          nomisContactType = nomisContactType,
          nomisPrisonNumber = prisonNumber,
          mappingType = CorePersonContactMappingDto.MappingType.CPR_CREATED,
        )
      }
      saveMapping { corePersonMappingApiService.createContactMapping(it) }
    }
  }

  suspend fun contactUpdated(event: ContactEvent, eventSource: EventSource?) {
    val prisonNumber = event.personReference.identifiers.first { it.type == "prisonNumber" }.value
    val cprContactId = event.additionalInformation.cprContactId.toString()
    val telemetryMap = mutableMapOf(
      "prisonNumber" to prisonNumber,
      "cprContactId" to cprContactId,
    )

    if (!eventSource.didOriginateInCpr()) {
      telemetryClient.trackEvent("${CORE_PERSON_CONTACT.entityName}-update-ignored", telemetryMap)
      return
    }

    runCatching {
      val mapping = corePersonMappingApiService.getByCprContactId(cprContactId).also {
        telemetryMap["nomisContactType"] = it.nomisContactType.value
        telemetryMap["nomisId"] = it.nomisId.toString()
      }
      val cprContact = corePersonCprApiService.getPrisonerContact(prisonNumber, cprContactId)
      val contactValue = cprContact.value ?: throw IllegalStateException("Contact $cprContactId for $prisonNumber has no value")
      val cprContactType = if (cprContact.type == SyncPrisonContact.Type.EMAIL) NomisContactType.EMAIL else NomisContactType.PHONE
      if (cprContactType != mapping.nomisContactType) {
        throw IllegalStateException("Contact $cprContactId for $prisonNumber has changed from ${mapping.nomisContactType} to $cprContactType")
      }
      when (mapping.nomisContactType) {
        NomisContactType.EMAIL -> corePersonNomisApiService.updateOffenderEmail(
          prisonNumber,
          mapping.nomisId,
          UpdateOffenderEmailRequest(email = contactValue),
        )
        NomisContactType.PHONE -> {
          val phoneRequest = UpdateOffenderPhoneRequest(
            number = contactValue,
            extension = cprContact.extension,
            typeCode = cprContact.type.toNomisPhoneType(),
          )
          if (cprContact.cprAddressId != null) {
            val addressMapping = corePersonMappingApiService.getByCprAddressIdOrNull(cprContact.cprAddressId)
              ?: throw ParentEntityNotFoundRetry("No mapping found for CPR address ID ${cprContact.cprAddressId}")
            corePersonNomisApiService.updateOffenderAddressPhone(
              prisonNumber,
              addressMapping.nomisId,
              mapping.nomisId,
              phoneRequest,
            )
          } else {
            corePersonNomisApiService.updateOffenderPhone(
              prisonNumber,
              mapping.nomisId,
              phoneRequest,
            )
          }
        }
      }
    }.onSuccess {
      telemetryClient.trackEvent("${CORE_PERSON_CONTACT.entityName}-update-success", telemetryMap)
    }.onFailure { e ->
      telemetryClient.trackEvent("${CORE_PERSON_CONTACT.entityName}-update-failed", telemetryMap + ("reason" to (e.message ?: e.javaClass.name)))
      throw e
    }
  }

  suspend fun identifiersCreated(event: IdentifiersEvent, eventSource: EventSource?) {
    val prisonNumber = event.personReference.identifiers.first { it.type == "prisonNumber" }.value
    val cprIdentifierIds = event.additionalInformation.identifiers.map { it.cprIdentifierId.toString() }
    val telemetryMap = mutableMapOf(
      "prisonNumber" to prisonNumber,
      "cprIdentifierIds" to cprIdentifierIds.joinToString(),
    )

    if (!eventSource.didOriginateInCpr()) {
      telemetryClient.trackEvent("${CORE_PERSON_IDENTIFIER.entityName}-create-ignored", telemetryMap)
      return
    }

    // on a retry some identifiers may have already been created and mapped
    val unmappedCprIdentifierIds = cprIdentifierIds.filter { corePersonMappingApiService.getByCprIdentifierIdOrNull(it) == null }
    if (unmappedCprIdentifierIds.isEmpty()) {
      telemetryClient.trackEvent("${CORE_PERSON_IDENTIFIER.entityName}-create-duplicate", telemetryMap)
      return
    }

    val createdIdentifiers = runCatching {
      val allCprIdentifiers = corePersonCprApiService.getPrisonerIdentifiers(prisonNumber).associateBy { it.cprIdentifierId }
      val cprIdentifiers = unmappedCprIdentifierIds.map {
        allCprIdentifiers[it] ?: throw IllegalStateException("Identifier $it not found in CPR for prisoner $prisonNumber")
      }
      val response = corePersonNomisApiService.createOffenderIdentifiers(
        prisonNumber,
        CreateOffenderIdentifiersRequest(identifiers = cprIdentifiers.map { it.toNomisCreateRequest() }),
      )
      if (response.identifiers.size != cprIdentifiers.size) {
        throw IllegalStateException("Requested ${cprIdentifiers.size} identifiers to be created in NOMIS but ${response.identifiers.size} were returned")
      }
      unmappedCprIdentifierIds.zip(response.identifiers).map { (cprIdentifierId, nomisIdentifier) ->
        OffenderIdentifierMappingDto(
          cprId = cprIdentifierId,
          nomisOffenderId = response.offenderId,
          nomisIdentifierSequence = nomisIdentifier.sequence.toInt(),
          nomisPrisonNumber = prisonNumber,
          mappingType = OffenderIdentifierMappingDto.MappingType.CPR_CREATED,
        )
      }
    }.onFailure {
      telemetryClient.trackEvent(
        "${CORE_PERSON_IDENTIFIER.entityName}-create-failed",
        telemetryMap + ("reason" to (it.message ?: it.javaClass.name)),
      )
    }.getOrThrow()

    createdIdentifiers.forEach { mapping ->
      val identifierTelemetry = mapOf(
        "prisonNumber" to prisonNumber,
        "cprIdentifierId" to mapping.cprId,
        "nomisOffenderId" to mapping.nomisOffenderId.toString(),
        "nomisIdentifierSequence" to mapping.nomisIdentifierSequence.toString(),
      )
      createMapping(
        mapping = mapping,
        telemetryClient = telemetryClient,
        postMapping = { corePersonMappingApiService.createIdentifierMapping(it) },
        eventTelemetry = identifierTelemetry,
        retryQueueService = corePersonRetryQueueService,
        name = CORE_PERSON_IDENTIFIER.entityName,
        log = log,
      ).onSuccess {
        telemetryClient.trackEvent("${CORE_PERSON_IDENTIFIER.entityName}-create-success", identifierTelemetry)
      }
    }
  }

  suspend fun identifierUpdated(event: IdentifierEvent, eventSource: EventSource?) {
    val prisonNumber = event.personReference.identifiers.first { it.type == "prisonNumber" }.value
    val cprIdentifierId = event.additionalInformation.cprIdentifierId.toString()
    val telemetryMap = mutableMapOf(
      "prisonNumber" to prisonNumber,
      "cprIdentifierId" to cprIdentifierId,
    )

    if (!eventSource.didOriginateInCpr()) {
      telemetryClient.trackEvent("${CORE_PERSON_IDENTIFIER.entityName}-update-ignored", telemetryMap)
      return
    }

    runCatching {
      val mapping = corePersonMappingApiService.getByCprIdentifierId(cprIdentifierId).also {
        telemetryMap["nomisOffenderId"] = it.nomisOffenderId.toString()
        telemetryMap["nomisIdentifierSequence"] = it.nomisIdentifierSequence.toString()
      }
      val cprIdentifier = corePersonCprApiService.getPrisonerIdentifier(prisonNumber, cprIdentifierId)
      corePersonNomisApiService.updateOffenderIdentifier(
        offenderId = mapping.nomisOffenderId,
        sequence = mapping.nomisIdentifierSequence.toLong(),
        request = cprIdentifier.toNomisUpdateRequest(),
      )
    }.onSuccess {
      telemetryClient.trackEvent("${CORE_PERSON_IDENTIFIER.entityName}-update-success", telemetryMap)
    }.onFailure { e ->
      telemetryClient.trackEvent("${CORE_PERSON_IDENTIFIER.entityName}-update-failed", telemetryMap + ("reason" to (e.message ?: e.javaClass.name)))
      throw e
    }
  }

  suspend fun aliasCreated(event: AliasEvent, eventSource: EventSource?) {
    val prisonNumber = event.personReference.identifiers.first { it.type == "prisonNumber" }.value
    val cprAliasId = event.additionalInformation.cprAliasId.toString()
    val telemetryMap = mutableMapOf(
      "prisonNumber" to prisonNumber,
      "cprAliasId" to cprAliasId,
    )

    if (!eventSource.didOriginateInCpr()) {
      telemetryClient.trackEvent("${CORE_PERSON_ALIAS.entityName}-create-ignored", telemetryMap)
      return
    }

    synchronise {
      name = CORE_PERSON_ALIAS.entityName
      telemetryClient = this@CorePersonSynchronisationService.telemetryClient
      retryQueueService = corePersonRetryQueueService
      eventTelemetry = telemetryMap

      checkMappingDoesNotExist {
        corePersonMappingApiService.getByCprAliasIdOrNull(cprAliasId)
      }
      transform {
        val cprAlias = corePersonCprApiService.getPrisonerAlias(prisonNumber, cprAliasId)
        val response = corePersonNomisApiService.createAlias(
          prisonNumber = prisonNumber,
          request = cprAlias.toNomisCreateRequest(),
        )
        val nomisOffenderId = response.offenderId
        telemetryMap["nomisOffenderId"] = nomisOffenderId.toString()
        telemetryMap["workingName"] = cprAlias.isPrimary.toString()
        telemetryMap["movedIdentifierCount"] = response.movedIdentifiers.size.toString()
        moveIdentifierMappings(response.movedIdentifiers, telemetryMap)

        OffenderAliasMappingDto(
          cprId = cprAliasId,
          nomisOffenderId = nomisOffenderId,
          nomisPrisonNumber = prisonNumber,
          mappingType = OffenderAliasMappingDto.MappingType.CPR_CREATED,
        )
      }
      saveMapping { corePersonMappingApiService.createAliasMapping(it) }
    }
  }

  suspend fun aliasUpdated(event: AliasEvent, eventSource: EventSource?) {
    val prisonNumber = event.personReference.identifiers.first { it.type == "prisonNumber" }.value
    val cprAliasId = event.additionalInformation.cprAliasId.toString()
    val telemetryMap = mutableMapOf(
      "prisonNumber" to prisonNumber,
      "cprAliasId" to cprAliasId,
    )

    if (!eventSource.didOriginateInCpr()) {
      telemetryClient.trackEvent("${CORE_PERSON_ALIAS.entityName}-update-ignored", telemetryMap)
      return
    }

    runCatching {
      val mapping = corePersonMappingApiService.getByCprAliasId(cprAliasId).also {
        telemetryMap["nomisOffenderId"] = it.nomisOffenderId.toString()
      }
      val cprAlias = corePersonCprApiService.getPrisonerAlias(prisonNumber, cprAliasId)
      val response = corePersonNomisApiService.updateAlias(
        offenderId = mapping.nomisOffenderId,
        request = cprAlias.toNomisUpdateRequest(),
      )
      telemetryMap["workingName"] = cprAlias.isPrimary.toString()
      telemetryMap["movedIdentifierCount"] = response.movedIdentifiers.size.toString()
      // NOMIS only reports the moves once, so a failure to move the mappings is retried on its own rather than repeating the update
      moveIdentifierMappings(response.movedIdentifiers, telemetryMap)
    }.onSuccess {
      telemetryClient.trackEvent("${CORE_PERSON_ALIAS.entityName}-update-success", telemetryMap)
    }.onFailure { e ->
      telemetryClient.trackEvent("${CORE_PERSON_ALIAS.entityName}-update-failed", telemetryMap + ("reason" to (e.message ?: e.javaClass.name)))
      throw e
    }
  }

  private suspend fun moveIdentifierMappings(movedIdentifiers: List<MovedOffenderIdentifier>, eventTelemetry: Map<String, String>) {
    if (movedIdentifiers.isEmpty()) return
    val telemetry = eventTelemetry.toMap()
    createMapping(
      mapping = MovedIdentifierMappings(movedIdentifiers.map { it.toMappingDto() }),
      telemetryClient = telemetryClient,
      postMapping = { corePersonMappingApiService.moveIdentifierMappings(it.moves) },
      eventTelemetry = telemetry,
      retryQueueService = corePersonRetryQueueService,
      name = CORE_PERSON_IDENTIFIER_MOVE.entityName,
      log = log,
    ).onSuccess {
      telemetryClient.trackEvent("${CORE_PERSON_IDENTIFIER_MOVE.entityName}-success", telemetry)
    }
  }

  override suspend fun retryCreateMapping(message: String) {
    val baseMapping: CreateMappingRetryMessage<*> = message.fromJson()
    when (MappingTypes.fromEntityName(baseMapping.entityName)) {
      CORE_PERSON_RELIGION -> createReligionMapping(message.fromJson())
      CORE_PERSON_ADDRESS -> createAddressMapping(message.fromJson())
      CORE_PERSON_CONTACT -> createContactMapping(message.fromJson())
      CORE_PERSON_IDENTIFIER -> createIdentifierMapping(message.fromJson())
      CORE_PERSON_ALIAS -> createAliasMapping(message.fromJson())
      CORE_PERSON_IDENTIFIER_MOVE -> moveIdentifierMappings(message.fromJson())
    }
  }

  suspend fun createAddressMapping(message: CreateMappingRetryMessage<CorePersonAddressMappingDto>) {
    corePersonMappingApiService.createAddressMapping(message.mapping).also {
      telemetryClient.trackEvent(
        "${CORE_PERSON_ADDRESS.entityName}-create-success",
        message.telemetryAttributes,
      )
    }
  }

  suspend fun createReligionMapping(message: CreateMappingRetryMessage<ReligionMappingDto>) {
    corePersonMappingApiService.createReligionMapping(message.mapping).also {
      telemetryClient.trackEvent(
        "${CORE_PERSON_RELIGION.entityName}-create-success",
        message.telemetryAttributes,
      )
    }
  }

  suspend fun createContactMapping(message: CreateMappingRetryMessage<CorePersonContactMappingDto>) {
    corePersonMappingApiService.createContactMapping(message.mapping).also {
      telemetryClient.trackEvent(
        "${CORE_PERSON_CONTACT.entityName}-create-success",
        message.telemetryAttributes,
      )
    }
  }

  suspend fun createIdentifierMapping(message: CreateMappingRetryMessage<OffenderIdentifierMappingDto>) {
    corePersonMappingApiService.createIdentifierMapping(message.mapping).also {
      telemetryClient.trackEvent(
        "${CORE_PERSON_IDENTIFIER.entityName}-create-success",
        message.telemetryAttributes,
      )
    }
  }

  suspend fun createAliasMapping(message: CreateMappingRetryMessage<OffenderAliasMappingDto>) {
    corePersonMappingApiService.createAliasMapping(message.mapping).also {
      telemetryClient.trackEvent(
        "${CORE_PERSON_ALIAS.entityName}-create-success",
        message.telemetryAttributes,
      )
    }
  }

  suspend fun moveIdentifierMappings(message: CreateMappingRetryMessage<MovedIdentifierMappings>) {
    corePersonMappingApiService.moveIdentifierMappings(message.mapping.moves).also {
      telemetryClient.trackEvent(
        "${CORE_PERSON_IDENTIFIER_MOVE.entityName}-success",
        message.telemetryAttributes,
      )
    }
  }

  data class MovedIdentifierMappings(
    val moves: List<MovedOffenderIdentifierMappingDto>,
  )

  data class ReligionEvent(
    val eventType: String,
    val additionalInformation: CprReligionCreatedInfo,
    val personReference: PersonReferenceList,
  )

  data class CprReligionCreatedInfo(
    val cprReligionId: UUID,
  )

  data class ContactEvent(
    val eventType: String,
    val additionalInformation: CprContactInfo,
    val personReference: PersonReferenceList,
  )

  data class CprContactInfo(
    val cprContactId: UUID,
  )

  data class AddressEvent(
    val eventType: String,
    val additionalInformation: CprAddressInfo,
    val personReference: PersonReferenceList,
  )

  data class CprAddressInfo(
    val cprAddressId: UUID,
  )

  data class IdentifiersEvent(
    val eventType: String,
    val additionalInformation: CprIdentifiersInfo,
    val personReference: PersonReferenceList,
  )

  data class CprIdentifiersInfo(
    val identifiers: List<CprIdentifierInfo>,
  )

  data class CprIdentifierInfo(
    val cprIdentifierId: UUID,
    val cprAliasId: UUID,
  )

  data class IdentifierEvent(
    val eventType: String,
    val additionalInformation: CprIdentifierInfo,
    val personReference: PersonReferenceList,
  )

  data class AliasEvent(
    val eventType: String,
    val additionalInformation: CprAliasInfo,
    val personReference: PersonReferenceList,
  )

  data class CprAliasInfo(
    val cprAliasId: UUID,
  )

  private inline fun <reified T> String.fromJson(): T = jsonMapper.readValue(this)
}

private fun PrisonReligionReadResponse.toNomisCreateRequest() = CorePersonInsertReligionRequest(
  beliefCode = religion.religionCode.value,
  startDate = religion.startDate,
  comments = religion.comments,
)

private fun SyncPrisonAddress.toNomisCreateRequest() = CreateOffenderAddressRequest(
  primaryAddress = isPrimary,
  mailAddress = isMail ?: false,
  flat = subBuildingName,
  premise = buildingName,
  street = thoroughfareName,
  locality = dependentLocality,
  postcode = postcode,
  city = postTown,
  county = county,
  countryCode = countryCode?.value?.toNomisCountryCode(),
  noFixedAddress = noFixedAbode,
  comment = comment,
  startDate = startDate,
  endDate = endDate,
  addressUsages = this.addressUsage.map { it.addressUsageCode.name }.toSet(),
)

private fun PrisonIdentifierResponse.toNomisCreateRequest() = CreateOffenderIdentifierRequest(
  type = type.value.toNomisIdentifierType(),
  identifier = value,
  issuedAuthority = comment,
  verified = verified ?: false,
)

// identifier type cannot be changed in NOMIS, and a null verified flag leaves it unchanged
private fun PrisonIdentifierResponse.toNomisUpdateRequest() = UpdateOffenderIdentifierRequest(
  identifier = value,
  issuedAuthority = comment,
  verified = verified,
)

private fun SyncPrisonAlias.middleNameParts(): List<String> = middleNames?.trim()?.split(Regex("\\s+"), limit = 2)?.filter { it.isNotBlank() }.orEmpty()

private fun SyncPrisonAlias.toNomisCreateRequest(): CreateCorePersonAliasRequest {
  val middleNameParts = middleNameParts()
  return CreateCorePersonAliasRequest(
    firstName = firstName.required("firstName"),
    lastName = lastName.required("lastName"),
    dateOfBirth = dateOfBirth.required("dateOfBirth"),
    sexCode = sexCode.required("sexCode").value.toNomisSexCode(),
    middleName1 = middleNameParts.getOrNull(0),
    middleName2 = middleNameParts.getOrNull(1),
    titleCode = titleCode?.value?.toNomisTitleCode(),
    suffixCode = suffix?.value?.toNomisSuffixCode(),
    ethnicityCode = ethnicity?.value?.toNomisEthnicityCode(),
    nameTypeCode = nameType?.value?.toNomisNameTypeCode(),
    birthPlace = birthPlace,
    birthCountryCode = birthCountry?.value?.toNomisCountryCode(),
    workingName = isPrimary,
  )
}

private fun SyncPrisonAlias.toNomisUpdateRequest(): UpdateCorePersonAliasRequest {
  val middleNameParts = middleNameParts()
  return UpdateCorePersonAliasRequest(
    firstName = firstName.required("firstName"),
    lastName = lastName.required("lastName"),
    dateOfBirth = dateOfBirth.required("dateOfBirth"),
    sexCode = sexCode.required("sexCode").value.toNomisSexCode(),
    middleName1 = middleNameParts.getOrNull(0),
    middleName2 = middleNameParts.getOrNull(1),
    titleCode = titleCode?.value?.toNomisTitleCode(),
    suffixCode = suffix?.value?.toNomisSuffixCode(),
    ethnicityCode = ethnicity?.value?.toNomisEthnicityCode(),
    nameTypeCode = nameType?.value?.toNomisNameTypeCode(),
    birthPlace = birthPlace,
    birthCountryCode = birthCountry?.value?.toNomisCountryCode(),
    workingName = isPrimary,
  )
}

private fun MovedOffenderIdentifier.toMappingDto() = MovedOffenderIdentifierMappingDto(
  oldOffenderId = oldOffenderId,
  oldSequence = oldSequence.toInt(),
  newOffenderId = newOffenderId,
  newSequence = newSequence.toInt(),
)

private fun <T> T?.required(field: String): T = this ?: throw IllegalStateException("Alias is missing mandatory field $field")

// The following CPR to NOMIS code translations are the reverse of those used when migrating aliases to CPR
private fun String.toNomisTitleCode(): String = when (this) {
  "DME" -> "DAME"
  "LDY" -> "LADY"
  "LRD" -> "LORD"
  else -> this
}

private fun String.toNomisSexCode(): String = if (this == "N") "NK" else this

private fun String.toNomisEthnicityCode(): String = if (this == "W5") "W10" else this

private fun String.toNomisSuffixCode(): String = when (this) {
  "Junior" -> "JR"
  "Senior" -> "SR"
  else -> this
}

private fun String.toNomisNameTypeCode(): String = if (this == "ALIAS") "A" else this

// reverse of the identifier type mapping performed when migrating from NOMIS to CPR
private fun String.toNomisIdentifierType(): String = when (this) {
  "PORT_REF" -> "PORT REF"
  "SHARED_ALIAS" -> "SHARED ALIAS"
  else -> this
}

// NOMIS and CPR have slightly different country codes so need to translate
private fun String.toNomisCountryCode(): String = when (this) {
  "IMN" -> "IOM"
  "ROU" -> "ROM"
  else -> this
}

// NOMIS and CPR have slightly different phone type codes so need to translate
private fun SyncPrisonContact.Type.toNomisPhoneType(): String = if (this == SyncPrisonContact.Type.MOBILE) "MOB" else value
