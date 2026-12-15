package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import reactor.util.context.Context
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyOrNullForNotFound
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

  suspend fun getLatestImprisonmentStatus(prisonNumber: String): ImprisonmentStatusResponse? = migrationApi
    .syncMigrationGetLatestImprisonmentStatus(prisonNumber)
    .awaitBodyOrNullForNotFound(retrySpec)
}
