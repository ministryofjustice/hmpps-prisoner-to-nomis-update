package uk.gov.justice.digital.hmpps.prisonertonomisupdate.locations

import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import reactor.util.context.Context
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyWithRetry
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.locations.api.LocationsApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.locations.api.NonResidentialFunctionsApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.locations.api.SyncApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.locations.model.LegacyLocation
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.locations.model.Location
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.locations.model.PageLegacyLocation
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.locations.model.PatchNonResidentialLocationRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService
import java.util.UUID

@Service
class LocationsApiService(
  @Qualifier("locationsApiWebClient") private val webClient: WebClient,
  @Value("\${hmpps.web-client.locations.max-retries:#{null}}") private val maxRetryAttempts: Long?,
  @Value("\${hmpps.web-client.locations.backoff-millis:#{null}}") private val backoffMillis: Long?,
  retryApiService: RetryApiService,
) {
  private val backoffSpec = retryApiService.getBackoffSpec(maxRetryAttempts, backoffMillis)

  private val syncApi = SyncApi(webClient)
  private val locationsApi = LocationsApi(webClient)
  private val nonResidentialFunctionsApi = NonResidentialFunctionsApi(webClient)

  suspend fun getLocation(id: String, includeHistory: Boolean = false): LegacyLocation = syncApi
    .getLocation(UUID.fromString(id), includeHistory)
    .awaitBodyWithRetry(backoffSpec.withRetryContext(Context.of("api", "locations-api", "url", "/sync/id/$id")))

  suspend fun getLocationDPS(id: String): Location = locationsApi
    .getLocation1(UUID.fromString(id), includeChildren = true, includeHistory = null, formatLocalName = null, includeCurrentCertificate = null)
    .awaitSingle()

  suspend fun getLocations(
    pageNumber: Int,
    pageSize: Int,
    includeDraft: Boolean,
  ): PageLegacyLocation = locationsApi
    .getLocations(pageNumber, pageSize, includeDraft = includeDraft)
    .awaitBodyWithRetry(backoffSpec.withRetryContext(Context.of("api", "locations-api", "url", "/locations")))

  suspend fun patchNonResidentialLocation(id: String, request: PatchNonResidentialLocationRequest) = nonResidentialFunctionsApi
    .patchNonResidentialLocation(UUID.fromString(id), request)
    .awaitSingle()
}
