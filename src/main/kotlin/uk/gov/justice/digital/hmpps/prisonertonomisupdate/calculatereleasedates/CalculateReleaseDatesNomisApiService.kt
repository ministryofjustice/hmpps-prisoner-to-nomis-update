package uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import reactor.util.context.Context
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyOrNullForNotFound
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.api.CalculateReleaseDatesResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderSentenceCalculationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService

@Service
class CalculateReleaseDatesNomisApiService(
  @Qualifier("nomisApiWebClient") private val webClient: WebClient,
  retryApiService: RetryApiService,
) {
  private val retrySpec = retryApiService.getBackoffSpec().withRetryContext(
    Context.of("api", "CalculateReleaseDatesNomisApiService"),
  )

  private val api = CalculateReleaseDatesResourceApi(webClient)

  suspend fun getOffenderSentenceCalculations(offenderNo: String): List<OffenderSentenceCalculationResponse>? = api.prepare(api.getOffenderSentenceCalculationsRequestConfig(offenderNo))
    .retrieve()
    .awaitBodyOrNullForNotFound(retrySpec)
}
