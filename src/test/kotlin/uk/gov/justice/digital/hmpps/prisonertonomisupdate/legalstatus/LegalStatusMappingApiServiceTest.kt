package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.github.tomakehurst.wiremock.client.WireMock.anyUrl
import com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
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
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.DuplicateMappingException
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusMappingApiMockServer.Companion.imprisonmentStatusMapping
import java.util.UUID

@SpringAPIServiceTest
@Import(LegalStatusMappingApiService::class, LegalStatusMappingApiMockServer::class)
class LegalStatusMappingApiServiceTest {
  @Autowired
  private lateinit var apiService: LegalStatusMappingApiService

  @Autowired
  private lateinit var mockServer: LegalStatusMappingApiMockServer

  private val dpsId: UUID = UUID.fromString("c88a6c48-97e2-4c04-93b5-98619966447b")

  @Nested
  inner class Create {
    @Test
    fun `will pass oauth2 token to service`() = runTest {
      mockServer.stubPostMapping()

      apiService.create(imprisonmentStatusMapping())

      mockServer.verify(
        postRequestedFor(anyUrl()).withHeader("Authorization", equalTo("Bearer ABCDE")),
      )
    }

    @Test
    fun `will call the create endpoint with the mapping`() = runTest {
      mockServer.stubPostMapping()

      apiService.create(imprisonmentStatusMapping(dpsId = dpsId, nomisBookingId = 12345, nomisSequenceNumber = 2))

      mockServer.verify(
        postRequestedFor(urlPathEqualTo("/mapping/legal-status"))
          .withRequestBody(matchingJsonPath("dpsId", equalTo(dpsId.toString())))
          .withRequestBody(matchingJsonPath("nomisBookingId", equalTo("12345")))
          .withRequestBody(matchingJsonPath("nomisSequenceNumber", equalTo("2")))
          .withRequestBody(matchingJsonPath("mappingType", equalTo("DPS_CREATED"))),
      )
    }

    @Test
    fun `will throw exception when mapping is a duplicate`() = runTest {
      mockServer.stubPostMappingDuplicate(
        duplicate = imprisonmentStatusMapping(),
        existing = imprisonmentStatusMapping(nomisSequenceNumber = 2),
      )

      assertThrows<DuplicateMappingException> {
        apiService.create(imprisonmentStatusMapping())
      }
    }
  }

  @Nested
  inner class GetMappingByDpsId {
    @Test
    fun `will pass oauth2 token to service`() = runTest {
      mockServer.stubGetByDpsId(dpsId)

      apiService.getMappingByDpsId(dpsId)

      mockServer.verify(
        getRequestedFor(anyUrl()).withHeader("Authorization", equalTo("Bearer ABCDE")),
      )
    }

    @Test
    fun `will return mapping`() = runTest {
      mockServer.stubGetByDpsId(dpsId, imprisonmentStatusMapping(dpsId = dpsId, nomisBookingId = 54321, nomisSequenceNumber = 3))

      val mapping = apiService.getMappingByDpsId(dpsId)

      assertThat(mapping.nomisBookingId).isEqualTo(54321)
      assertThat(mapping.nomisSequenceNumber).isEqualTo(3)
      mockServer.verify(
        getRequestedFor(urlPathEqualTo("/mapping/legal-status/dps-id/$dpsId")),
      )
    }

    @Test
    fun `will throw exception if mapping does not exist`() = runTest {
      mockServer.stubGetByDpsId(HttpStatus.NOT_FOUND)

      assertThrows<WebClientResponseException.NotFound> {
        apiService.getMappingByDpsId(dpsId)
      }
    }
  }

  @Nested
  inner class GetMappingByDpsIdOrNull {
    @Test
    fun `will return mapping when it exists`() = runTest {
      mockServer.stubGetByDpsId(dpsId)

      val mapping = apiService.getMappingByDpsIdOrNull(dpsId)

      assertThat(mapping?.nomisBookingId).isEqualTo(12345)
    }

    @Test
    fun `will return null if mapping does not exist`() = runTest {
      mockServer.stubGetByDpsId(HttpStatus.NOT_FOUND)

      assertThat(apiService.getMappingByDpsIdOrNull(dpsId)).isNull()
    }
  }

  @Nested
  inner class DeleteByDpsId {
    @Test
    fun `will call the delete endpoint`() = runTest {
      mockServer.stubDeleteByDpsId(dpsId)

      apiService.deleteByDpsId(dpsId)

      mockServer.verify(
        deleteRequestedFor(urlPathEqualTo("/mapping/legal-status/dps-id/$dpsId"))
          .withHeader("Authorization", equalTo("Bearer ABCDE")),
      )
    }
  }
}
