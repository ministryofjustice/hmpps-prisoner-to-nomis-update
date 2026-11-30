package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson

import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonCprApiExtension.Companion.corePersonCprApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonReligion.ReligionCode
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService

@SpringAPIServiceTest
@Import(
  CorePersonCprApiService::class,
  CorePersonConfiguration::class,
  CorePersonCprApiMockServer::class,
  RetryApiService::class,
)
class CorePersonCprApiServiceTest {
  @Autowired
  private lateinit var apiService: CorePersonCprApiService

  @Nested
  inner class GetReconciliation {
    @Test
    fun `will call the GET reconciliation endpoint`() = runTest {
      corePersonCprApi.stubGetReconciliation("A1234BC")

      val response = apiService.getReconciliation("A1234BC")

      assertThat(response).isEqualTo(reconciliationDto())
      corePersonCprApi.verify(
        getRequestedFor(urlPathEqualTo("/syscon-sync/person/A1234BC/reconciliation")),
      )
    }

    @Test
    fun `returns null when the prisoner is not found`() = runTest {
      corePersonCprApi.stubGetReconciliation("A1234BC", status = HttpStatus.NOT_FOUND)

      assertThat(apiService.getReconciliation("A1234BC")).isNull()
    }
  }

  @Nested
  inner class GetCorePersonReligionHistory {
    @Test
    fun `will call the GET core person religion history endpoint`() = runTest {
      corePersonCprApi.stubGetCorePersonReligionHistory("A1234BC")

      apiService.getCorePersonReligionHistory("A1234BC")

      corePersonCprApi.verify(
        getRequestedFor(urlPathEqualTo("/person/prison/A1234BC/religion-history")),
      )
    }
  }

  @Nested
  inner class GetReligion {
    private val prisonNumber = "A1234BC"
    private val cprReligionId = "80bbf11f-1ccc-4ad3-a9f1-7c529645b0a1"

    @Test
    fun `will call the GET religion endpoint with prisoner and CPR religion ids`() = runTest {
      corePersonCprApi.stubGetReligion(prisonNumber, cprReligionId)

      apiService.getReligion(prisonNumber, cprReligionId)

      corePersonCprApi.verify(
        getRequestedFor(urlPathEqualTo("/syscon-sync/person/$prisonNumber/religion/$cprReligionId")),
      )
    }

    @Test
    fun `will return the religion record`() = runTest {
      corePersonCprApi.stubGetReligion(prisonNumber, cprReligionId)

      val response = apiService.getReligion(prisonNumber, cprReligionId)

      assertThat(response.prisonNumber).isEqualTo(prisonNumber)
      assertThat(response.religion.cprReligionId).isEqualTo(cprReligionId)
      assertThat(response.religion.religionCode).isEqualTo(ReligionCode.JEHV)
      assertThat(response.religion.comments).isEqualTo("Updated religion")
    }
  }

  @Nested
  inner class GetPrisonerContact {
    private val prisonNumber = "A1234BC"
    private val cprContactId = "80bbf11f-1ccc-4ad3-a9f1-7c529645b0a1"

    @Test
    fun `will call the GET prisoner contact endpoint`() = runTest {
      corePersonCprApi.stubGetPrisonerContact(prisonNumber, cprContactId)

      apiService.getPrisonerContact(prisonNumber, cprContactId)

      corePersonCprApi.verify(
        getRequestedFor(urlPathEqualTo("/syscon-sync/person/$prisonNumber/contact/$cprContactId")),
      )
    }

    @Test
    fun `will return the prisoner contact`() = runTest {
      corePersonCprApi.stubGetPrisonerContact(prisonNumber, cprContactId)

      val response = apiService.getPrisonerContact(prisonNumber, cprContactId)

      assertThat(response.prisonNumber).isEqualTo(prisonNumber)
      assertThat(response.value).isEqualTo("01234567890")
    }
  }
}
