package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson

import com.github.tomakehurst.wiremock.client.WireMock.equalToJson
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CorePersonInsertReligionRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CorePersonMergeRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CorePersonReligionRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateCorePersonAliasRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateOffenderEmailRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateOffenderIdentifierRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateOffenderIdentifiersRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateOffenderPhoneRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.MovedOffenderIdentifier
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateCorePersonAliasRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateOffenderEmailRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateOffenderIdentifierRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpdateOffenderPhoneRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService
import java.time.LocalDate

@SpringAPIServiceTest
@Import(
  CorePersonNomisApiService::class,
  CorePersonNomisApiMockServer::class,
  RetryApiService::class,
)
class CorePersonNomisApiServiceTest {
  @Autowired
  private lateinit var apiService: CorePersonNomisApiService

  @Autowired
  private lateinit var mockServer: CorePersonNomisApiMockServer

  @Autowired
  private lateinit var jsonMapper: JsonMapper

  @Nested
  inner class GetCorePersonForReconciliation {
    @Test
    fun `will pass prison number to service`() = runTest {
      mockServer.stubGetCorePersonForReconciliation("A1234BC")

      apiService.getPrisonerForReconciliation(prisonNumber = "A1234BC")

      mockServer.verify(
        getRequestedFor(urlPathEqualTo("/core-person/A1234BC/reconciliation")),
      )
    }

    @Test
    fun `will return core person`() = runTest {
      mockServer.stubGetCorePersonForReconciliation(
        prisonNumber = "A1234BC",
        response = corePerson(prisonNumber = "A1234BC", religion = "JEHV"),
      )

      val corePerson = apiService.getPrisonerForReconciliation(prisonNumber = "A1234BC")!!

      assertThat(corePerson.beliefs!!.first().belief.code).isEqualTo("JEHV")
    }
  }

  @Nested
  inner class GetCorePersonReligion {
    @Test
    fun `will pass NOMIS id to service`() = runTest {
      mockServer.stubGetCorePersonReligions("A1234BC")

      apiService.getPrisonerReligions(prisonNumber = "A1234BC")

      mockServer.verify(
        getRequestedFor(urlPathEqualTo("/core-person/A1234BC/religions")),
      )
    }

    @Test
    fun `will return core person`() = runTest {
      mockServer.stubGetCorePersonReligions(
        prisonNumber = "A1234BC",
        corePersonReligions(
          religion = "JEHV",
        ),
      )

      val corePerson = apiService.getPrisonerReligions(prisonNumber = "A1234BC")!!

      assertThat(corePerson.first().belief.code).isEqualTo("JEHV")
    }
  }

  @Nested
  inner class MergeReligions {
    @Test
    fun `will pass NOMIS id to service`() = runTest {
      mockServer.stubMergeCorePersonReligions("A1234BC")

      apiService.mergeReligions("A1234BC", mergeRequest())

      mockServer.verify(
        postRequestedFor(urlPathEqualTo("/core-person/A1234BC/merge")),
      )
    }

    @Test
    fun `will post merge request`() = runTest {
      val mergeRequest = mergeRequest()

      mockServer.stubMergeCorePersonReligions("A1234BC")

      apiService.mergeReligions("A1234BC", mergeRequest)

      mockServer.verify(
        postRequestedFor(urlPathEqualTo("/core-person/A1234BC/merge"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(mergeRequest))),
      )
    }
  }

  @Nested
  inner class InsertReligion {
    private val prisonNumber = "A1234BC"
    private val request = CorePersonInsertReligionRequest(
      beliefCode = "JEHV",
      startDate = LocalDate.parse("2024-01-01"),
      comments = "Updated religion",
    )

    @Test
    fun `will post the prisoner religion request`() = runTest {
      mockServer.stubInsertReligion(prisonNumber)

      apiService.insertReligion(prisonNumber, request)

      mockServer.verify(
        postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/religion"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(request))),
      )
    }

    @Test
    fun `will return the inserted religion id`() = runTest {
      mockServer.stubInsertReligion(prisonNumber, beliefId = 98765L)

      val beliefId = apiService.insertReligion(prisonNumber, request)

      assertThat(beliefId).isEqualTo(98765L)
    }
  }

  @Nested
  inner class CreateOffenderPhone {
    private val prisonNumber = "A1234BC"
    private val request = CreateOffenderPhoneRequest(
      number = "07700 900000",
      extension = "123",
      typeCode = "MOB",
    )

    @Test
    fun `will post the phone request`() = runTest {
      mockServer.stubCreateOffenderPhone(prisonNumber)

      apiService.createOffenderPhone(prisonNumber, request)

      mockServer.verify(
        postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/phone"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(request))),
      )
    }

    @Nested
    inner class CreateOffenderAddressPhone {
      private val prisonNumber = "A1234BC"
      private val addressId = 67890L
      private val request = CreateOffenderPhoneRequest(
        number = "07700 900000",
        extension = "123",
        typeCode = "MOB",
      )

      @Test
      fun `will post the phone request for an address`() = runTest {
        mockServer.stubCreateOffenderAddressPhone(prisonNumber, addressId)

        apiService.createOffenderAddressPhone(prisonNumber, addressId, request)

        mockServer.verify(
          postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/address/$addressId/phone"))
            .withRequestBody(equalToJson(jsonMapper.writeValueAsString(request))),
        )
      }

      @Test
      fun `will return the created phone id`() = runTest {
        mockServer.stubCreateOffenderAddressPhone(prisonNumber, addressId, phoneId = 98765L)

        val response = apiService.createOffenderAddressPhone(prisonNumber, addressId, request)

        assertThat(response.phoneId).isEqualTo(98765L)
      }
    }

    @Test
    fun `will return the created phone id`() = runTest {
      mockServer.stubCreateOffenderPhone(prisonNumber, phoneId = 98765L)

      val response = apiService.createOffenderPhone(prisonNumber, request)

      assertThat(response.phoneId).isEqualTo(98765L)
    }
  }

  @Nested
  inner class CreateOffenderEmail {
    private val prisonNumber = "A1234BC"
    private val request = CreateOffenderEmailRequest(email = "test@justice.gov.uk")

    @Test
    fun `will post the email request`() = runTest {
      mockServer.stubCreateOffenderEmail(prisonNumber)

      apiService.createOffenderEmail(prisonNumber, request)

      mockServer.verify(
        postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/email"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(request))),
      )
    }

    @Test
    fun `will return the created email address id`() = runTest {
      mockServer.stubCreateOffenderEmail(prisonNumber, emailAddressId = 98765L)

      val response = apiService.createOffenderEmail(prisonNumber, request)

      assertThat(response.emailAddressId).isEqualTo(98765L)
    }
  }

  @Nested
  inner class UpdateOffenderPhone {
    private val prisonNumber = "A1234BC"
    private val phoneId = 54321L
    private val request = UpdateOffenderPhoneRequest(
      number = "07700 900000",
      extension = "123",
      typeCode = "MOB",
    )

    @Test
    fun `will put the phone request`() = runTest {
      mockServer.stubUpdateOffenderPhone(prisonNumber, phoneId)

      apiService.updateOffenderPhone(prisonNumber, phoneId, request)

      mockServer.verify(
        putRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/phone/$phoneId"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(request))),
      )
    }
  }

  @Nested
  inner class UpdateOffenderAddressPhone {
    private val prisonNumber = "A1234BC"
    private val addressId = 67890L
    private val phoneId = 54321L
    private val request = UpdateOffenderPhoneRequest(
      number = "07700 900000",
      extension = "123",
      typeCode = "MOB",
    )

    @Test
    fun `will put the phone request for an address`() = runTest {
      mockServer.stubUpdateOffenderAddressPhone(prisonNumber, addressId, phoneId)

      apiService.updateOffenderAddressPhone(prisonNumber, addressId, phoneId, request)

      mockServer.verify(
        putRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/address/$addressId/phone/$phoneId"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(request))),
      )
    }
  }

  @Nested
  inner class CreateOffenderIdentifiers {
    private val prisonNumber = "A1234BC"
    private val request = CreateOffenderIdentifiersRequest(
      identifiers = listOf(CreateOffenderIdentifierRequest(type = "PNC", identifier = "2000/1234567A", verified = true, issuedAuthority = "Met Police")),
    )

    @Test
    fun `will post the identifiers request`() = runTest {
      mockServer.stubCreateOffenderIdentifiers(prisonNumber)

      apiService.createOffenderIdentifiers(prisonNumber, request)

      mockServer.verify(
        postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/identifiers"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(request))),
      )
    }

    @Test
    fun `will return the created identifiers`() = runTest {
      mockServer.stubCreateOffenderIdentifiers(prisonNumber, offenderId = 98765L, sequences = listOf(3L))

      val response = apiService.createOffenderIdentifiers(prisonNumber, request)

      assertThat(response.offenderId).isEqualTo(98765L)
      assertThat(response.identifiers.map { it.sequence }).containsExactly(3L)
    }
  }

  @Nested
  inner class UpdateOffenderEmail {
    private val prisonNumber = "A1234BC"
    private val emailAddressId = 54321L
    private val request = UpdateOffenderEmailRequest(email = "test@justice.gov.uk")

    @Test
    fun `will put the email request`() = runTest {
      mockServer.stubUpdateOffenderEmail(prisonNumber, emailAddressId)

      apiService.updateOffenderEmail(prisonNumber, emailAddressId, request)

      mockServer.verify(
        putRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/email/$emailAddressId"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(request))),
      )
    }
  }

  @Nested
  inner class UpdateOffenderIdentifier {
    private val offenderId = 12345L
    private val sequence = 3L
    private val request = UpdateOffenderIdentifierRequest(identifier = "2000/1234567A", issuedAuthority = "Met Police", verified = true)

    @Test
    fun `will put the identifier request`() = runTest {
      mockServer.stubUpdateOffenderIdentifier(offenderId, sequence)

      apiService.updateOffenderIdentifier(offenderId, sequence, request)

      mockServer.verify(
        putRequestedFor(urlPathEqualTo("/core-person/$offenderId/identifier/$sequence"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(request))),
      )
    }
  }

  @Nested
  inner class CreateAlias {
    private val prisonNumber = "A1234BC"
    private val request = CreateCorePersonAliasRequest(
      firstName = "JOHN",
      lastName = "SMITH",
      dateOfBirth = LocalDate.parse("1980-01-01"),
      sexCode = "M",
      middleName1 = "FRED",
      middleName2 = "JAMES",
      titleCode = "MR",
      suffixCode = "JR",
      ethnicityCode = "W1",
      nameTypeCode = "CN",
      birthPlace = "LEEDS",
      birthCountryCode = "ENG",
      workingName = false,
    )

    @Test
    fun `will post the alias request`() = runTest {
      mockServer.stubCreateAlias(prisonNumber)

      apiService.createAlias(prisonNumber, request)

      mockServer.verify(
        postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/alias"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(request))),
      )
    }

    @Test
    fun `will return the created alias offender id`() = runTest {
      mockServer.stubCreateAlias(prisonNumber, offenderId = 98765L)

      val response = apiService.createAlias(prisonNumber, request)

      assertThat(response.offenderId).isEqualTo(98765L)
    }

    @Test
    fun `will return any moved identifiers`() = runTest {
      val moved = MovedOffenderIdentifier(oldOffenderId = 12345L, oldSequence = 1, newOffenderId = 98765L, newSequence = 1)
      mockServer.stubCreateAlias(prisonNumber, offenderId = 98765L, movedIdentifiers = listOf(moved))

      val response = apiService.createAlias(prisonNumber, request)

      assertThat(response.movedIdentifiers).containsExactly(moved)
    }
  }

  @Nested
  inner class UpdateAlias {
    private val offenderId = 12345L
    private val request = UpdateCorePersonAliasRequest(
      firstName = "JOHN",
      lastName = "SMITH",
      dateOfBirth = LocalDate.parse("1980-01-01"),
      sexCode = "M",
      middleName1 = "FRED",
      middleName2 = "JAMES",
      titleCode = "MR",
      suffixCode = "JR",
      ethnicityCode = "W1",
      nameTypeCode = "CN",
      birthPlace = "LEEDS",
      birthCountryCode = "ENG",
      workingName = false,
    )

    @Test
    fun `will put the alias request`() = runTest {
      mockServer.stubUpdateAlias(offenderId)

      apiService.updateAlias(offenderId, request)

      mockServer.verify(
        putRequestedFor(urlPathEqualTo("/core-person/$offenderId/alias"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(request))),
      )
    }

    @Test
    fun `will return any moved identifiers`() = runTest {
      val moved = MovedOffenderIdentifier(oldOffenderId = 98765L, oldSequence = 1, newOffenderId = offenderId, newSequence = 3)
      mockServer.stubUpdateAlias(offenderId, movedIdentifiers = listOf(moved))

      val response = apiService.updateAlias(offenderId, request)

      assertThat(response.movedIdentifiers).containsExactly(moved)
    }
  }

  private fun mergeRequest() = CorePersonMergeRequest(
    listOf(
      CorePersonReligionRequest(
        beliefId = 12345L,
        endDate = LocalDate.parse("2024-01-01"),
      ),
    ),
  )
}
