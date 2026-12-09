package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientResponseException
import reactor.util.context.Context
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyWithRetry
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.api.ImprisonmentStatusMigrationResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.api.ImprisonmentStatusSyncResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.model.ImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService
import java.util.UUID

@Service
class LegalStatusDpsApiService(
  @Qualifier("legalStatusApiWebClient") webClient: WebClient,
  retryApiService: RetryApiService,
) {
  private val retrySpec = retryApiService.getBackoffSpec().withRetryContext(
    Context.of("api", "LegalStatusDpsApiService"),
  )

  private val syncApi = ImprisonmentStatusSyncResourceApi(webClient)
  private val migrationApi = ImprisonmentStatusMigrationResourceApi(webClient)

  suspend fun getImprisonmentStatus(imprisonmentStatusId: UUID): ImprisonmentStatusResponse = syncApi
    .syncGetImprisonmentStatus(imprisonmentStatusId)
    .awaitBodyWithRetry(retrySpec)

  suspend fun getImprisonmentStatuses(prisonNumber: String): List<ImprisonmentStatusResponse> = migrationApi
    .syncMigrationGetImprisonmentStatuses(prisonNumber)
    .awaitBodyWithRetry(retrySpec)
    .imprisonmentStatuses

  // TODO temporary workaround until DPS provides an endpoint returning the latest imprisonment status
  suspend fun getLatestImprisonmentStatus(prisonNumber: String): ImprisonmentStatusResponse = getImprisonmentStatuses(prisonNumber)
    .maxByOrNull { it.createdAt }
    ?: throw WebClientResponseException.create(
      HttpStatus.NOT_FOUND,
      "No imprisonment status found for prisoner $prisonNumber",
      HttpHeaders.EMPTY,
      ByteArray(0),
      null,
      null,
    )
}
