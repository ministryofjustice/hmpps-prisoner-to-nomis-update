package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import org.junit.jupiter.api.extension.AfterAllCallback
import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.junit.jupiter.SpringExtension
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonCprApiExtension.Companion.jsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.CanonicalReligion
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonIdentifier
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonIdentifierResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonReligion
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonReligionReadResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncPrisonAddress
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncPrisonAddressUsage
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncPrisonAlias
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncPrisonContact
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncReconciliation
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ErrorResponse
import java.time.LocalDate
import java.time.LocalDateTime

class CorePersonCprApiExtension :
  BeforeAllCallback,
  AfterAllCallback,
  BeforeEachCallback {
  companion object {
    @JvmField
    val corePersonCprApi = CorePersonCprApiMockServer()
    lateinit var jsonMapper: JsonMapper
  }

  override fun beforeAll(context: ExtensionContext) {
    corePersonCprApi.start()
    jsonMapper = (SpringExtension.getApplicationContext(context).getBean("jacksonJsonMapper") as JsonMapper)
  }

  override fun beforeEach(context: ExtensionContext) {
    corePersonCprApi.resetAll()
  }

  override fun afterAll(context: ExtensionContext) {
    corePersonCprApi.stop()
  }
}

class CorePersonCprApiMockServer : WireMockServer(WIREMOCK_PORT) {
  companion object {
    private const val WIREMOCK_PORT = 8103
  }

  fun stubHealthPing(status: Int) {
    stubFor(
      get("/health/ping").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withBody(if (status == 200) "pong" else "some error")
          .withStatus(status),
      ),
    )
  }

  fun stubGetReconciliation(prisonNumber: String = "AA1234A", response: SyncReconciliation = reconciliationDto(), status: HttpStatus = HttpStatus.OK, error: ErrorResponse = ErrorResponse(status = status.value())) {
    stubFor(
      get("/syscon-sync/person/$prisonNumber/reconciliation").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(status.value())
          .withBody(if (status == HttpStatus.OK) response else error),
      ),
    )
  }
  fun stubGetCorePersonReligionHistory(prisonNumber: String = "AA1234A", response: List<PrisonReligion> = listOf(corePersonReligionHistory()), status: HttpStatus = HttpStatus.OK, error: ErrorResponse = ErrorResponse(status = status.value())) {
    stubFor(
      get("/person/prison/$prisonNumber/religion-history").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(status.value())
          .withBody(if (status == HttpStatus.OK) response else error),
      ),
    )
  }

  fun stubGetReligion(
    prisonNumber: String,
    cprReligionId: String,
    response: PrisonReligionReadResponse = prisonReligionReadResponse(prisonNumber, cprReligionId),
  ) {
    stubFor(
      get("/syscon-sync/person/$prisonNumber/religion/$cprReligionId").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(HttpStatus.OK.value())
          .withBody(response),
      ),
    )
  }

  fun stubGetPrisonerAddress(
    prisonNumber: String,
    cprAddressId: String,
    response: SyncPrisonAddress = prisonerAddress(),
  ) {
    stubFor(
      get("/syscon-sync/person/$prisonNumber/address/$cprAddressId").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(HttpStatus.OK.value())
          .withBody(response),
      ),
    )
  }

  fun stubGetPrisonerContact(
    prisonNumber: String,
    cprContactId: String,
    response: SyncPrisonContact = prisonerContact(prisonNumber),
  ) {
    stubFor(
      get("/syscon-sync/person/$prisonNumber/contact/$cprContactId").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(HttpStatus.OK.value())
          .withBody(response),
      ),
    )
  }

  fun stubGetPrisonerAlias(
    prisonNumber: String,
    cprAliasId: String,
    response: SyncPrisonAlias = cprPrisonAlias().copy(cprAliasId = cprAliasId),
  ) {
    stubFor(
      get("/syscon-sync/person/$prisonNumber/alias/$cprAliasId").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(HttpStatus.OK.value())
          .withBody(response),
      ),
    )
  }

  fun stubGetPrisonerIdentifier(
    prisonNumber: String,
    cprIdentifierId: String,
    response: PrisonIdentifierResponse = prisonerIdentifier(prisonNumber, cprIdentifierId),
  ) {
    stubFor(
      get("/person/prison/$prisonNumber/aliases/identifiers/$cprIdentifierId").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(HttpStatus.OK.value())
          .withBody(response),
      ),
    )
  }

  fun stubGetPrisonerIdentifiers(
    prisonNumber: String,
    response: List<PrisonIdentifierResponse>,
  ) {
    stubFor(
      get(urlPathEqualTo("/person/prison/$prisonNumber/identifiers")).willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(HttpStatus.OK.value())
          .withBody(response),
      ),
    )
  }

  fun ResponseDefinitionBuilder.withBody(body: Any): ResponseDefinitionBuilder {
    this.withBody(jsonMapper.writeValueAsString(body))
    return this
  }
}

fun prisonReligionReadResponse(prisonNumber: String, cprReligionId: String) = PrisonReligionReadResponse(
  prisonNumber = prisonNumber,
  religion = PrisonReligion(
    religionCode = PrisonReligion.ReligionCode.JEHV,
    changeReasonKnown = true,
    startDate = LocalDate.parse("2024-01-01"),
    current = true,
    createDateTime = LocalDateTime.parse("2025-02-03T10:20:30"),
    createUserId = "ME",
    comments = "Updated religion",
    cprReligionId = cprReligionId,
  ),
)

fun prisonerAddress() = SyncPrisonAddress(
  isPrimary = true,
  isMail = false,
  addressUsage = listOf(),
  contacts = listOf(),
  createDateTime = LocalDateTime.parse("2025-02-03T10:20:30"),
  createUserId = "ME",
  noFixedAbode = false,
  startDate = LocalDate.parse("2020-02-26"),
  endDate = LocalDate.parse("2023-07-15"),
  postcode = "SW1H 9AJ",
  subBuildingName = "Sub building 2",
  buildingName = "Big House",
  buildingNumber = "102",
  thoroughfareName = "Petty France",
  dependentLocality = "Westminster",
  postTown = "London",
  county = "Greater London",
  countryCode = SyncPrisonAddress.CountryCode.GBR,
  comment = "Some comment",
)

fun prisonerIdentifier(prisonNumber: String, cprIdentifierId: String) = PrisonIdentifierResponse(
  cprAliasId = "4f2b1d8a-9f3c-4a1f-8b2d-112233445566",
  cprIdentifierId = cprIdentifierId,
  type = PrisonIdentifierResponse.Type.PNC,
  value = "2000/1234567A",
  prisonNumber = prisonNumber,
  createDateTime = LocalDateTime.parse("2025-02-03T10:20:30"),
  createUserId = "ME",
  comment = "Met Police",
  verified = true,
)

fun prisonerContact(prisonNumber: String) = SyncPrisonContact(
  type = SyncPrisonContact.Type.HOME,
  createDateTime = LocalDateTime.parse("2025-02-03T10:20:30"),
  createUserId = "ME",
  value = "01234567890",
  prisonNumber = prisonNumber,
)

fun reconciliationAddress() = SyncPrisonAddress(
  cprAddressId = "ec4c7479-218c-4f11-a02d-edd749820679",
  isPrimary = false,
  addressUsage = listOf(),
  contacts = listOf(),
  noFixedAbode = false,
  startDate = LocalDate.parse("2020-02-26"),
  endDate = LocalDate.parse("2023-07-15"),
  postcode = "SW1H 9AJ",
  subBuildingName = "Sub building 2",
  buildingName = "102",
  thoroughfareName = "Petty France",
  dependentLocality = "Westminster",
  postTown = "London",
  county = "Greater London",
  countryCode = SyncPrisonAddress.CountryCode.GBR,
  comment = "Some comment",
)

fun reconciliationAddressUsage(code: SyncPrisonAddressUsage.AddressUsageCode = SyncPrisonAddressUsage.AddressUsageCode.HOME, active: Boolean = true) = SyncPrisonAddressUsage(
  isActive = active,
  addressUsageCode = code,
)

fun reconciliationContact(value: String = "0114 555 5555", type: String = "HOME", extension: String? = null) = SyncPrisonContact(
  cprContactId = "ef4c7479-218c-4f11-a02d-edd749820679",
  type = SyncPrisonContact.Type.valueOf(type),
  value = value,
  extension = extension,
)

fun reconciliationDto(religion: String? = null, addresses: List<SyncPrisonAddress> = listOf()) = SyncReconciliation(
  prisonNumber = "A1234BC",
  addresses = addresses,
  aliases = listOf(),
  identifiers = listOf(),
  religion = CanonicalReligion(code = religion?.let { CanonicalReligion.Code.valueOf(it) }),
  religions = if (religion != null) {
    listOf(corePersonReligionHistory(religion))
  } else {
    emptyList()
  },
  contacts = emptyList(),
)

fun cprPrisonAlias(identifiers: List<PrisonIdentifier> = emptyList()) = SyncPrisonAlias(
  cprAliasId = "4f2b1d8a-9f3c-4a1f-8b2d-112233445566",
  isPrimary = true,
  titleCode = SyncPrisonAlias.TitleCode.MR,
  firstName = "JOHN",
  middleNames = "FRED JAMES",
  lastName = "SMITH",
  dateOfBirth = LocalDate.parse("1980-01-01"),
  sexCode = SyncPrisonAlias.SexCode.M,
  birthPlace = "LEEDS",
  birthCountry = SyncPrisonAlias.BirthCountry.GBR,
  ethnicity = SyncPrisonAlias.Ethnicity.W1,
  suffix = SyncPrisonAlias.Suffix.Junior,
  nameType = SyncPrisonAlias.NameType.CN,
  identifiers = identifiers,
  createDateTime = LocalDateTime.parse("2025-02-03T10:20:30"),
  createUserId = "ME",
  nomisOffenderId = null,
  modifyDateTime = null,
  modifyUserId = null,
)

fun cprPrisonIdentifier(type: PrisonIdentifier.Type = PrisonIdentifier.Type.PNC, value: String = "2000/1234567A") = PrisonIdentifier(
  cprIdentifierId = "4f2c1d8a-9e3c-4a1f-8b2d-112233445566",
  type = type,
  value = value,
  comment = "Police",
  verified = true,
  createDateTime = LocalDateTime.parse("2025-02-03T10:20:30"),
  createUserId = "ME",
)

fun corePersonReligionHistory(religion: String = "JEHV") = PrisonReligion(
  religionCode = PrisonReligion.ReligionCode.valueOf(religion),
  religionDescription = "$religion Description",
  changeReasonKnown = false,
  startDate = LocalDate.parse("2024-01-01"),
  createDateTime = LocalDateTime.parse("2025-02-03T10:20:30"),
  createUserId = "ME",
  current = true,
)
