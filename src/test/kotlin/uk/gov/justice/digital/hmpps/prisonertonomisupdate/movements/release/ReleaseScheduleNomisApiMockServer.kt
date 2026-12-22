package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.put
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.BookingReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.NomisAudit
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ReleaseDetailsHistoryResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ReleaseDetailsResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpsertReleaseDetails
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpsertReleaseDetailsResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension.Companion.nomisApi
import uk.gov.justice.hmpps.kotlin.common.ErrorResponse
import java.time.LocalDate
import java.time.LocalDateTime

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

  fun stubGetOffenderRelease(
    offenderNo: String = "A1234BC",
    response: OffenderReleaseResponse = offenderReleaseResponse(offenderNo = offenderNo),
    status: HttpStatus = HttpStatus.OK,
    error: ErrorResponse = ErrorResponse(status = status.value()),
  ) {
    nomisApi.stubFor(
      get(urlPathEqualTo("/movements/$offenderNo/release")).willReturn(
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
    fun offenderReleaseResponse(
      offenderNo: String = "A1234BC",
      bookings: List<BookingReleaseResponse> = listOf(bookingReleaseResponse()),
    ) = OffenderReleaseResponse(offenderNo = offenderNo, bookings = bookings)

    fun bookingReleaseResponse(
      bookingId: Long = 12345L,
      releaseDetails: ReleaseDetailsResponse? = releaseDetailsResponse(bookingId),
      history: List<ReleaseDetailsHistoryResponse> = listOf(historyResponse(1, bookingId)),
      latestBooking: Boolean = true,
      bookingBeginDate: LocalDateTime = createdAt(bookingId).minusHours(12),
    ) = BookingReleaseResponse(
      bookingId = bookingId,
      activeBooking = true,
      latestBooking = latestBooking,
      bookingBeginDate = bookingBeginDate,
      releaseDetails = releaseDetails,
      history = history,
    )

    fun historyResponse(sequence: Int, bookingId: Long = 12345L) = ReleaseDetailsHistoryResponse(sequence = sequence, details = releaseDetailsResponse(bookingId, createdAt(bookingId).minusMinutes(100L - sequence)))

    fun releaseDetailsResponse(bookingId: Long = 12345L, createdAt: LocalDateTime = createdAt(bookingId)) = ReleaseDetailsResponse(
      bookingId = bookingId,
      statusCode = "SCH",
      verified = true,
      releaseDate = LocalDate.parse("2027-01-15"),
      reasonCode = "CR",
      comments = "Some release comment",
      audit = NomisAudit(createDatetime = createdAt, createUsername = "A_USER"),
    )

    // Later bookings are created later, and history is created before its booking's current release
    private fun createdAt(bookingId: Long) = LocalDateTime.parse("2026-01-01T10:00:00").plusDays(bookingId)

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
