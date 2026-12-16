package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath
import com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus.NOT_FOUND
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleNomisApiMockServer.Companion.upsertReleaseDetails

@SpringAPIServiceTest
@Import(ReleaseScheduleNomisApiService::class, ReleaseScheduleNomisApiMockServer::class)
class ReleaseScheduleNomisApiServiceTest {
  @Autowired
  private lateinit var apiService: ReleaseScheduleNomisApiService

  @Autowired
  private lateinit var nomisApi: ReleaseScheduleNomisApiMockServer

  @Nested
  inner class GetOffenderRelease {
    @Test
    fun `will call get endpoint`() = runTest {
      nomisApi.stubGetOffenderRelease("A1234BC")

      apiService.getOffenderReleaseOrNull("A1234BC")

      nomisApi.verify(getRequestedFor(urlPathEqualTo("/movements/A1234BC/release")))
    }

    @Test
    fun `will return release details`() = runTest {
      nomisApi.stubGetOffenderRelease("A1234BC")

      assertThat(apiService.getOffenderReleaseOrNull("A1234BC")!!.offenderNo).isEqualTo("A1234BC")
    }

    @Test
    fun `will return null if not found`() = runTest {
      nomisApi.stubGetOffenderRelease("A1234BC", status = NOT_FOUND)

      assertThat(apiService.getOffenderReleaseOrNull("A1234BC")).isNull()
    }
  }

  @Nested
  inner class UpsertReleaseDetails {

    @Test
    fun `will call upsert endpoint`() = runTest {
      nomisApi.stubUpsertReleaseDetails()

      apiService.upsertReleaseDetails("A1234BC", upsertReleaseDetails(bookingId = 12345L))

      nomisApi.verify(
        putRequestedFor(urlPathEqualTo("/movements/A1234BC/release"))
          .withRequestBody(matchingJsonPath("bookingId", equalTo("12345")))
          .withRequestBody(matchingJsonPath("movementReasonCode", equalTo("CR"))),
      )
    }

    @Test
    fun `will return booking ID`() = runTest {
      nomisApi.stubUpsertReleaseDetails()

      with(apiService.upsertReleaseDetails("A1234BC", upsertReleaseDetails())) {
        assertThat(bookingId).isEqualTo(12345L)
      }
    }
  }
}
