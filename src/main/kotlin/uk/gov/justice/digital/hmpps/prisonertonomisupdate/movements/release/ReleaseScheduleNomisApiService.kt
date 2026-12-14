package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.awaitBodyOrLogAndRethrowBadRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.api.ReleaseDetailsResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpsertReleaseDetails
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpsertReleaseDetailsResponse

@Service
class ReleaseScheduleNomisApiService(@Qualifier("nomisApiWebClient") webClient: WebClient) {

  private val releaseDetailsApi = ReleaseDetailsResourceApi(webClient)

  suspend fun upsertReleaseDetails(offenderNo: String, request: UpsertReleaseDetails): UpsertReleaseDetailsResponse = releaseDetailsApi.upsertReleaseDetails(offenderNo, request).awaitBodyOrLogAndRethrowBadRequest()
}
