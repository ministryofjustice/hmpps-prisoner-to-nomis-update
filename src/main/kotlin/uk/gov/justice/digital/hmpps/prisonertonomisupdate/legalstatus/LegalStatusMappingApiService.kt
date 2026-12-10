package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodilessEntityOrThrowOnConflict
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyOrNullForNotFound
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.api.LegalStatusMappingResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ImprisonmentStatusMappingDto
import java.util.UUID

@Service
class LegalStatusMappingApiService(
  @Qualifier("mappingWebClient")
  webClient: WebClient,
) {
  private val api = LegalStatusMappingResourceApi(webClient)

  suspend fun create(mapping: ImprisonmentStatusMappingDto) {
    api
      .createLegalStatusMapping(mapping)
      .awaitBodilessEntityOrThrowOnConflict()
  }

  suspend fun getMappingByDpsId(dpsId: UUID): ImprisonmentStatusMappingDto = api
    .getLegalStatusMappingByDpsId(dpsId)
    .awaitSingle()

  suspend fun getMappingByDpsIdOrNull(dpsId: UUID): ImprisonmentStatusMappingDto? = api
    .getLegalStatusMappingByDpsId(dpsId)
    .awaitBodyOrNullForNotFound()

  suspend fun deleteByDpsId(dpsId: UUID) = api
    .deleteLegalStatusMappingByDpsId(dpsId)
    .awaitSingle()
}
