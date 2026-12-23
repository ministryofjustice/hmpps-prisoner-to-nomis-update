package uk.gov.justice.digital.hmpps.prisonertonomisupdate.staff

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.put
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.AdminCaseload
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.IdRange
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.MemberCaseload
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.NomisAudit
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.Role
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.StaffAccount
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.StaffAccountCaseload
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.StaffEmail
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.StaffResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension.Companion.nomisApi
import java.time.LocalDate
import java.time.LocalDateTime

@Component
class StaffNomisApiMockServer(private val jsonMapper: JsonMapper) {
  fun stubGetAllStaffIdRanges(pageSize: Long = 10, totalElements: Long = 20) {
    val content: List<IdRange> = (0L until totalElements step pageSize)
      .map { IdRange(it, minOf(it + pageSize, totalElements)) }

    nomisApi.stubFor(
      get(urlPathEqualTo("/staff/id-ranges"))
        .withQueryParam("active", equalTo("false"))
        .withQueryParam("size", equalTo(pageSize.toString()))
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(HttpStatus.OK.value())
            .withBody(jsonMapper.writeValueAsString(content)),
        ),
    )
  }

  fun stubGetAllStaffIdsInRange(
    fromStaffId: Long = 1,
    toStaffId: Long = 3,
    content: List<Long> = (fromStaffId..toStaffId).toList(),
    active: Boolean = false,
  ) {
    nomisApi.stubFor(
      get(urlPathEqualTo("/staff/ids"))
        .withQueryParam("active", equalTo(active.toString()))
        .withQueryParam("fromId", equalTo(fromStaffId.toString()))
        .withQueryParam("toId", equalTo(toStaffId.toString()))
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(HttpStatus.OK.value())
            .withBody(jsonMapper.writeValueAsString(content)),
        ),
    )
  }

  fun stubGetStaffById(
    staffId: Long = 1234,
    response: StaffResponse = nomisStaffDetails(staffId),
  ) {
    nomisApi.stubFor(
      get(urlPathEqualTo("/staff/$staffId")).willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(HttpStatus.OK.value())
          .withBody(jsonMapper.writeValueAsString(response)),
      ),
    )
  }

  fun stubLockStaffUser(username: String = "TEST_USER", status: HttpStatus = HttpStatus.OK) {
    nomisApi.stubFor(
      put(urlPathEqualTo("/staff/username/$username/lock-user"))
        .willReturn(aResponse().withStatus(status.value())),
    )
  }

  fun stubUnlockStaffUser(username: String = "TEST_USER", status: HttpStatus = HttpStatus.OK) {
    nomisApi.stubFor(
      put(urlPathEqualTo("/staff/username/$username/unlock-user"))
        .willReturn(aResponse().withStatus(status.value())),
    )
  }

  fun stubUpdateActiveCaseload(username: String = "TEST_USER", caseloadId: String = "MDI", status: HttpStatus = HttpStatus.OK) {
    nomisApi.stubFor(
      put(urlPathEqualTo("/staff/username/$username/active-caseload/$caseloadId"))
        .willReturn(aResponse().withStatus(status.value())),
    )
  }

  fun stubUpdateLastLogonDate(username: String = "TEST_USER", status: HttpStatus = HttpStatus.OK) {
    nomisApi.stubFor(
      put(urlPathEqualTo("/staff/username/$username/logon-date"))
        .willReturn(aResponse().withStatus(status.value())),
    )
  }

  fun stubUpdateEmail(staffId: Long = 1234, status: HttpStatus = HttpStatus.OK) {
    nomisApi.stubFor(
      put(urlPathEqualTo("/staff/$staffId/email"))
        .willReturn(aResponse().withStatus(status.value())),
    )
  }

  fun verify(pattern: RequestPatternBuilder) = nomisApi.verify(pattern)
  fun verify(count: Int, pattern: RequestPatternBuilder) = nomisApi.verify(count, pattern)
}

fun nomisStaffDetails(staffId: Long = 1234) = StaffResponse(
  id = staffId,
  firstName = "JOHN",
  lastName = "SMITH",
  status = "ACTIVE",
  emailAddresses = listOf(StaffEmail(emailAddressId = 3456, email = "john.smith@justice.gov.uk", audit = audit())),
  audit = audit(),
  accounts = listOf(staffAccount()),
)

fun staffAccount() = StaffAccount(
  username = "JOHNSMITH_ADM",
  sourceCode = "USER",
  status = "OPEN",
  typeCode = "ADMIN",
  activeCaseloadId = "MDI",
  lastLoggedIn = LocalDateTime.parse("2026-03-17T12:30:00"),
  caseloads = listOf(
    StaffAccountCaseload(
      caseloadId = "LEI",
      roles = emptyList(),
      audit = audit(),
    ),
    StaffAccountCaseload(caseloadId = "MDI", roles = emptyList(), audit = audit()),
    StaffAccountCaseload(
      caseloadId = "NWEB",
      roles = listOf(
        Role(code = "DPS_CODE_1", name = "Dps Role 1", audit = audit()),
        Role(code = "DPS_CODE_2", name = "Dps Role 2", audit = audit()),
      ),
      audit = audit(),
    ),
  ),

  adminCaseloads = listOf(
    AdminCaseload(
      caseloadId = "LEI",
      active = true,
      expiryDate = LocalDate.parse("2029-08-01"),
      audit = audit(),
    ),
  ),
  memberCaseloads = listOf(
    MemberCaseload(
      caseloadId = "MDI",
      active = true,
      startDate = LocalDate.parse("2022-06-02"),
      expiryDate = LocalDate.parse("2030-12-22"),
      audit = audit(),
    ),
  ),
  audit = audit(),
)

fun audit() = NomisAudit(
  createDatetime = LocalDateTime.parse("2016-08-01T10:55:00"),
  createUsername = "KOFEADDY",
  createDisplayName = "KOFE ADDY",
  modifyDatetime = LocalDateTime.parse("2017-08-01T10:55:00"),
  modifyUserId = "KOFE_MOD",
)
