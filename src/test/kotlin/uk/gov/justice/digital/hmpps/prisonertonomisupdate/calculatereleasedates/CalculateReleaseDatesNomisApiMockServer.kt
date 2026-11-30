package uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder
import org.springframework.http.HttpStatus.OK
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderSentenceCalculationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension.Companion.nomisApi
import java.time.LocalDate
import java.time.LocalDateTime

@Component
class CalculateReleaseDatesNomisApiMockServer(private val jsonMapper: JsonMapper) {

  fun stubGetOffenderSentenceCalculations(
    offenderNo: String = "A1234KT",
    response: List<OffenderSentenceCalculationResponse> = listOf(offenderSentenceCalculationResponse(offenderNo = offenderNo)),
  ) {
    nomisApi.stubFor(
      get(urlPathEqualTo("/prisoners/$offenderNo/sentence-calculations")).willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(OK.value())
          .withBody(jsonMapper.writeValueAsString(response)),
      ),
    )
  }

  fun verify(pattern: RequestPatternBuilder) = nomisApi.verify(pattern)
  fun verify(count: Int, pattern: RequestPatternBuilder) = nomisApi.verify(count, pattern)

  companion object {
    fun offenderSentenceCalculationResponse(
      offenderNo: String = "A1234KT",
      id: Long = 12345,
    ) = OffenderSentenceCalculationResponse(
      id = id,
      bookingId = 98765,
      offenderNo = offenderNo,
      calculationDate = LocalDateTime.parse("2026-01-02T10:15:30"),
      calculationReasonCode = "NEW",
      recordDatetime = LocalDateTime.parse("2026-01-02T10:15:30"),
      createDatetime = LocalDateTime.parse("2026-01-02T10:15:30"),
      createUsername = "JANE_SMITH",
      commentText = "Calculated by CRDS",
      hdcedCalculatedDate = LocalDate.parse("2026-06-01"),
      crdCalculatedDate = LocalDate.parse("2026-09-01"),
      sedCalculatedDate = LocalDate.parse("2027-03-01"),
      ledCalculatedDate = LocalDate.parse("2027-03-01"),
      tusedCalculatedDate = LocalDate.parse("2027-09-01"),
    )
  }
}
