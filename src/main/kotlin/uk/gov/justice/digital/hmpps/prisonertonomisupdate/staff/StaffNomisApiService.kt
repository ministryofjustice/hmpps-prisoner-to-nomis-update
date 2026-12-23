package uk.gov.justice.digital.hmpps.prisonertonomisupdate.staff

import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.api.StaffResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.StaffResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateStaffEmailAddressRequest

@Service
class StaffNomisApiService(@Qualifier("nomisApiWebClient") private val webClient: WebClient) {
  private val api = StaffResourceApi(webClient)

  suspend fun getStaffDetails(staffId: Long): StaffResponse = api.getStaffById(staffId, true)
    .awaitSingle()

  suspend fun getAllStaffIdsInRange(fromStaffId: Long, toStaffId: Long) = api
    .getAllStaffInRange(false, fromStaffId, toStaffId)
    .awaitSingle()

  suspend fun getAllStaffIdRanges(pageSize: Long) = api
    .getAllStaffIdRanges(false, pageSize.toInt())
    .awaitSingle()

  suspend fun lockStaffUser(username: String) {
    api.lockUser(username).awaitSingleOrNull()
  }

  suspend fun unlockStaffUser(username: String) {
    api.unlockUser(username).awaitSingleOrNull()
  }

  suspend fun updateActiveCaseload(username: String, caseloadId: String) {
    api.updateActiveCaseload(username, caseloadId).awaitSingleOrNull()
  }

  suspend fun updateLastLogonDate(username: String) {
    api.updateLastLogonDate(username).awaitSingleOrNull()
  }

  suspend fun updateEmail(staffId: Long, emailAddress: String) {
    api.updateStaffEmailAddress(staffId, UpdateStaffEmailAddressRequest(emailAddress)).awaitSingleOrNull()
  }
}
