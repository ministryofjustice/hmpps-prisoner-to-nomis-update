package uk.gov.justice.digital.hmpps.prisonertonomisupdate.staff

import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.api.StaffResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.api.StaffUserAccountResourceApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.StaffResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateStaffEmailAddressRequest

@Service
class StaffNomisApiService(@Qualifier("nomisApiWebClient") private val webClient: WebClient) {
  private val staffApi = StaffResourceApi(webClient)
  private val staffUserAccountApi = StaffUserAccountResourceApi(webClient)

  suspend fun getStaffDetails(staffId: Long): StaffResponse = staffApi.getStaffById(staffId, true)
    .awaitSingle()

  suspend fun getAllStaffIdsInRange(fromStaffId: Long, toStaffId: Long) = staffApi
    .getAllStaffInRange(false, fromStaffId, toStaffId)
    .awaitSingle()

  suspend fun getAllStaffIdRanges(pageSize: Long) = staffApi
    .getAllStaffIdRanges(false, pageSize.toInt())
    .awaitSingle()

  suspend fun lockStaffUser(username: String) {
    staffUserAccountApi.lockUser(username).awaitSingleOrNull()
  }

  suspend fun unlockStaffUser(username: String) {
    staffUserAccountApi.unlockUser(username).awaitSingleOrNull()
  }

  suspend fun updateActiveCaseload(username: String, caseloadId: String) {
    staffUserAccountApi.updateActiveCaseload(username, caseloadId).awaitSingleOrNull()
  }

  suspend fun updateLastLogonDate(username: String) {
    staffUserAccountApi.updateLastLogonDate(username).awaitSingleOrNull()
  }

  suspend fun updateEmail(staffId: Long, emailAddress: String) {
    staffApi.updateStaffEmailAddress(staffId, UpdateStaffEmailAddressRequest(emailAddress)).awaitSingleOrNull()
  }
}
