package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.delete
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.ok
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.put
import com.github.tomakehurst.wiremock.client.WireMock.status
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CodeDescription
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CreateImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ImprisonmentStatusRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension.Companion.nomisApi
import java.time.LocalDateTime

@Component
class LegalStatusNomisApiMockServer(private val jsonMapper: JsonMapper) {
  companion object {
    fun imprisonmentStatusRequest(
      statusCode: String = "SENT",
      effectiveDateTime: LocalDateTime = LocalDateTime.parse("2026-01-02T10:00:00"),
      prisonId: String = "MDI",
      active: Boolean = true,
      comment: String? = null,
    ) = ImprisonmentStatusRequest(
      statusCode = statusCode,
      effectiveDateTime = effectiveDateTime,
      prisonId = prisonId,
      active = active,
      comment = comment,
    )

    fun createImprisonmentStatusResponse(bookingId: Long = 1234, sequence: Long = 1) = CreateImprisonmentStatusResponse(
      bookingId = bookingId,
      sequence = sequence,
    )

    fun imprisonmentStatusResponse(
      offenderNo: String = "A1234KT",
      bookingId: Long = 1234,
      sequence: Long = 1,
      statusCode: String = "SENT",
      statusDescription: String = "Adult Imprisonment Without Option",
      effectiveDateTime: LocalDateTime = LocalDateTime.parse("2026-01-02T10:00:00"),
      prisonId: String = "MDI",
      active: Boolean = true,
      comment: String? = null,
      createdAt: LocalDateTime = LocalDateTime.parse("2026-01-02T10:00:00"),
      bookingBeginDate: LocalDateTime = LocalDateTime.parse("2026-01-01T09:00:00"),
      bookingEndDate: LocalDateTime? = null,
    ) = ImprisonmentStatusResponse(
      bookingId = bookingId,
      bookingSequence = 1,
      bookingBeginDate = bookingBeginDate,
      bookingEndDate = bookingEndDate,
      sequence = sequence,
      offenderNo = offenderNo,
      prisonId = prisonId,
      status = CodeDescription(code = statusCode, description = statusDescription),
      effectiveDateTime = effectiveDateTime,
      active = active,
      comment = comment,
      createdBy = "T.SMITH",
      createdAt = createdAt,
    )
  }

  fun stubCreateImprisonmentStatus(
    offenderNo: String = "A1234KT",
    response: CreateImprisonmentStatusResponse = createImprisonmentStatusResponse(),
  ) {
    nomisApi.stubFor(
      post(urlPathEqualTo("/prisoners/$offenderNo/imprisonment-statuses")).willReturn(
        aResponse()
          .withStatus(HttpStatus.CREATED.value())
          .withHeader("Content-Type", "application/json")
          .withBody(jsonMapper.writeValueAsString(response)),
      ),
    )
  }

  fun stubCreateImprisonmentStatus(offenderNo: String, status: HttpStatus) {
    nomisApi.stubFor(
      post(urlPathEqualTo("/prisoners/$offenderNo/imprisonment-statuses")).willReturn(status(status.value())),
    )
  }

  fun stubGetLatestImprisonmentStatus(
    offenderNo: String = "A1234KT",
    response: ImprisonmentStatusResponse = imprisonmentStatusResponse(offenderNo = offenderNo),
  ) {
    nomisApi.stubFor(
      get(urlPathEqualTo("/prisoners/$offenderNo/imprisonment-statuses/latest")).willReturn(
        aResponse()
          .withStatus(HttpStatus.OK.value())
          .withHeader("Content-Type", "application/json")
          .withBody(jsonMapper.writeValueAsString(response)),
      ),
    )
  }

  fun stubGetLatestImprisonmentStatus(offenderNo: String, status: HttpStatus) {
    nomisApi.stubFor(
      get(urlPathEqualTo("/prisoners/$offenderNo/imprisonment-statuses/latest")).willReturn(status(status.value())),
    )
  }

  fun stubGetImprisonmentStatuses(
    offenderNo: String = "A1234KT",
    response: List<ImprisonmentStatusResponse> = listOf(imprisonmentStatusResponse(offenderNo = offenderNo)),
  ) {
    nomisApi.stubFor(
      get(urlPathEqualTo("/prisoners/$offenderNo/imprisonment-statuses")).willReturn(
        aResponse()
          .withStatus(HttpStatus.OK.value())
          .withHeader("Content-Type", "application/json")
          .withBody(jsonMapper.writeValueAsString(response)),
      ),
    )
  }

  fun stubGetImprisonmentStatuses(offenderNo: String, status: HttpStatus) {
    nomisApi.stubFor(
      get(urlPathEqualTo("/prisoners/$offenderNo/imprisonment-statuses")).willReturn(status(status.value())),
    )
  }

  fun stubUpdateImprisonmentStatus(bookingId: Long = 1234, sequence: Long = 1) {
    nomisApi.stubFor(
      put(urlPathEqualTo("/prisoners/booking-id/$bookingId/imprisonment-statuses/$sequence")).willReturn(ok()),
    )
  }

  fun stubUpdateImprisonmentStatus(bookingId: Long, sequence: Long, status: HttpStatus) {
    nomisApi.stubFor(
      put(urlPathEqualTo("/prisoners/booking-id/$bookingId/imprisonment-statuses/$sequence")).willReturn(status(status.value())),
    )
  }

  fun stubDeleteImprisonmentStatus(bookingId: Long = 1234, sequence: Long = 1) {
    nomisApi.stubFor(
      delete(urlPathEqualTo("/prisoners/booking-id/$bookingId/imprisonment-statuses/$sequence")).willReturn(status(HttpStatus.NO_CONTENT.value())),
    )
  }

  fun stubDeleteImprisonmentStatus(bookingId: Long, sequence: Long, status: HttpStatus) {
    nomisApi.stubFor(
      delete(urlPathEqualTo("/prisoners/booking-id/$bookingId/imprisonment-statuses/$sequence")).willReturn(status(status.value())),
    )
  }

  fun verify(pattern: RequestPatternBuilder) = nomisApi.verify(pattern)
  fun verify(count: Int, pattern: RequestPatternBuilder) = nomisApi.verify(count, pattern)
}
