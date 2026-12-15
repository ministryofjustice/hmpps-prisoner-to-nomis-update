package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson

import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import reactor.util.context.Context
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.api.PrisonApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.api.SysconSyncApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonIdentifierResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonReligion
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonReligionReadResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncPrisonAddress
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncPrisonAlias
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncPrisonContact
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncReconciliation
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyOrNullForNotFound
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyWithRetry
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService

@Service
class CorePersonCprApiService(
  corePersonApiWebClient: WebClient,
  retryApiService: RetryApiService,
) {
  private val backoffSpec = retryApiService.getBackoffSpec().withRetryContext(
    Context.of("api", this::class.java.simpleName),
  )

  private val personApi = PrisonApi(corePersonApiWebClient)
  private val syncApi = SysconSyncApi(corePersonApiWebClient)

  suspend fun getReconciliation(prisonNumber: String): SyncReconciliation? = syncApi
    .prepare(syncApi.getReconciliationRequestConfig(prisonNumber))
    .retrieve()
    .awaitBodyOrNullForNotFound(backoffSpec)

  suspend fun getCorePersonReligionHistory(prisonNumber: String): List<PrisonReligion> = personApi
    .prepare(personApi.getReligionHistoryByPrisonNumberRequestConfig(prisonNumber))
    .retrieve()
    .awaitBodyWithRetry(backoffSpec)

  suspend fun getReligion(prisonNumber: String, cprReligionId: String): PrisonReligionReadResponse = syncApi
    .getPrisonReligion(prisonNumber, cprReligionId)
    .awaitSingle()

  suspend fun getPrisonerAddress(prisonNumber: String, cprAddressId: String): SyncPrisonAddress = syncApi
    .getPrisonerAddress(prisonNumber, cprAddressId)
    .awaitSingle()

  suspend fun getPrisonerContact(prisonNumber: String, cprContactId: String): SyncPrisonContact = syncApi
    .getPrisonerContact(prisonNumber, cprContactId)
    .awaitSingle()

  suspend fun getPrisonerAlias(prisonNumber: String, cprAliasId: String): SyncPrisonAlias = syncApi
    .getPrisonerAlias(prisonNumber, cprAliasId)
    .awaitSingle()

  suspend fun getPrisonerIdentifier(prisonNumber: String, cprIdentifierId: String): PrisonIdentifierResponse = personApi
    .getAliasIdentifierByPrisonNumber(prisonNumber, cprIdentifierId)
    .awaitSingle()

  suspend fun getPrisonerIdentifiers(prisonNumber: String): List<PrisonIdentifierResponse> = personApi
    .getIdentifiersByPrisonNumber(prisonNumber)
    .awaitSingle()
}
