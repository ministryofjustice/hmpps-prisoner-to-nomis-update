package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.put
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpsertReleaseDetails
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpsertReleaseDetailsResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension.Companion.nomisApi
import uk.gov.justice.hmpps.kotlin.common.ErrorResponse
import java.time.LocalDate

@Component
class ReleaseScheduleNomisApiMockServer(private val jsonMapper: JsonMapper) {

  fun stubUpsertReleaseDetails(
    offenderNo: String = "A1234BC",
    response: UpsertReleaseDetailsResponse = UpsertReleaseDetailsResponse(bookingId = 12345L),
    status: HttpStatus = HttpStatus.OK,
    error: ErrorResponse = ErrorResponse(status = status.value()),
  ) {
    nomisApi.stubFor(
      put(urlPathEqualTo("/movements/$offenderNo/release")).willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(status.value())
          .withBody(jsonMapper.writeValueAsString(if (status == HttpStatus.OK) response else error)),
      ),
    )
  }

  fun verify(pattern: RequestPatternBuilder) = nomisApi.verify(pattern)
  fun verify(count: Int, pattern: RequestPatternBuilder) = nomisApi.verify(count, pattern)

  companion object {
    fun upsertReleaseDetails(bookingId: Long? = null) = UpsertReleaseDetails(
      bookingId = bookingId,
      releaseDate = LocalDate.parse("2027-01-15"),
      movementReasonCode = "CR",
      comment = "Some release comment",
      verified = true,
      eventStatus = "SCH",
      username = "DPS_USER",
    )
  }
}
