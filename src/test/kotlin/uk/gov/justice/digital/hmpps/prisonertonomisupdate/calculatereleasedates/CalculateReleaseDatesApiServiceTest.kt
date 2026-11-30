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
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.web.reactive.function.client.WebClientResponseException
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesDpsApiExtension.Companion.calculateReleaseDatesDpsApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesDpsApiExtension.Companion.legacySentenceCalculationDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService
import java.time.LocalDate

@ExtendWith(CalculateReleaseDatesDpsApiExtension::class)
@SpringAPIServiceTest
@Import(CalculateReleaseDatesApiService::class, CalculateReleaseDatesConfiguration::class, RetryApiService::class)
class CalculateReleaseDatesApiServiceTest {
  @Autowired
  private lateinit var apiService: CalculateReleaseDatesApiService

  @Nested
  inner class GetLegacySentenceCalculations {
    @Test
    fun `will pass oauth2 token to endpoint`() = runTest {
      calculateReleaseDatesDpsApi.stubGetLegacySentenceCalculations("A1234KT")

      apiService.getLegacySentenceCalculations("A1234KT")

      calculateReleaseDatesDpsApi.verify(
        getRequestedFor(anyUrl())
          .withHeader("Authorization", equalTo("Bearer ABCDE")),
      )
    }

    @Test
    fun `will call the endpoint`() = runTest {
      calculateReleaseDatesDpsApi.stubGetLegacySentenceCalculations("A1234KT")

      apiService.getLegacySentenceCalculations("A1234KT")

      calculateReleaseDatesDpsApi.verify(
        getRequestedFor(urlPathEqualTo("/legacy-sentence-calculation/A1234KT")),
      )
    }

    @Test
    fun `will return calculations from the endpoint`() = runTest {
      calculateReleaseDatesDpsApi.stubGetLegacySentenceCalculations(
        "A1234KT",
        response = listOf(
          legacySentenceCalculationDto(prisonerId = "A1234KT", nomisCalculationId = 1),
          legacySentenceCalculationDto(prisonerId = "A1234KT", nomisCalculationId = 2),
        ),
      )

      val calculations = apiService.getLegacySentenceCalculations("A1234KT")

      assertThat(calculations).hasSize(2)
      assertThat(calculations.map { it.nomisCalculationId }).containsExactly(1, 2)
      assertThat(calculations[0].prisonerId).isEqualTo("A1234KT")
      assertThat(calculations[0].crdCalculatedDate).isEqualTo(LocalDate.parse("2026-09-01"))
    }

    @Test
    fun `will return empty list when there are no calculations`() = runTest {
      calculateReleaseDatesDpsApi.stubGetLegacySentenceCalculations("A1234KT", response = emptyList())

      assertThat(apiService.getLegacySentenceCalculations("A1234KT")).isEmpty()
    }

    @Test
    fun `will throw error when API returns an error`() = runTest {
      calculateReleaseDatesDpsApi.stubGetLegacySentenceCalculations("A1234KT", errorHttpStatus = HttpStatus.INTERNAL_SERVER_ERROR)

      assertThrows<WebClientResponseException.InternalServerError> {
        apiService.getLegacySentenceCalculations("A1234KT")
      }
    }
  }
}
