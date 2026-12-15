package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.alias

import com.github.tomakehurst.wiremock.client.WireMock.equalToJson
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.web.reactive.function.client.WebClientResponseException
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonMappingApiService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService

@SpringAPIServiceTest
@Import(CorePersonMappingApiService::class, CorePersonAliasMappingApiMockServer::class, RetryApiService::class)
class CorePersonMappingApiServiceAliasTest(
  @Autowired private val apiService: CorePersonMappingApiService,
  @Autowired private val mockServer: CorePersonAliasMappingApiMockServer,
  @Autowired private val jsonMapper: JsonMapper,
) {
  private val cprAliasId = "4f2b1d8a-9f3c-4a1f-8b2d-112233445566"

  @Nested
  inner class GetByCprAliasId {
    @Test
    fun `will request a mapping by CPR alias id`() = runTest {
      mockServer.stubGetAliasMapping(cprAliasId)

      apiService.getByCprAliasId(cprAliasId)

      mockServer.verify(
        getRequestedFor(urlPathEqualTo("/mapping/core-person/alias/cpr-id/$cprAliasId")),
      )
    }

    @Test
    fun `will return the mapping`() = runTest {
      mockServer.stubGetAliasMapping(cprAliasId)

      val mapping = apiService.getByCprAliasId(cprAliasId)

      assertThat(mapping.cprId).isEqualTo(cprAliasId)
      assertThat(mapping.nomisOffenderId).isEqualTo(12345L)
    }

    @Test
    fun `will throw when the mapping does not exist`() = runTest {
      mockServer.stubGetAliasMapping(cprAliasId, mapping = null)

      assertThrows<WebClientResponseException.NotFound> {
        apiService.getByCprAliasId(cprAliasId)
      }
    }
  }

  @Nested
  inner class GetByCprAliasIdOrNull {
    @Test
    fun `will request a mapping by CPR alias id`() = runTest {
      mockServer.stubGetAliasMapping(cprAliasId)

      apiService.getByCprAliasIdOrNull(cprAliasId)

      mockServer.verify(
        getRequestedFor(urlPathEqualTo("/mapping/core-person/alias/cpr-id/$cprAliasId")),
      )
    }

    @Test
    fun `will return the mapping`() = runTest {
      mockServer.stubGetAliasMapping(cprAliasId)

      val mapping = apiService.getByCprAliasIdOrNull(cprAliasId)

      assertThat(mapping?.cprId).isEqualTo(cprAliasId)
      assertThat(mapping?.nomisOffenderId).isEqualTo(12345L)
    }

    @Test
    fun `will return null when the mapping does not exist`() = runTest {
      mockServer.stubGetAliasMapping(cprAliasId, mapping = null)

      assertThat(apiService.getByCprAliasIdOrNull(cprAliasId)).isNull()
    }
  }

  @Nested
  inner class CreateAliasMapping {
    @Test
    fun `will pass mapping to service`() = runTest {
      val mapping = aliasMapping(cprAliasId)
      mockServer.stubCreateAliasMapping()

      apiService.createAliasMapping(mapping)

      mockServer.verify(
        postRequestedFor(urlPathEqualTo("/mapping/core-person/alias"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(mapping))),
      )
    }
  }
}
