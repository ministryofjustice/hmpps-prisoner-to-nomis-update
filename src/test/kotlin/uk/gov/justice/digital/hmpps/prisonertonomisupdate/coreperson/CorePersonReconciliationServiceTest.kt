package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson

import com.microsoft.applicationinsights.TelemetryClient
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedClass
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.Mockito.mock
import org.springframework.test.util.ReflectionTestUtils
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.NomisApiService
import java.time.LocalDate
import java.time.LocalDateTime

class CorePersonReconciliationServiceTest {
  private val telemetryClient: TelemetryClient = mock()
  private val cprCorePersonApiService: CorePersonCprApiService = mock()
  private val nomisCorePersonApiService: CorePersonNomisApiService = mock()
  private val nomisApiService: NomisApiService = mock()
  private val service = CorePersonReconciliationService(
    telemetryClient,
    cprCorePersonApiService,
    nomisCorePersonApiService,
    nomisApiService,
    20,
    "religions",
  )
  private val contactService = CorePersonReconciliationService(
    telemetryClient,
    cprCorePersonApiService,
    nomisCorePersonApiService,
    nomisApiService,
    20,
    "contacts",
  )

  @Nested
  @ParameterizedClass
  @CsvSource(
    value = [
      ",,true",
      ",2016-06-01,false",
      "2016-06-01,,false",
      "2016-06-01,2016-06-01,true",
      "2016-06-01,2016-07-01,false",
    ],
  )
  inner class LocalDateTests(private val nomisDate: LocalDate?, private val cprDate: LocalDate?, private val fieldsEquals: Boolean) {
    @Test
    fun `start date test`() {
      val nomis = listOf(createReligion().copy(startDate = nomisDate))
      val cpr = listOf(createReligion().copy(startDate = cprDate))
      comparePrisonerReligions(nomis, cpr, fieldsEquals, "startDate", nomisDate, cprDate)
    }

    @Test
    fun `end date test`() {
      val nomis = listOf(createReligion().copy(endDate = nomisDate))
      val cpr = listOf(createReligion().copy(endDate = cprDate))
      comparePrisonerReligions(nomis, cpr, fieldsEquals, "endDate", nomisDate, cprDate)
    }
  }

  @Nested
  @ParameterizedClass
  @CsvSource(
    value = [
      ",,true",
      ",2016-06-01T01:02:03,false",
      "2016-06-01T01:02:03,,false",
      "2016-06-01T01:02:03,2016-06-01T01:02:03,true",
      "2016-06-01T01:02:03,2016-06-01T23:02:03,true",
      "2016-06-01T01:02:03,2016-06-02T02:02:04,false",
      "2016-06-01T01:02:03,2016-07-01T01:02:03,false",
    ],
  )
  inner class LocalDateTimeCreatedTests(private val nomisDate: LocalDateTime?, private val cprDate: LocalDateTime?, private val fieldsEquals: Boolean) {
    @Test
    fun `create date time test`() {
      // null tests not valid for create date time
      if (nomisDate == null || cprDate == null) return
      val nomis = listOf(createReligion().copy(createDatetime = nomisDate))
      val cpr = listOf(createReligion().copy(createDatetime = cprDate))
      comparePrisonerReligions(nomis, cpr, fieldsEquals, "createDatetime", nomisDate, cprDate)
    }
  }

  @Nested
  inner class ReligionCommentsDifference {
    @Test
    fun `will treat an empty CPR comment as null`() {
      val nomis = listOf(createReligion().copy(comments = null))
      val cpr = listOf(createReligion().copy(comments = ""))
      comparePrisonerReligions(nomis, cpr, true, "comments", null, "")
    }

    @Test
    fun `will report a CPR comment that differs from a null NOMIS comment`() {
      val nomis = listOf(createReligion().copy(comments = null))
      val cpr = listOf(createReligion().copy(comments = "Some comments"))
      comparePrisonerReligions(nomis, cpr, false, "comments", null, "Some comments")
    }
  }

  @Nested
  inner class ContactsDifference {
    @Test
    fun `will not report matching contacts`() {
      val contact = createContact()

      assertContactDifference(listOf(contact), listOf(contact), emptyMap())
    }

    @Nested
    inner class AliasIdentifierDifferences {
      private val nomis = corePerson().copy(offenders = listOf(nomisCoreOffender(identifiers = listOf(nomisIdentifier())))).toPerson().aliases
      private val cpr = reconciliationDto().copy(aliases = listOf(cprPrisonAlias())).toPerson().aliases

      @Test
      fun `will reconcile identifiers when aliases are configured`() {
        val differences = mutableMapOf<String, String>()

        ReflectionTestUtils.invokeMethod<Void>(serviceForFields("aliases"), "appendAliasesDifference", nomis, cpr, differences)

        assertThat(differences).containsEntry("aliases", "0-identifiers:nomis=[PNC/2000/1234567A/Police/true], cpr=[]")
      }

      @Test
      fun `will not reconcile identifiers when only the obsolete identifiers field is configured`() {
        val differences = mutableMapOf<String, String>()

        ReflectionTestUtils.invokeMethod<Void>(serviceForFields("identifiers"), "appendAliasesDifference", nomis, cpr, differences)

        assertThat(differences).isEmpty()
      }
    }

    private fun serviceForFields(fields: String) = CorePersonReconciliationService(
      telemetryClient,
      cprCorePersonApiService,
      nomisCorePersonApiService,
      nomisApiService,
      20,
      fields,
    )

    @Test
    fun `will report a different number of contacts`() {
      assertContactDifference(
        listOf(createContact()),
        emptyList(),
        mapOf("contacts" to "nomis=[PHONE/0123456789/123], cpr=[]"),
      )
    }

    @Test
    fun `will report contact type differences`() {
      assertContactDifference(
        listOf(createContact()),
        listOf(createContact().copy(type = "MOBILE")),
        mapOf("contacts" to "nomis=[PHONE/0123456789/123], cpr=[MOBILE/0123456789/123]"),
      )
    }

    @Test
    fun `will report contact value differences`() {
      assertContactDifference(
        listOf(createContact()),
        listOf(createContact().copy(value = "0987654321")),
        mapOf("contacts" to "nomis=[PHONE/0123456789/123], cpr=[PHONE/0987654321/123]"),
      )
    }

    @Test
    fun `will report contact extension differences`() {
      assertContactDifference(
        listOf(createContact()),
        listOf(createContact().copy(extension = "456")),
        mapOf("contacts" to "nomis=[PHONE/0123456789/123], cpr=[PHONE/0123456789/456]"),
      )
    }

    @Test
    fun `will not report contacts when the field is not configured for reconciliation`() {
      val differences = mutableMapOf<String, String>()

      ReflectionTestUtils.invokeMethod<Void>(
        service,
        "appendDifference",
        listOf(createContact()),
        emptyList<PrisonerContact>(),
        differences,
        "contacts",
      )

      assertThat(differences).isEmpty()
    }
  }

  private fun assertContactDifference(
    nomis: List<PrisonerContact>,
    cpr: List<PrisonerContact>,
    expected: Map<String, String>,
  ) {
    val differences = mutableMapOf<String, String>()
    ReflectionTestUtils.invokeMethod<Void>(
      contactService,
      "appendDifference",
      nomis,
      cpr,
      differences,
      "contacts",
    )

    assertThat(differences).isEqualTo(expected)
  }

  private fun createContact(): PrisonerContact = PrisonerContact(
    type = "PHONE",
    value = "0123456789",
    extension = "123",
  )

  private fun comparePrisonerReligions(
    nomis: List<PrisonerReligion>,
    cpr: List<PrisonerReligion>,
    fieldsEquals: Boolean,
    field: String,
    nomisField: Any?,
    cprField: Any?,
  ) {
    val differences = mutableMapOf<String, String>()
    ReflectionTestUtils.invokeMethod<Void>(
      service,
      "appendReligionsDifference",
      nomis,
      cpr,
      differences,
    )

    if (fieldsEquals) {
      assertThat(differences).isEmpty()
    } else {
      assertThat(differences).containsEntry("religions", "0-$field:nomis=$nomisField, cpr=$cprField")
    }
  }

  private fun createReligion(): PrisonerReligion = PrisonerReligion(
    religion = "BOB",
    startDate = LocalDate.parse("2022-01-01"),
    endDate = LocalDate.parse("2023-01-01"),
    current = true,
    comments = "Some comments",
    createDatetime = LocalDateTime.parse("2025-02-03T10:20:30"),
    modifyDatetime = null,
  )
}
