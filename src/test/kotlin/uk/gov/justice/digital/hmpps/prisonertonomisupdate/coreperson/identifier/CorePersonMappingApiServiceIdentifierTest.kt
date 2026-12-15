package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.identifier

import com.github.tomakehurst.wiremock.client.WireMock.equalToJson
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.web.reactive.function.client.WebClientResponseException
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonMappingApiService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.MovedOffenderIdentifierMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService

@SpringAPIServiceTest
@Import(CorePersonMappingApiService::class, CorePersonIdentifierMappingApiMockServer::class, RetryApiService::class)
class CorePersonMappingApiServiceIdentifierTest(
  @Autowired private val apiService: CorePersonMappingApiService,
  @Autowired private val mockServer: CorePersonIdentifierMappingApiMockServer,
  @Autowired private val jsonMapper: JsonMapper,
) {
  private val cprIdentifierId = "9c3e2d1b-1ccc-4ad3-a9f1-7c529645b0a1"

  @Nested
  inner class GetByCprIdentifierId {
    @Test
    fun `will request a mapping by CPR identifier id`() = runTest {
      mockServer.stubGetIdentifierMapping(cprIdentifierId)

      apiService.getByCprIdentifierId(cprIdentifierId)

      mockServer.verify(
        getRequestedFor(urlPathEqualTo("/mapping/core-person/identifier/cpr-id/$cprIdentifierId")),
      )
    }

    @Test
    fun `will return the mapping`() = runTest {
      mockServer.stubGetIdentifierMapping(cprIdentifierId)

      val mapping = apiService.getByCprIdentifierId(cprIdentifierId)

      assertThat(mapping.nomisOffenderId).isEqualTo(12345L)
      assertThat(mapping.nomisIdentifierSequence).isEqualTo(1)
    }

    @Test
    fun `will throw when the mapping does not exist`() = runTest {
      mockServer.stubGetIdentifierMapping(cprIdentifierId, mapping = null)

      assertThrows<WebClientResponseException.NotFound> {
        apiService.getByCprIdentifierId(cprIdentifierId)
      }
    }
  }

  @Nested
  inner class GetByCprIdentifierIdOrNull {
    @Test
    fun `will request a mapping by CPR identifier id`() = runTest {
      mockServer.stubGetIdentifierMapping(cprIdentifierId)

      apiService.getByCprIdentifierIdOrNull(cprIdentifierId)

      mockServer.verify(
        getRequestedFor(urlPathEqualTo("/mapping/core-person/identifier/cpr-id/$cprIdentifierId")),
      )
    }

    @Test
    fun `will return the mapping`() = runTest {
      mockServer.stubGetIdentifierMapping(cprIdentifierId)

      val mapping = apiService.getByCprIdentifierIdOrNull(cprIdentifierId)

      assertThat(mapping?.cprId).isEqualTo(cprIdentifierId)
      assertThat(mapping?.nomisOffenderId).isEqualTo(12345L)
      assertThat(mapping?.nomisIdentifierSequence).isEqualTo(1)
    }

    @Test
    fun `will return null when the mapping does not exist`() = runTest {
      mockServer.stubGetIdentifierMapping(cprIdentifierId, mapping = null)

      assertThat(apiService.getByCprIdentifierIdOrNull(cprIdentifierId)).isNull()
    }
  }

  @Nested
  inner class CreateIdentifierMapping {
    @Test
    fun `will pass mapping to service`() = runTest {
      val mapping = identifierMapping(cprIdentifierId)
      mockServer.stubCreateIdentifierMapping()

      apiService.createIdentifierMapping(mapping)

      mockServer.verify(
        postRequestedFor(urlPathEqualTo("/mapping/core-person/identifier"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(mapping))),
      )
    }
  }

  @Nested
  inner class MoveIdentifierMappings {
    @Test
    fun `will pass moves to service`() = runTest {
      val moves = listOf(
        MovedOffenderIdentifierMappingDto(oldOffenderId = 12345L, oldSequence = 1, newOffenderId = 98765L, newSequence = 3),
      )
      mockServer.stubMoveIdentifierMappings()

      apiService.moveIdentifierMappings(moves)

      mockServer.verify(
        putRequestedFor(urlPathEqualTo("/mapping/core-person/identifier/move"))
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(moves))),
      )
    }

    @Test
    fun `will throw a non-duplicate error on conflict so the move is retried`() = runTest {
      mockServer.stubMoveIdentifierMappings(HttpStatus.CONFLICT)

      assertThrows<WebClientResponseException.Conflict> {
        apiService.moveIdentifierMappings(
          listOf(MovedOffenderIdentifierMappingDto(oldOffenderId = 12345L, oldSequence = 1, newOffenderId = 98765L, newSequence = 3)),
        )
      }
    }
  }
}
