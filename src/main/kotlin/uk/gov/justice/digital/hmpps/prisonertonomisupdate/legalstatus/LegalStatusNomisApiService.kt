package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import reactor.util.context.Context
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyOrNullForNotFound
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyWithRetry
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.api.LegalStatusResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ImprisonmentStatusRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService

@Service
class LegalStatusNomisApiService(
  @Qualifier("nomisApiWebClient")
  webClient: WebClient,
  retryApiService: RetryApiService,
) {
  private val retrySpec = retryApiService.getBackoffSpec().withRetryContext(
    Context.of("api", "LegalStatusNomisApiService"),
  )

  private val api = LegalStatusResourceApi(webClient)

  suspend fun createImprisonmentStatus(offenderNo: String, request: ImprisonmentStatusRequest): CreateImprisonmentStatusResponse = api
    .createImprisonmentStatus(offenderNo, request)
    .awaitSingle()

  suspend fun getLatestImprisonmentStatus(offenderNo: String): ImprisonmentStatusResponse? = api
    .getLatestImprisonmentStatus(offenderNo)
    .awaitBodyOrNullForNotFound(retrySpec)

  suspend fun getImprisonmentStatuses(offenderNo: String): List<ImprisonmentStatusResponse> = api
    .getImprisonmentStatuses(offenderNo)
    .awaitBodyWithRetry(retrySpec)

  suspend fun updateImprisonmentStatus(bookingId: Long, sequence: Long, request: ImprisonmentStatusRequest) {
    api
      .updateImprisonmentStatus(bookingId, sequence, request)
      .awaitSingleOrNull()
  }

  suspend fun deleteImprisonmentStatus(bookingId: Long, sequence: Long) {
    api
      .deleteImprisonmentStatus(bookingId, sequence)
      .awaitSingleOrNull()
  }
}
