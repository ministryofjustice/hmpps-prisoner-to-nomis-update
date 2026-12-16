package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodilessEntityOrThrowOnConflict
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyOrNullForNotFound
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.api.ReleaseDetailsMappingResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.api.ReleaseDetailsMigrationResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsBookingMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsMappingDto
import java.util.UUID

@Service
class ReleaseScheduleMappingApiService(@Qualifier("mappingWebClient") webClient: WebClient) {

  private val mappingApi = ReleaseDetailsMappingResourceApi(webClient)
  private val migrationApi = ReleaseDetailsMigrationResourceApi(webClient)

  suspend fun getReleaseDetailsMapping(dpsId: UUID): ReleaseDetailsMappingDto? = mappingApi.getReleaseDetailsMappingByDpsId(dpsId).awaitBodyOrNullForNotFound()

  suspend fun upsertReleaseDetailsMapping(mapping: ReleaseDetailsMappingDto) = mappingApi.upsertReleaseDetailsMapping(mapping).awaitBodilessEntityOrThrowOnConflict()

  suspend fun getMappings(bookingIds: List<Long>): List<ReleaseDetailsBookingMappingDto> = migrationApi.getReleaseDetailsMappingsByBookingIds(bookingIds).awaitSingle()
}
