package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import reactor.util.context.Context
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyOrLogAndRethrowBadRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyWithRetry
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.api.SyncApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.ReconciliationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.SyncReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService
import java.util.UUID

@Service
class ReleaseScheduleDpsApiService(
  @Qualifier("releaseSchedulesApiWebClient") webClient: WebClient,
  retryApiService: RetryApiService,
) {
  private val backoffSpec = retryApiService.getBackoffSpec().withRetryContext(
    Context.of("api", "ReleaseScheduleDpsApiService"),
  )

  private val syncApi = SyncApi(webClient)

  suspend fun getRelease(id: UUID): SyncReleaseResponse = syncApi.getRelease(id).awaitBodyOrLogAndRethrowBadRequest(backoffSpec)

  suspend fun getReconciliation(personIdentifier: String): ReconciliationResponse = syncApi.prepare(syncApi.reconcileRequestConfig(personIdentifier))
    .retrieve()
    .awaitBodyWithRetry(backoffSpec)
}
