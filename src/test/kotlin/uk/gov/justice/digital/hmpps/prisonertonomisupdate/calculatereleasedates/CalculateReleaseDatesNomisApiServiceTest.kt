package uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates

import com.github.tomakehurst.wiremock.client.WireMock.anyUrl
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR
import org.springframework.http.HttpStatus.NOT_FOUND
import org.springframework.web.reactive.function.client.WebClientResponseException
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesNomisApiMockServer.Companion.offenderSentenceCalculationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService
import java.time.LocalDate

@SpringAPIServiceTest
@Import(CalculateReleaseDatesNomisApiService::class, CalculateReleaseDatesNomisApiMockServer::class, RetryApiService::class)
class CalculateReleaseDatesNomisApiServiceTest {
  @Autowired
  private lateinit var apiService: CalculateReleaseDatesNomisApiService

  @Autowired
  private lateinit var mockServer: CalculateReleaseDatesNomisApiMockServer

  @Nested
  inner class GetOffenderSentenceCalculations {
    @Test
    fun `will pass oauth2 token to service`() = runTest {
      mockServer.stubGetOffenderSentenceCalculations(offenderNo = "A1234KT")

      apiService.getOffenderSentenceCalculations("A1234KT")

      mockServer.verify(
        getRequestedFor(anyUrl()).withHeader("Authorization", equalTo("Bearer ABCDE")),
      )
    }

    @Test
    fun `will call the endpoint with the offender number`() = runTest {
      mockServer.stubGetOffenderSentenceCalculations(offenderNo = "A1234KT")

      apiService.getOffenderSentenceCalculations("A1234KT")

      mockServer.verify(
        getRequestedFor(urlPathEqualTo("/prisoners/A1234KT/sentence-calculations")),
      )
    }

    @Test
    fun `will return sentence calculations`() = runTest {
      mockServer.stubGetOffenderSentenceCalculations(
        offenderNo = "A1234KT",
        response = listOf(
          offenderSentenceCalculationResponse(offenderNo = "A1234KT", id = 1),
          offenderSentenceCalculationResponse(offenderNo = "A1234KT", id = 2),
        ),
      )

      val calculations = apiService.getOffenderSentenceCalculations("A1234KT")!!

      assertThat(calculations).hasSize(2)
      assertThat(calculations.map { it.id }).containsExactly(1, 2)
      assertThat(calculations[0].offenderNo).isEqualTo("A1234KT")
      assertThat(calculations[0].crdCalculatedDate).isEqualTo(LocalDate.parse("2026-09-01"))
    }

    @Test
    fun `will return null when offender not found`() = runTest {
      mockServer.stubGetOffenderSentenceCalculations(status = NOT_FOUND)

      assertThat(apiService.getOffenderSentenceCalculations("A1234KT")).isNull()
    }

    @Test
    fun `will throw error when API returns an error`() = runTest {
      mockServer.stubGetOffenderSentenceCalculations(status = INTERNAL_SERVER_ERROR)

      assertThrows<WebClientResponseException.InternalServerError> {
        apiService.getOffenderSentenceCalculations("A1234KT")
      }
    }
  }
}
