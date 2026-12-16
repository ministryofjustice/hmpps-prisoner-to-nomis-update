package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.equalToJson
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath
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
import org.springframework.http.HttpStatus.CONFLICT
import org.springframework.http.HttpStatus.NOT_FOUND
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.DuplicateMappingException
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.DuplicateErrorContentObject
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.DuplicateMappingErrorResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsBookingMappingDto
import java.util.UUID

@SpringAPIServiceTest
@Import(ReleaseScheduleMappingApiService::class, ReleaseScheduleMappingApiMockServer::class)
class ReleaseScheduleMappingApiServiceTest {
  @Autowired
  private lateinit var apiService: ReleaseScheduleMappingApiService

  @Autowired
  private lateinit var mappingApi: ReleaseScheduleMappingApiMockServer

  @Nested
  inner class GetReleaseDetailsMapping {
    private val dpsReleaseId = UUID.randomUUID()

    @Test
    fun `should call get endpoint`() = runTest {
      mappingApi.stubGetReleaseDetailsMapping(dpsId = dpsReleaseId)

      apiService.getReleaseDetailsMapping(dpsReleaseId)

      mappingApi.verify(
        getRequestedFor(urlPathEqualTo("/mapping/release-schedule/dps-id/$dpsReleaseId")),
      )
    }

    @Test
    fun `should return mapping`() = runTest {
      mappingApi.stubGetReleaseDetailsMapping(dpsId = dpsReleaseId)

      with(apiService.getReleaseDetailsMapping(dpsReleaseId)!!) {
        assertThat(nomisBookingId).isEqualTo(12345L)
        assertThat(dpsId).isEqualTo(dpsReleaseId)
      }
    }

    @Test
    fun `should return null if not found`() = runTest {
      mappingApi.stubGetReleaseDetailsMapping(dpsId = dpsReleaseId, status = NOT_FOUND)

      assertThat(apiService.getReleaseDetailsMapping(dpsReleaseId)).isNull()
    }
  }

  @Nested
  inner class GetMappings {
    @Test
    fun `should pass booking ids to service`() = runTest {
      mappingApi.stubGetReleaseDetailsMappings()

      apiService.getMappings(listOf(12345L, 12346L))

      mappingApi.verify(
        postRequestedFor(urlPathEqualTo("/mapping/release-schedule/nomis-booking-ids/get-list"))
          .withRequestBody(equalToJson("[12345, 12346]")),
      )
    }

    @Test
    fun `should parse response`() = runTest {
      val mappings = listOf(ReleaseDetailsBookingMappingDto(bookingId = 12345L, dpsId = UUID.randomUUID()))
      mappingApi.stubGetReleaseDetailsMappings(response = mappings)

      assertThat(apiService.getMappings(listOf(12345L))).isEqualTo(mappings)
    }
  }

  @Nested
  inner class UpsertReleaseDetailsMapping {

    @Test
    fun `should pass data to service`() = runTest {
      val dpsId = UUID.randomUUID()
      mappingApi.stubUpsertReleaseDetailsMapping()

      apiService.upsertReleaseDetailsMapping(releaseDetailsMapping(dpsId = dpsId))

      mappingApi.verify(
        putRequestedFor(urlPathEqualTo("/mapping/release-schedule"))
          .withRequestBody(matchingJsonPath("nomisBookingId", equalTo("12345")))
          .withRequestBody(matchingJsonPath("dpsId", equalTo(dpsId.toString())))
          .withRequestBody(matchingJsonPath("mappingType", equalTo("DPS_CREATED"))),
      )
    }

    @Test
    fun `should throw duplicate mapping exception for 409 conflict`() = runTest {
      val dpsId = UUID.randomUUID()
      mappingApi.stubUpsertReleaseDetailsMapping(
        status = CONFLICT,
        error = DuplicateMappingErrorResponse(
          moreInfo = DuplicateErrorContentObject(
            existing = releaseDetailsMapping(nomisBookingId = 1L, dpsId = dpsId),
            duplicate = releaseDetailsMapping(nomisBookingId = 2L, dpsId = dpsId),
          ),
          errorCode = 1409,
          status = DuplicateMappingErrorResponse.Status._409_CONFLICT,
          userMessage = "Duplicate mapping",
        ),
      )

      assertThrows<DuplicateMappingException> {
        apiService.upsertReleaseDetailsMapping(releaseDetailsMapping(dpsId = dpsId))
      }.error.apply {
        assertThat(moreInfo.existing!!["nomisBookingId"]).isEqualTo(1)
        assertThat(moreInfo.duplicate["nomisBookingId"]).isEqualTo(2)
      }
    }
  }
}
