package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson

import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.entry
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.anyMap
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Captor
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.reset
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatus.BAD_GATEWAY
import org.springframework.http.HttpStatus.NOT_FOUND
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.CanonicalReligion
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonAddressUsage
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonAlias
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonIdentifier
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonReligion
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonReligion.ReligionCode
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.BookingIdsWithLast
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CodeDescription
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.NomisAudit
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderBelief
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderEmailAddress
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PrisonerIds
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension.Companion.nomisApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.generateOffenderNo
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.collections.listOf

@ExtendWith(MockitoExtension::class)
class CorePersonReconciliationIntTest(
  @Autowired private val corePersonNomisApi: CorePersonNomisApiMockServer,
  @Autowired private val service: CorePersonReconciliationService,
  @Value($$"${reports.core-person.reconciliation.page-size}") private val pageSize: Long,
) : IntegrationTestBase() {
  private companion object {
    private const val TELEMETRY_PREFIX = "coreperson-reports-reconciliation"
  }
  private val cprApi = CorePersonCprApiExtension.corePersonCprApi

  @Captor
  lateinit var telemetryCaptor: ArgumentCaptor<Map<String, String>>

  @Nested
  inner class SinglePrisoner {
    @Test
    fun `should do nothing if no differences`() = runTest {
      stubGetCorePerson(prisonNumber = "A1234BC", religion = "ZORO")
      cprApi.stubGetReconciliation(prisonNumber = "A1234BC", reconciliationDto(religion = "ZORO"))

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it).isNull()
      }

      corePersonNomisApi.verify(getRequestedFor(urlPathMatching("/core-person/A1234BC/reconciliation")))
      cprApi.verify(getRequestedFor(urlPathEqualTo("/syscon-sync/person/A1234BC/reconciliation")))
      verify(telemetryClient, never()).trackEvent(anyString(), anyMap(), isNull())
    }

    @Test
    fun `should report null differences`() = runTest {
      stubGetCorePerson(religion = null)
      cprApi.stubGetReconciliation(prisonNumber = "A1234BC", reconciliationDto(religion = "ATHE"))

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it?.prisonNumber).isEqualTo("A1234BC")
        assertThat(it?.differences).containsExactly(
          entry("religion", "nomis=null, cpr=ATHE"),
          entry("religions", "nomis=0, cpr=1"),
        )
      }

      verify(telemetryClient).trackEvent(
        eq("$TELEMETRY_PREFIX-mismatch"),
        check {
          assertThat(it).containsExactlyInAnyOrderEntriesOf(
            mapOf(
              "prisonNumber" to "A1234BC",
              "differences5" to "religion, religions",
            ),
          )
        },
        isNull(),
      )
    }

    @Test
    fun `should report null differences when not found`() = runTest {
      corePersonNomisApi.stubGetCorePersonReligions("A1234BC", status = NOT_FOUND)
      cprApi.stubGetReconciliation(prisonNumber = "A1234BC", reconciliationDto(religion = "ATHE"))

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it?.prisonNumber).isEqualTo("A1234BC")
        assertThat(it?.differences).containsExactly(
          entry("religion", "nomis=null, cpr=ATHE"),
          entry("religions", "nomis=0, cpr=1"),
        )
      }

      verify(telemetryClient).trackEvent(
        eq("$TELEMETRY_PREFIX-mismatch"),
        check {
          assertThat(it).containsExactlyInAnyOrderEntriesOf(
            mapOf(
              "prisonNumber" to "A1234BC",
              "differences5" to "religion, religions",
            ),
          )
        },
        isNull(),
      )
    }

    @Test
    fun `should do nothing if both systems have null values`() = runTest {
      stubGetCorePerson(religion = null)
      cprApi.stubGetReconciliation(prisonNumber = "A1234BC", reconciliationDto(religion = null))

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it).isNull()
      }

      verify(telemetryClient, never()).trackEvent(anyString(), anyMap(), isNull())
    }

    @Test
    fun `should report errors from NOMIS`() = runTest {
      corePersonNomisApi.stubGetCorePersonReligions("A1234BC", status = HttpStatus.INTERNAL_SERVER_ERROR)
      cprApi.stubGetReconciliation(prisonNumber = "A1234BC", reconciliationDto(religion = "ATHE"))

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it).isNull()
      }

      verify(telemetryClient).trackEvent(
        eq("$TELEMETRY_PREFIX-mismatch-error"),
        check {
          assertThat(it).containsExactlyInAnyOrderEntriesOf(
            mapOf(
              "prisonNumber" to "A1234BC",
              "error" to "500 Internal Server Error from GET http://localhost:8082/core-person/A1234BC/reconciliation",
            ),
          )
        },
        isNull(),
      )
    }

    @Test
    fun `should report errors from DPS`() = runTest {
      stubGetCorePerson(religion = null)
      cprApi.stubGetReconciliation(prisonNumber = "A1234BC", status = BAD_GATEWAY)

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it).isNull()
      }

      verify(telemetryClient).trackEvent(
        eq("$TELEMETRY_PREFIX-mismatch-error"),
        check {
          assertThat(it).containsExactlyInAnyOrderEntriesOf(
            mapOf(
              "prisonNumber" to "A1234BC",
              "error" to "Retries exhausted: 3/3",
            ),
          )
        },
        isNull(),
      )
    }

    @Test
    fun `should suppress events when flag set`() = runTest {
      corePersonNomisApi.stubGetCorePersonReligions("A1234BC", status = NOT_FOUND)
      cprApi.stubGetReconciliation(prisonNumber = "A1234BC", reconciliationDto(religion = "ATHE"))

      service.checkCorePersonMatch("A1234BC", suppressEvents = true).also {
        assertThat(it?.prisonNumber).isEqualTo("A1234BC")
        assertThat(it?.differences).containsExactly(
          entry("religion", "nomis=null, cpr=ATHE"),
          entry("religions", "nomis=0, cpr=1"),
        )
      }

      verifyNoInteractions(telemetryClient)
    }
  }

  @Nested
  inner class ReligionDifferences {
    @Test
    fun `should use top level religion rather than current religion history`() = runTest {
      stubGetCorePerson(prisonNumber = "A1234BC", religion = "ZORO")
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        reconciliationDto(religion = "ZORO").copy(religion = CanonicalReligion(code = CanonicalReligion.Code.DRU)),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")?.differences).containsExactly(
        entry("religion", "nomis=ZORO, cpr=DRU"),
      )
    }

    @Test
    fun `should use null top level religion even when history has a current religion`() = runTest {
      stubGetCorePerson(prisonNumber = "A1234BC", religion = "ZORO")
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        reconciliationDto(religion = "ZORO").copy(religion = CanonicalReligion()),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")?.differences).containsExactly(
        entry("religion", "nomis=ZORO, cpr=null"),
      )
    }

    @Test
    fun `should report religion differences`() = runTest {
      stubGetCorePerson(prisonNumber = "A1234BC")
      cprApi.stubGetReconciliation(prisonNumber = "A1234BC", reconciliationDto(religion = "ZORO"))

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it?.prisonNumber).isEqualTo("A1234BC")
        assertThat(it?.differences).containsExactly(
          entry("religion", "nomis=null, cpr=ZORO"),
          entry("religions", "nomis=0, cpr=1"),
        )
      }

      verify(telemetryClient).trackEvent(
        eq("$TELEMETRY_PREFIX-mismatch"),
        check {
          assertThat(it).containsExactlyInAnyOrderEntriesOf(
            mapOf(
              "prisonNumber" to "A1234BC",
              "differences5" to "religion, religions",
            ),
          )
        },
        isNull(),
      )
    }

    @Test
    fun `should report religions differences`() = runTest {
      corePersonNomisApi.stubGetCorePersonReligions(
        prisonNumber = "A1234BC",
        response = listOf(
          OffenderBelief(
            beliefId = 12345L,
            belief = CodeDescription("ZORO", "ZORO Description"),
            startDate = LocalDate.parse("2024-01-01"),
            audit = NomisAudit(
              createDatetime = LocalDateTime.now(),
              createUsername = "User",
            ),
            changeReason = true,
            comments = "Some comment",
          ),
          OffenderBelief(
            beliefId = 12345L,
            belief = CodeDescription("DRU", "DRU Description"),
            startDate = LocalDate.parse("2025-01-01"),
            audit = NomisAudit(
              createDatetime = LocalDateTime.now(),
              createUsername = "User",
            ),
            changeReason = true,
            comments = "Some comment",
          ),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        reconciliationDto(religion = "ZORO").copy(
          religions = listOf(
            PrisonReligion(
              // different religion
              religionCode = ReligionCode.DRU,
              religionDescription = "DRU Description",
              changeReasonKnown = true,
              comments = "Some comment",
              startDate = LocalDate.parse("2024-01-01"),
              createDateTime = LocalDateTime.now(),
              createUserId = "User",
              modifyDateTime = LocalDateTime.now(),
              modifyUserId = "User",
              current = true,
            ),
            PrisonReligion(
              religionCode = ReligionCode.DRU,
              religionDescription = "DRU Description",
              changeReasonKnown = true,
              comments = "Some comment",
              // different date
              startDate = LocalDate.parse("2024-01-01"),
              createDateTime = LocalDateTime.now(),
              createUserId = "User",
              modifyDateTime = LocalDateTime.now(),
              modifyUserId = "User",
              current = false,
            ),
          ),
        ),
      )

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it?.prisonNumber).isEqualTo("A1234BC")
        assertThat(it?.differences).containsExactly(
          entry("religions", "0-code:nomis=ZORO, cpr=DRU,1-startDate:nomis=2025-01-01, cpr=2024-01-01"),
        )
      }
    }
  }

  @Nested
  inner class AddressDifferences {
    @Test
    fun `should not report address differences when addresses match`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC", addresses = listOf(corePersonAddress())),
      )
      cprApi.stubGetReconciliation(prisonNumber = "A1234BC", reconciliationDto(addresses = listOf(reconciliationAddress())))

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it).isNull()
      }
    }

    @Test
    fun `should not report differences when address usages and contacts match`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(
          prisonNumber = "A1234BC",
          addresses = listOf(
            corePersonAddress().copy(
              usages = listOf(corePersonAddressUsage(code = "RELEASE"), corePersonAddressUsage(code = "HOME")),
              phoneNumbers = listOf(corePersonAddressPhone(type = "MOB", number = "07700 900000"), corePersonAddressPhone()),
            ),
          ),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        reconciliationDto(
          addresses = listOf(
            reconciliationAddress().copy(
              addressUsage = listOf(reconciliationAddressUsage(), reconciliationAddressUsage(code = PrisonAddressUsage.AddressUsageCode.RELEASE)),
              contacts = listOf(reconciliationContact(), reconciliationContact(type = "MOBILE", value = "07700 900000")),
            ),
          ),
        ),
      )

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it).isNull()
      }
    }

    @Test
    fun `should report address usage differences`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(
          prisonNumber = "A1234BC",
          addresses = listOf(corePersonAddress().copy(usages = listOf(corePersonAddressUsage(code = "HOME", active = false)))),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        reconciliationDto(addresses = listOf(reconciliationAddress().copy(addressUsage = listOf(reconciliationAddressUsage(code = PrisonAddressUsage.AddressUsageCode.DBA, active = true))))),
      )

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it?.differences).containsExactly(
          entry("addresses", "0-usages:nomis=[HOME/inactive], cpr=[DBA/active]"),
        )
      }
    }

    @Test
    fun `should report address contact differences`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(
          prisonNumber = "A1234BC",
          addresses = listOf(corePersonAddress().copy(phoneNumbers = listOf(corePersonAddressPhone(extension = "123")))),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        reconciliationDto(addresses = listOf(reconciliationAddress().copy(contacts = listOf(reconciliationContact())))),
      )

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it?.differences).containsExactly(
          entry("addresses", "0-contacts:nomis=[HOME/0114 555 5555/123], cpr=[HOME/0114 555 5555]"),
        )
      }
    }

    @Test
    fun `should not report address differences when addresses are in a different order`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(
          prisonNumber = "A1234BC",
          addresses = listOf(
            corePersonAddress().copy(addressId = 1, postcode = "S1 1AA"),
            corePersonAddress().copy(addressId = 2, postcode = "S2 2BB"),
          ),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        reconciliationDto(
          addresses = listOf(
            reconciliationAddress().copy(postcode = "S2 2BB"),
            reconciliationAddress().copy(postcode = "S1 1AA"),
          ),
        ),
      )

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it).isNull()
      }
    }

    @Test
    fun `should report address differences`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC", addresses = listOf(corePersonAddress())),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        reconciliationDto(addresses = listOf(reconciliationAddress().copy(postcode = "S1 1AA"))),
      )

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it?.prisonNumber).isEqualTo("A1234BC")
        assertThat(it?.differences).containsExactly(
          entry("addresses", "0-postcode:nomis=SW1H 9AJ, cpr=S1 1AA"),
        )
      }
    }

    @Test
    fun `should report a different number of addresses`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC", addresses = listOf(corePersonAddress())),
      )
      cprApi.stubGetReconciliation(prisonNumber = "A1234BC", reconciliationDto())

      service.checkCorePersonMatch("A1234BC").also {
        assertThat(it?.differences).containsExactly(entry("addresses", "nomis=1, cpr=0"))
      }
    }
  }

  @Nested
  inner class ContactDifferences {
    @Test
    fun `should not report differences when phones and emails match in a different order`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(
          phoneNumbers = listOf(corePersonAddressPhone(type = "MOB", number = "07700 900000"), corePersonAddressPhone(extension = "123")),
          emailAddresses = listOf(
            OffenderEmailAddress(
              emailAddressId = 1,
              email = "test@justice.gov.uk",
              createdDateTime = LocalDateTime.parse("2025-02-03T10:20:30"),
              createdByUsername = "ME",
              lastUpdatedDateTime = null,
              lastUpdatedByUsername = null,
            ),
          ),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(
          contacts = listOf(
            reconciliationContact(type = "EMAIL", value = "test@justice.gov.uk"),
            reconciliationContact(extension = "123"),
            reconciliationContact(type = "MOBILE", value = "07700 900000"),
          ),
        ),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")).isNull()
      verify(telemetryClient, never()).trackEvent(anyString(), anyMap(), isNull())
    }

    @Test
    fun `should report contact differences`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(
          phoneNumbers = listOf(corePersonAddressPhone(extension = "123")),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(contacts = listOf(reconciliationContact())),
      )

      val mismatch = service.checkCorePersonMatch("A1234BC")

      assertThat(mismatch?.differences).containsExactly(
        entry("contacts", "nomis=[HOME/0114 555 5555/123], cpr=[HOME/0114 555 5555]"),
      )
      verify(telemetryClient).trackEvent(
        eq("$TELEMETRY_PREFIX-mismatch"),
        check { assertThat(it).containsEntry("differences5", "contacts") },
        isNull(),
      )
    }

    @Test
    fun `should report contacts missing from NOMIS`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC"),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(contacts = listOf(reconciliationContact(type = "EMAIL", value = "test@justice.gov.uk"))),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")?.differences).containsExactly(
        entry("contacts", "nomis=[], cpr=[EMAIL/test@justice.gov.uk]"),
      )
    }
  }

  @Nested
  inner class AliasDifferences {
    @Test
    fun `should not report differences when aliases match`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(offenders = listOf(nomisCoreOffender())),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(aliases = listOf(cprPrisonAlias())),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")).isNull()
      verify(telemetryClient, never()).trackEvent(anyString(), anyMap(), isNull())
    }

    @Test
    fun `should not report differences when NOMIS codes are translated to CPR codes`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(
          offenders = listOf(
            nomisCoreOffender().copy(
              title = CodeDescription(code = "DAME", description = "Dame"),
              sex = CodeDescription(code = "NK", description = "Not Known"),
              birthCountry = CodeDescription(code = "IOM", description = "Isle of Man"),
              ethnicity = CodeDescription(code = "W10", description = "White: Other"),
              suffix = CodeDescription(code = "SR", description = "Senior"),
              nameType = CodeDescription(code = "A", description = "Alias"),
              middleName2 = null,
            ),
          ),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(
          aliases = listOf(
            cprPrisonAlias().copy(
              titleCode = PrisonAlias.TitleCode.DME,
              sexCode = PrisonAlias.SexCode.N,
              birthCountry = PrisonAlias.BirthCountry.IMN,
              ethnicity = PrisonAlias.Ethnicity.W5,
              suffix = PrisonAlias.Suffix.Senior,
              nameType = PrisonAlias.NameType.ALIAS,
              middleNames = "FRED",
            ),
          ),
        ),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")).isNull()
    }

    @Test
    fun `should not report differences when aliases are in a different order`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(
          offenders = listOf(
            nomisCoreOffender(offenderId = 1).copy(workingName = false, lastName = "JONES"),
            nomisCoreOffender(offenderId = 2),
            nomisCoreOffender(offenderId = 3).copy(workingName = false, lastName = "BROWN"),
          ),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(
          aliases = listOf(
            cprPrisonAlias().copy(isPrimary = false, lastName = "BROWN"),
            cprPrisonAlias().copy(isPrimary = false, lastName = "JONES"),
            cprPrisonAlias(),
          ),
        ),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")).isNull()
    }

    @Test
    fun `should report alias differences`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(offenders = listOf(nomisCoreOffender())),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(aliases = listOf(cprPrisonAlias().copy(dateOfBirth = LocalDate.parse("1981-01-01")))),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")?.differences).containsExactly(
        entry("aliases", "0-dateOfBirth:nomis=1980-01-01, cpr=1981-01-01"),
      )
      verify(telemetryClient).trackEvent(
        eq("$TELEMETRY_PREFIX-mismatch"),
        check { assertThat(it).containsEntry("differences5", "aliases") },
        isNull(),
      )
    }

    @Test
    fun `should report a different number of aliases`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(
          offenders = listOf(nomisCoreOffender(offenderId = 1), nomisCoreOffender(offenderId = 2).copy(workingName = false)),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(aliases = listOf(cprPrisonAlias())),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")?.differences).containsExactly(
        entry("aliases", "nomis=2, cpr=1"),
      )
    }
  }

  @Nested
  inner class IdentifierDifferences {
    @Test
    fun `should not report differences when identifiers match across aliases in a different order`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(
          offenders = listOf(
            nomisCoreOffender(
              offenderId = 1,
              identifiers = listOf(nomisIdentifier(offenderId = 1, type = "PORT REF", identifier = "PR123")),
            ).copy(workingName = false, lastName = "JONES"),
            nomisCoreOffender(
              offenderId = 2,
              identifiers = listOf(nomisIdentifier(offenderId = 2, sequence = 1), nomisIdentifier(offenderId = 2, sequence = 2, type = "CRO", identifier = "123456/99A")),
            ),
          ),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(
          aliases = listOf(
            cprPrisonAlias(identifiers = listOf(cprPrisonIdentifier(type = PrisonIdentifier.Type.CRO, value = "123456/99A"), cprPrisonIdentifier())),
            cprPrisonAlias(identifiers = listOf(cprPrisonIdentifier(type = PrisonIdentifier.Type.PORT_REF, value = "PR123"))).copy(isPrimary = false, lastName = "JONES"),
          ),
        ),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")).isNull()
      verify(telemetryClient, never()).trackEvent(anyString(), anyMap(), isNull())
    }

    @Test
    fun `should not report differences when NOMIS PNC and CRO are in non-canonical form`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(
          offenders = listOf(
            nomisCoreOffender(
              identifiers = listOf(
                nomisIdentifier(sequence = 1, type = "PNC", identifier = "00/1234567v"),
                nomisIdentifier(sequence = 2, type = "CRO", identifier = "123/99D"),
              ),
            ),
          ),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(
          aliases = listOf(
            cprPrisonAlias(
              identifiers = listOf(
                cprPrisonIdentifier(type = PrisonIdentifier.Type.PNC, value = "2000/1234567V"),
                cprPrisonIdentifier(type = PrisonIdentifier.Type.CRO, value = "000123/99D"),
              ),
            ),
          ),
        ),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")).isNull()
    }

    @Test
    fun `should report identifier differences`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(offenders = listOf(nomisCoreOffender(identifiers = listOf(nomisIdentifier())))),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(aliases = listOf(cprPrisonAlias(identifiers = listOf(cprPrisonIdentifier().copy(comment = "Court"))))),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")?.differences).containsExactly(
        entry("aliases", "0-identifiers:nomis=[PNC/2000/1234567A/Police/true], cpr=[PNC/2000/1234567A/Court/true]"),
      )
      verify(telemetryClient).trackEvent(
        eq("$TELEMETRY_PREFIX-mismatch"),
        check { assertThat(it).containsEntry("differences5", "aliases") },
        isNull(),
      )
    }

    @Test
    fun `should report identifiers missing from CPR`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(offenders = listOf(nomisCoreOffender(identifiers = listOf(nomisIdentifier())))),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(aliases = listOf(cprPrisonAlias())),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")?.differences).containsExactly(
        entry("aliases", "0-identifiers:nomis=[PNC/2000/1234567A/Police/true], cpr=[]"),
      )
    }

    @Test
    fun `should report identifiers missing from NOMIS`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(offenders = listOf(nomisCoreOffender())),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(aliases = listOf(cprPrisonAlias(identifiers = listOf(cprPrisonIdentifier())))),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")?.differences).containsExactly(
        entry("aliases", "0-identifiers:nomis=[], cpr=[PNC/2000/1234567A/Police/true]"),
      )
    }

    @Test
    fun `should report identifiers attached to the wrong aliases`() = runTest {
      corePersonNomisApi.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC").copy(
          offenders = listOf(
            nomisCoreOffender(offenderId = 1, identifiers = listOf(nomisIdentifier(offenderId = 1))),
            nomisCoreOffender(offenderId = 2, identifiers = listOf(nomisIdentifier(offenderId = 2, type = "PORT REF", identifier = "PR123")))
              .copy(workingName = false, lastName = "JONES"),
          ),
        ),
      )
      cprApi.stubGetReconciliation(
        prisonNumber = "A1234BC",
        response = reconciliationDto().copy(
          aliases = listOf(
            cprPrisonAlias(identifiers = listOf(cprPrisonIdentifier())).copy(isPrimary = false, lastName = "JONES"),
            cprPrisonAlias(identifiers = listOf(cprPrisonIdentifier(type = PrisonIdentifier.Type.PORT_REF, value = "PR123"))),
          ),
        ),
      )

      assertThat(service.checkCorePersonMatch("A1234BC")?.differences).containsExactly(
        entry(
          "aliases",
          "0-identifiers:nomis=[PNC/2000/1234567A/Police/true], cpr=[PORT_REF/PR123/Police/true]," +
            "1-identifiers:nomis=[PORT_REF/PR123/Police/true], cpr=[PNC/2000/1234567A/Police/true]",
        ),
      )
    }
  }

  @Nested
  inner class FullReconciliation {
    @BeforeEach
    fun setUp() {
      reset(telemetryClient)

      nomisApi.stubGetAllLatestBookings(
        bookingId = 0,
        response = BookingIdsWithLast(
          lastBookingId = 10,
          prisonerIds = (1L..10L).map { PrisonerIds(bookingId = it, offenderNo = generateOffenderNo(sequence = it)) },
        ),
      )
      nomisApi.stubGetAllLatestBookings(
        bookingId = 10,
        response = BookingIdsWithLast(
          lastBookingId = 20,
          prisonerIds = (11L..20L).map { PrisonerIds(bookingId = it, offenderNo = generateOffenderNo(sequence = it)) },
        ),
      )
      nomisApi.stubGetAllLatestBookings(
        bookingId = 20,
        response = BookingIdsWithLast(
          lastBookingId = 30,
          prisonerIds = (21L..30L).map { PrisonerIds(bookingId = it, offenderNo = generateOffenderNo(sequence = it)) },
        ),
      )
      nomisApi.stubGetAllLatestBookings(
        bookingId = 30,
        response = BookingIdsWithLast(
          lastBookingId = 34,
          prisonerIds = (31L..34L).map { PrisonerIds(bookingId = it, offenderNo = generateOffenderNo(sequence = it)) },
        ),
      )

      // mock non-matching for first, second and last prisoners
      corePersonNomisApi.stubGetCorePersonReligions("A0001TZ", corePersonReligions(religion = "JEHV"))
      cprApi.stubGetReconciliation("A0001TZ", reconciliationDto(religion = "ATHE"))

      corePersonNomisApi.stubGetCorePersonReligions("A0002TZ", corePersonReligions(religion = "US"))
      cprApi.stubGetReconciliation("A0002TZ", reconciliationDto(religion = "BAHA"))

      corePersonNomisApi.stubGetCorePersonReligions("A0034TZ", corePersonReligions(religion = "IS"))
      cprApi.stubGetReconciliation("A0034TZ", reconciliationDto(religion = "BUDD"))

      // all others are ok
      (3L..<34L).forEach {
        val offenderNo = generateOffenderNo(sequence = it)
        corePersonNomisApi.stubGetCorePersonReligions(offenderNo, corePersonReligions(religion = "AGNO"))
        cprApi.stubGetReconciliation(offenderNo, reconciliationDto(religion = "AGNO"))
      }
    }

    @Test
    fun `will output report requested telemetry for full reconciliation`() = runTest {
      service.generateReconciliationReport(false)

      verify(telemetryClient).trackEvent(
        eq("coreperson-reports-reconciliation-requested"),
        check { assertThat(it).containsExactlyEntriesOf(mapOf("activeOnly" to "false", "fields" to "religion, religions, addresses, contacts, aliases")) },
        isNull(),
      )

      awaitReportFinished()
    }

    @Test
    fun `will output report requested telemetry for active only`() = runTest {
      service.generateReconciliationReport(true)

      verify(telemetryClient).trackEvent(
        eq("coreperson-reports-reconciliation-requested"),
        check { assertThat(it).containsExactlyEntriesOf(mapOf("activeOnly" to "true", "fields" to "religion, religions, addresses, contacts, aliases")) },
        isNull(),
      )

      awaitReportFinished()
    }

    @Test
    fun `should execute batches of prisoners for full reconciliation`() = runTest {
      service.generateReconciliationReport(false)

      awaitReportFinished()
      nomisApi.verify(
        getRequestedFor(urlPathEqualTo("/bookings/ids/latest-from-id"))
          .withQueryParam("bookingId", equalTo("0"))
          .withQueryParam("activeOnly", equalTo("false"))
          .withQueryParam("pageSize", equalTo(pageSize.toString())),
      )
      nomisApi.verify(
        // 34 prisoners will be spread over 4 pages of 10 prisoners each
        getRequestedFor(urlPathEqualTo("/bookings/ids/latest-from-id"))
          .withQueryParam("bookingId", equalTo("10"))
          .withQueryParam("activeOnly", equalTo("false"))
          .withQueryParam("pageSize", equalTo(pageSize.toString())),
      )
      nomisApi.verify(
        getRequestedFor(urlPathEqualTo("/bookings/ids/latest-from-id"))
          .withQueryParam("bookingId", equalTo("20"))
          .withQueryParam("activeOnly", equalTo("false"))
          .withQueryParam("pageSize", equalTo(pageSize.toString())),
      )
      nomisApi.verify(
        getRequestedFor(urlPathEqualTo("/bookings/ids/latest-from-id"))
          .withQueryParam("bookingId", equalTo("30"))
          .withQueryParam("activeOnly", equalTo("false"))
          .withQueryParam("pageSize", equalTo(pageSize.toString())),
      )
      nomisApi.checkForUnmatchedRequests()
    }

    @Test
    fun `should execute batches of prisoners for active only`() = runTest {
      service.generateReconciliationReport(true)

      awaitReportFinished()
      nomisApi.verify(
        getRequestedFor(urlPathEqualTo("/bookings/ids/latest-from-id"))
          .withQueryParam("bookingId", equalTo("0"))
          .withQueryParam("activeOnly", equalTo("true"))
          .withQueryParam("pageSize", equalTo(pageSize.toString())),
      )
      nomisApi.verify(
        // 34 prisoners will be spread over 4 pages of 10 prisoners each
        getRequestedFor(urlPathEqualTo("/bookings/ids/latest-from-id"))
          .withQueryParam("bookingId", equalTo("10"))
          .withQueryParam("activeOnly", equalTo("true"))
          .withQueryParam("pageSize", equalTo(pageSize.toString())),
      )
      nomisApi.verify(
        getRequestedFor(urlPathEqualTo("/bookings/ids/latest-from-id"))
          .withQueryParam("bookingId", equalTo("20"))
          .withQueryParam("activeOnly", equalTo("true"))
          .withQueryParam("pageSize", equalTo(pageSize.toString())),
      )
      nomisApi.verify(
        getRequestedFor(urlPathEqualTo("/bookings/ids/latest-from-id"))
          .withQueryParam("bookingId", equalTo("30"))
          .withQueryParam("activeOnly", equalTo("true"))
          .withQueryParam("pageSize", equalTo(pageSize.toString())),
      )
      nomisApi.checkForUnmatchedRequests()
    }

    @Test
    fun `should emit a mismatched custom event for each mismatch along with a summary`() = runTest {
      service.generateReconciliationReport(true)

      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("coreperson-reports-reconciliation-report"),
        check {
          assertThat(it).containsEntry("mismatch-count", "3")
        },
        isNull(),
      )

      verify(telemetryClient, times(3)).trackEvent(
        eq("coreperson-reports-reconciliation-mismatch"),
        telemetryCaptor.capture(),
        isNull(),
      )

      val mismatchedRecords = telemetryCaptor.allValues.map { it["prisonNumber"] }

      assertThat(mismatchedRecords).containsOnly("A0001TZ", "A0002TZ", "A0034TZ")
      with(telemetryCaptor.allValues.find { it["prisonNumber"] == "A0001TZ" }) {
        assertThat(this).containsEntry("bookingId", "1")
        assertThat(this).containsEntry("differences5", "religion, religions")
      }
      with(telemetryCaptor.allValues.find { it["prisonNumber"] == "A0002TZ" }) {
        assertThat(this).containsEntry("bookingId", "2")
        assertThat(this).containsEntry("differences5", "religion, religions")
      }
      with(telemetryCaptor.allValues.find { it["prisonNumber"] == "A0034TZ" }) {
        assertThat(this).containsEntry("bookingId", "34")
        assertThat(this).containsEntry("differences5", "religion, religions")
      }
    }

    @Test
    fun `will attempt to complete a report even if some of the checks fail`() = runTest {
      cprApi.stubGetReconciliation("A0002TZ", status = HttpStatus.INTERNAL_SERVER_ERROR)

      service.generateReconciliationReport(true)

      awaitReportFinished()

      verify(telemetryClient, times(1)).trackEvent(
        eq("coreperson-reports-reconciliation-mismatch-error"),
        any(),
        isNull(),
      )

      verify(telemetryClient).trackEvent(
        eq("coreperson-reports-reconciliation-report"),
        check {
          assertThat(it).containsEntry("mismatch-count", "2")
        },
        isNull(),
      )
    }

    @Test
    fun `will complete a report even if a core person from Nomis does not exist`() = runTest {
      corePersonNomisApi.stubGetCorePersonReligions(status = NOT_FOUND)

      service.generateReconciliationReport(true)

      awaitReportFinished()

      verify(telemetryClient, times(0)).trackEvent(
        eq("coreperson-reports-reconciliation-mismatch-error"),
        any(),
        isNull(),
      )

      verify(telemetryClient).trackEvent(
        eq("coreperson-reports-reconciliation-report"),
        check {
          assertThat(it).containsEntry("mismatch-count", "3")
        },
        isNull(),
      )
    }

    @Test
    fun `will complete a report even if a core person from dps does not exist`() = runTest {
      cprApi.stubGetReconciliation("A0002TZ", status = NOT_FOUND)

      service.generateReconciliationReport(true)

      awaitReportFinished()

      verify(telemetryClient, times(0)).trackEvent(
        eq("coreperson-reports-reconciliation-mismatch-error"),
        any(),
        isNull(),
      )

      verify(telemetryClient).trackEvent(
        eq("coreperson-reports-reconciliation-report"),
        check {
          assertThat(it).containsEntry("mismatch-count", "3")
        },
        isNull(),
      )
    }

    @Test
    fun `will complete a report even if a core person from both nomis and dps do not exist`() = runTest {
      corePersonNomisApi.stubGetCorePersonReligions("A0002TZ", status = NOT_FOUND)
      cprApi.stubGetReconciliation("A0002TZ", status = NOT_FOUND)

      service.generateReconciliationReport(true)

      awaitReportFinished()

      verify(telemetryClient, times(0)).trackEvent(
        eq("coreperson-reports-reconciliation-mismatch-error"),
        any(),
        isNull(),
      )

      verify(telemetryClient).trackEvent(
        eq("coreperson-reports-reconciliation-report"),
        check {
          assertThat(it).containsEntry("mismatch-count", "2")
        },
        isNull(),
      )
    }

    @Test
    fun `will attempt to complete a report even if the first page fails`() = runTest {
      nomisApi.stubGetAllLatestBookings(bookingId = 0, errorStatus = HttpStatus.INTERNAL_SERVER_ERROR)

      service.generateReconciliationReport(true)

      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("coreperson-reports-reconciliation-mismatch-page-error"),
        any(),
        isNull(),
      )
    }

    @Test
    fun `will attempt to complete a report even if whole pages of the checks fail`() = runTest {
      nomisApi.stubGetAllLatestBookings(bookingId = 20, errorStatus = HttpStatus.INTERNAL_SERVER_ERROR)

      service.generateReconciliationReport(true)

      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("coreperson-reports-reconciliation-mismatch-page-error"),
        any(),
        isNull(),
      )

      verify(telemetryClient).trackEvent(
        eq("coreperson-reports-reconciliation-report"),
        check {
          assertThat(it).containsEntry("mismatch-count", "3")
        },
        isNull(),
      )
    }
  }

  fun stubGetCorePerson(
    prisonNumber: String = "A1234BC",
    religion: String? = null,
    fixedDelay: Int = 0,
  ) = corePersonNomisApi.stubGetCorePersonReligions(
    response = corePersonReligions(religion = religion),
    fixedDelay = fixedDelay,
    prisonNumber = prisonNumber,
  )

  private fun awaitReportFinished() {
    await untilAsserted {
      verify(telemetryClient).trackEvent(
        eq("coreperson-reports-reconciliation-report"),
        any(),
        isNull(),
      )
    }
  }
}
