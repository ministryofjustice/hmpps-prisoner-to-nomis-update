package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.github.tomakehurst.wiremock.client.WireMock.anyUrl
import com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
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
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusNomisApiMockServer.Companion.createImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusNomisApiMockServer.Companion.imprisonmentStatusRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.withRequestBodyJsonPath

@SpringAPIServiceTest
@Import(LegalStatusNomisApiService::class, LegalStatusNomisApiMockServer::class)
class LegalStatusNomisApiServiceTest {
  @Autowired
  private lateinit var apiService: LegalStatusNomisApiService

  @Autowired
  private lateinit var mockServer: LegalStatusNomisApiMockServer

  @Nested
  inner class CreateImprisonmentStatus {
    @Test
    fun `will pass oauth2 token to service`() = runTest {
      mockServer.stubCreateImprisonmentStatus(offenderNo = "A1234KT")

      apiService.createImprisonmentStatus("A1234KT", imprisonmentStatusRequest())

      mockServer.verify(postRequestedFor(anyUrl()).withHeader("Authorization", equalTo("Bearer ABCDE")))
    }

    @Test
    fun `will pass offender number and request to service`() = runTest {
      mockServer.stubCreateImprisonmentStatus(offenderNo = "A1234KT")

      apiService.createImprisonmentStatus("A1234KT", imprisonmentStatusRequest(statusCode = "RECEP_REM", prisonId = "LEI", comment = "a comment"))

      mockServer.verify(
        postRequestedFor(urlPathEqualTo("/prisoners/A1234KT/imprisonment-statuses"))
          .withRequestBodyJsonPath("statusCode", "RECEP_REM")
          .withRequestBodyJsonPath("prisonId", "LEI")
          .withRequestBodyJsonPath("active", "true")
          .withRequestBodyJsonPath("comment", "a comment")
          .withRequestBodyJsonPath("effectiveDateTime", "2026-01-02T10:00:00"),
      )
    }

    @Test
    fun `will return booking id and sequence of created imprisonment status`() = runTest {
      mockServer.stubCreateImprisonmentStatus(offenderNo = "A1234KT", response = createImprisonmentStatusResponse(bookingId = 1234, sequence = 3))

      val response = apiService.createImprisonmentStatus("A1234KT", imprisonmentStatusRequest())

      assertThat(response.bookingId).isEqualTo(1234)
      assertThat(response.sequence).isEqualTo(3)
    }

    @Test
    fun `will throw exception on error`() = runTest {
      mockServer.stubCreateImprisonmentStatus(offenderNo = "A1234KT", status = HttpStatus.BAD_REQUEST)

      assertThrows<WebClientResponseException.BadRequest> {
        apiService.createImprisonmentStatus("A1234KT", imprisonmentStatusRequest())
      }
    }
  }

  @Nested
  inner class UpdateImprisonmentStatus {
    @Test
    fun `will pass oauth2 token to service`() = runTest {
      mockServer.stubUpdateImprisonmentStatus(bookingId = 1234, sequence = 2)

      apiService.updateImprisonmentStatus(1234, 2, imprisonmentStatusRequest())

      mockServer.verify(putRequestedFor(anyUrl()).withHeader("Authorization", equalTo("Bearer ABCDE")))
    }

    @Test
    fun `will pass booking id, sequence and request to service`() = runTest {
      mockServer.stubUpdateImprisonmentStatus(bookingId = 1234, sequence = 2)

      apiService.updateImprisonmentStatus(1234, 2, imprisonmentStatusRequest(statusCode = "TRL", active = false))

      mockServer.verify(
        putRequestedFor(urlPathEqualTo("/prisoners/booking-id/1234/imprisonment-statuses/2"))
          .withRequestBodyJsonPath("statusCode", "TRL")
          .withRequestBodyJsonPath("active", "false"),
      )
    }

    @Test
    fun `will throw exception on error`() = runTest {
      mockServer.stubUpdateImprisonmentStatus(bookingId = 1234, sequence = 2, status = HttpStatus.NOT_FOUND)

      assertThrows<WebClientResponseException.NotFound> {
        apiService.updateImprisonmentStatus(1234, 2, imprisonmentStatusRequest())
      }
    }
  }

  @Nested
  inner class DeleteImprisonmentStatus {
    @Test
    fun `will pass oauth2 token to service`() = runTest {
      mockServer.stubDeleteImprisonmentStatus(bookingId = 1234, sequence = 2)

      apiService.deleteImprisonmentStatus(1234, 2)

      mockServer.verify(deleteRequestedFor(anyUrl()).withHeader("Authorization", equalTo("Bearer ABCDE")))
    }

    @Test
    fun `will pass booking id and sequence to service`() = runTest {
      mockServer.stubDeleteImprisonmentStatus(bookingId = 1234, sequence = 2)

      apiService.deleteImprisonmentStatus(1234, 2)

      mockServer.verify(deleteRequestedFor(urlPathEqualTo("/prisoners/booking-id/1234/imprisonment-statuses/2")))
    }

    @Test
    fun `will throw exception on error`() = runTest {
      mockServer.stubDeleteImprisonmentStatus(bookingId = 1234, sequence = 2, status = HttpStatus.INTERNAL_SERVER_ERROR)

      assertThrows<WebClientResponseException.InternalServerError> {
        apiService.deleteImprisonmentStatus(1234, 2)
      }
    }
  }
}
