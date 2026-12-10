package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.github.tomakehurst.wiremock.client.WireMock.anyUrl
import com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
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
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusNomisApiMockServer.Companion.imprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.withRequestBodyJsonPath
import java.time.LocalDateTime

@SpringAPIServiceTest
@Import(LegalStatusNomisApiService::class, LegalStatusNomisApiMockServer::class, RetryApiService::class)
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
  inner class GetLatestImprisonmentStatus {
    @Test
    fun `will pass oauth2 token to service`() = runTest {
      mockServer.stubGetLatestImprisonmentStatus(offenderNo = "A1234KT")

      apiService.getLatestImprisonmentStatus("A1234KT")

      mockServer.verify(getRequestedFor(anyUrl()).withHeader("Authorization", equalTo("Bearer ABCDE")))
    }

    @Test
    fun `will pass offender no to service`() = runTest {
      mockServer.stubGetLatestImprisonmentStatus(offenderNo = "A1234KT")

      apiService.getLatestImprisonmentStatus("A1234KT")

      mockServer.verify(getRequestedFor(urlPathEqualTo("/prisoners/A1234KT/imprisonment-statuses/latest")))
    }

    @Test
    fun `will return latest imprisonment status`() = runTest {
      mockServer.stubGetLatestImprisonmentStatus(
        offenderNo = "A1234KT",
        response = imprisonmentStatusResponse(
          offenderNo = "A1234KT",
          bookingId = 1234,
          sequence = 3,
          statusCode = "RECEP_REM",
          prisonId = "LEI",
          comment = "a comment",
        ),
      )

      val imprisonmentStatus = apiService.getLatestImprisonmentStatus("A1234KT")!!

      assertThat(imprisonmentStatus.offenderNo).isEqualTo("A1234KT")
      assertThat(imprisonmentStatus.bookingId).isEqualTo(1234)
      assertThat(imprisonmentStatus.sequence).isEqualTo(3)
      assertThat(imprisonmentStatus.status.code).isEqualTo("RECEP_REM")
      assertThat(imprisonmentStatus.prisonId).isEqualTo("LEI")
      assertThat(imprisonmentStatus.comment).isEqualTo("a comment")
      assertThat(imprisonmentStatus.effectiveDateTime).isEqualTo(LocalDateTime.parse("2026-01-02T10:00:00"))
      assertThat(imprisonmentStatus.active).isTrue()
    }

    @Test
    fun `will return null when no latest status found`() = runTest {
      mockServer.stubGetLatestImprisonmentStatus(offenderNo = "A1234KT", status = HttpStatus.NOT_FOUND)

      assertThat(apiService.getLatestImprisonmentStatus("A1234KT")).isNull()
    }

    @Test
    fun `will throw exception on error`() = runTest {
      mockServer.stubGetLatestImprisonmentStatus(offenderNo = "A1234KT", status = HttpStatus.INTERNAL_SERVER_ERROR)

      assertThrows<WebClientResponseException.InternalServerError> {
        apiService.getLatestImprisonmentStatus("A1234KT")
      }
    }
  }

  @Nested
  inner class GetImprisonmentStatuses {
    @Test
    fun `will pass oauth2 token to service`() = runTest {
      mockServer.stubGetImprisonmentStatuses(offenderNo = "A1234KT")

      apiService.getImprisonmentStatuses("A1234KT")

      mockServer.verify(getRequestedFor(anyUrl()).withHeader("Authorization", equalTo("Bearer ABCDE")))
    }

    @Test
    fun `will pass offender no to service`() = runTest {
      mockServer.stubGetImprisonmentStatuses(offenderNo = "A1234KT")

      apiService.getImprisonmentStatuses("A1234KT")

      mockServer.verify(getRequestedFor(urlPathEqualTo("/prisoners/A1234KT/imprisonment-statuses")))
    }

    @Test
    fun `will return all imprisonment statuses`() = runTest {
      mockServer.stubGetImprisonmentStatuses(
        offenderNo = "A1234KT",
        response = listOf(
          imprisonmentStatusResponse(offenderNo = "A1234KT", sequence = 1, statusCode = "RECEP_REM"),
          imprisonmentStatusResponse(offenderNo = "A1234KT", sequence = 2, statusCode = "SENT"),
        ),
      )

      val imprisonmentStatuses = apiService.getImprisonmentStatuses("A1234KT")

      assertThat(imprisonmentStatuses.map { it.status.code }).containsExactly("RECEP_REM", "SENT")
    }

    @Test
    fun `will throw exception on error`() = runTest {
      mockServer.stubGetImprisonmentStatuses(offenderNo = "A1234KT", status = HttpStatus.INTERNAL_SERVER_ERROR)

      assertThrows<WebClientResponseException.InternalServerError> {
        apiService.getImprisonmentStatuses("A1234KT")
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
