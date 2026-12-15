package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.awaitBodilessEntity
import reactor.util.context.Context
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodilessEntityOrThrowOnConflict
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyOrNullForNotFound
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyWithRetry
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.api.CorePersonAddressMappingResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.api.CorePersonAliasMappingResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.api.CorePersonContactMappingResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.api.CorePersonIdentifierMappingResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.api.ReligionResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CorePersonAddressMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.CorePersonContactMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.MovedOffenderIdentifierMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.OffenderAliasMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.OffenderIdentifierMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReligionMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService

@Service
class CorePersonMappingApiService(
  @Qualifier("mappingWebClient") webClient: WebClient,
  retryApiService: RetryApiService,
) {
  private val contactApi = CorePersonContactMappingResourceApi(webClient)
  private val addressApi = CorePersonAddressMappingResourceApi(webClient)
  private val religionApi = ReligionResourceApi(webClient)
  private val identifierApi = CorePersonIdentifierMappingResourceApi(webClient)
  private val aliasApi = CorePersonAliasMappingResourceApi(webClient)

  private val corePersonBackoffSpec = retryApiService.getBackoffSpec().withRetryContext(
    Context.of("api", "CorePersonMappingApiService"),
  )
  private val religionBackoffSpec = retryApiService.getBackoffSpec().withRetryContext(
    Context.of("api", "CorePersonMappingApiService-religion"),
  )

  suspend fun getByCprContactIdOrNull(cprContactId: String): CorePersonContactMappingDto? = contactApi
    .prepare(contactApi.getCorePersonContactMappingByCprIdRequestConfig(cprContactId))
    .retrieve()
    .awaitBodyOrNullForNotFound(corePersonBackoffSpec)

  suspend fun getByCprContactId(cprContactId: String): CorePersonContactMappingDto = contactApi
    .getCorePersonContactMappingByCprId(cprContactId)
    .awaitBodyWithRetry(corePersonBackoffSpec)

  suspend fun createContactMapping(mapping: CorePersonContactMappingDto) = contactApi
    .prepare(contactApi.createCorePersonContactMappingRequestConfig(mapping))
    .retrieve()
    .awaitBodilessEntityOrThrowOnConflict()

  suspend fun getByCprAddressIdOrNull(cprAddressId: String): CorePersonAddressMappingDto? = addressApi
    .getAddressMappingByCprId(cprAddressId)
    .awaitBodyOrNullForNotFound()

  suspend fun createAddressMapping(mapping: CorePersonAddressMappingDto) = addressApi
    .prepare(addressApi.createCorePersonAddressMappingRequestConfig(mapping))
    .retrieve()
    .awaitBodilessEntityOrThrowOnConflict()

  suspend fun updatePrisonNumberOnReligionMappingsByCprIds(prisonNumber: String, cprReligionIds: List<String>): List<ReligionMappingDto> = religionApi
    .updatePrisonNumberOnReligionMappingsByCprIds(prisonNumber, cprReligionIds)
    .awaitBodyWithRetry(retrySpec = religionBackoffSpec)

  suspend fun getReligionByCprIdOrNull(cprReligionId: String): ReligionMappingDto? = religionApi
    .prepare(religionApi.getReligionMappingByCprIdRequestConfig(cprReligionId))
    .retrieve()
    .awaitBodyOrNullForNotFound()

  suspend fun createReligionMapping(mapping: ReligionMappingDto) = religionApi
    .prepare(religionApi.createReligionMappingRequestConfig(mapping))
    .retrieve()
    .awaitBodilessEntityOrThrowOnConflict()

  suspend fun getByCprIdentifierIdOrNull(cprIdentifierId: String): OffenderIdentifierMappingDto? = identifierApi
    .prepare(identifierApi.getOffenderIdentifierMappingByCprIdRequestConfig(cprIdentifierId))
    .retrieve()
    .awaitBodyOrNullForNotFound(corePersonBackoffSpec)

  suspend fun getByCprIdentifierId(cprIdentifierId: String): OffenderIdentifierMappingDto = identifierApi
    .getOffenderIdentifierMappingByCprId(cprIdentifierId)
    .awaitBodyWithRetry(corePersonBackoffSpec)

  suspend fun getByCprAliasId(cprAliasId: String): OffenderAliasMappingDto = aliasApi
    .getOffenderAliasMappingByCprId(cprAliasId)
    .awaitBodyWithRetry(corePersonBackoffSpec)

  suspend fun getByCprAliasIdOrNull(cprAliasId: String): OffenderAliasMappingDto? = aliasApi
    .prepare(aliasApi.getOffenderAliasMappingByCprIdRequestConfig(cprAliasId))
    .retrieve()
    .awaitBodyOrNullForNotFound(corePersonBackoffSpec)

  suspend fun createAliasMapping(mapping: OffenderAliasMappingDto) = aliasApi
    .prepare(aliasApi.createOffenderAliasMappingRequestConfig(mapping))
    .retrieve()
    .awaitBodilessEntityOrThrowOnConflict()

  suspend fun createIdentifierMapping(mapping: OffenderIdentifierMappingDto) = identifierApi
    .prepare(identifierApi.createOffenderIdentifierMappingRequestConfig(mapping))
    .retrieve()
    .awaitBodilessEntityOrThrowOnConflict()

  // a conflict means nothing was moved, so unlike a duplicate create it is treated as a failure that is retried
  suspend fun moveIdentifierMappings(moves: List<MovedOffenderIdentifierMappingDto>) {
    identifierApi
      .prepare(identifierApi.moveOffenderIdentifierMappingsRequestConfig(moves))
      .retrieve()
      .awaitBodilessEntity()
  }
}
