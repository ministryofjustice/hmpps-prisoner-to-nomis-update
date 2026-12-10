package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.api.LegalStatusResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ImprisonmentStatusRequest

@Service
class LegalStatusNomisApiService(
  @Qualifier("nomisApiWebClient")
  webClient: WebClient,
) {
  private val api = LegalStatusResourceApi(webClient)

  suspend fun createImprisonmentStatus(offenderNo: String, request: ImprisonmentStatusRequest): CreateImprisonmentStatusResponse = api
    .createImprisonmentStatus(offenderNo, request)
    .awaitSingle()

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
