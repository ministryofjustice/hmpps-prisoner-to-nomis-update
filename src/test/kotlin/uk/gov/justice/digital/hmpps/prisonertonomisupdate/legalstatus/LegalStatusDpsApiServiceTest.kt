package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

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
import org.springframework.web.reactive.function.client.WebClientResponseException
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusDpsApiExtension.Companion.imprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusDpsApiExtension.Companion.legalStatusDpsApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.model.ImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService
import java.util.UUID

@SpringAPIServiceTest
@Import(LegalStatusDpsApiService::class, LegalStatusConfiguration::class, RetryApiService::class)
class LegalStatusDpsApiServiceTest {
  @Autowired
  private lateinit var apiService: LegalStatusDpsApiService

  private val imprisonmentStatusId: UUID = UUID.fromString("c88a6c48-97e2-4c04-93b5-98619966447b")

  @Nested
  inner class GetImprisonmentStatus {
    @Test
    fun `will pass oauth2 token to endpoint`() = runTest {
      legalStatusDpsApi.stubGetImprisonmentStatus(imprisonmentStatusId)

      apiService.getImprisonmentStatus(imprisonmentStatusId)

      legalStatusDpsApi.verify(
        getRequestedFor(anyUrl()).withHeader("Authorization", equalTo("Bearer ABCDE")),
      )
    }

    @Test
    fun `will call the endpoint with the imprisonment status id`() = runTest {
      legalStatusDpsApi.stubGetImprisonmentStatus(imprisonmentStatusId)

      apiService.getImprisonmentStatus(imprisonmentStatusId)

      legalStatusDpsApi.verify(
        getRequestedFor(urlPathEqualTo("/sync/imprisonment-status/$imprisonmentStatusId")),
      )
    }

    @Test
    fun `will return the imprisonment status`() = runTest {
      legalStatusDpsApi.stubGetImprisonmentStatus(
        imprisonmentStatusId,
        response = imprisonmentStatusResponse(
          id = imprisonmentStatusId,
          prisonNumber = "A1234KT",
          status = "RECEP_REM",
          source = ImprisonmentStatusResponse.Source.LEGACY,
          comment = "a comment",
        ),
      )

      val imprisonmentStatus = apiService.getImprisonmentStatus(imprisonmentStatusId)

      assertThat(imprisonmentStatus.id).isEqualTo(imprisonmentStatusId)
      assertThat(imprisonmentStatus.prisonNumber).isEqualTo("A1234KT")
      assertThat(imprisonmentStatus.status).isEqualTo("RECEP_REM")
      assertThat(imprisonmentStatus.source).isEqualTo(ImprisonmentStatusResponse.Source.LEGACY)
      assertThat(imprisonmentStatus.comment).isEqualTo("a comment")
    }

    @Test
    fun `will throw exception when not found`() = runTest {
      legalStatusDpsApi.stubGetImprisonmentStatus(imprisonmentStatusId, status = 404)

      assertThrows<WebClientResponseException.NotFound> {
        apiService.getImprisonmentStatus(imprisonmentStatusId)
      }
    }
  }

  @Nested
  inner class GetImprisonmentStatuses {
    @Test
    fun `will pass oauth2 token to endpoint`() = runTest {
      legalStatusDpsApi.stubGetImprisonmentStatuses("A1234KT")

      apiService.getImprisonmentStatuses("A1234KT")

      legalStatusDpsApi.verify(
        getRequestedFor(anyUrl()).withHeader("Authorization", equalTo("Bearer ABCDE")),
      )
    }

    @Test
    fun `will call the endpoint with the prison number`() = runTest {
      legalStatusDpsApi.stubGetImprisonmentStatuses("A1234KT")

      apiService.getImprisonmentStatuses("A1234KT")

      legalStatusDpsApi.verify(
        getRequestedFor(urlPathEqualTo("/sync/migration/A1234KT")),
      )
    }

    @Test
    fun `will return all imprisonment statuses for the prisoner`() = runTest {
      val secondId = UUID.randomUUID()
      legalStatusDpsApi.stubGetImprisonmentStatuses(
        "A1234KT",
        response = listOf(
          imprisonmentStatusResponse(id = imprisonmentStatusId, status = "SENT"),
          imprisonmentStatusResponse(id = secondId, status = "RECEP_REM"),
        ),
      )

      val imprisonmentStatuses = apiService.getImprisonmentStatuses("A1234KT")

      assertThat(imprisonmentStatuses.map { it.id }).containsExactly(imprisonmentStatusId, secondId)
      assertThat(imprisonmentStatuses.map { it.status }).containsExactly("SENT", "RECEP_REM")
    }
  }

  @Nested
  inner class GetLatestImprisonmentStatus {
    @Test
    fun `will pass oauth2 token to endpoint`() = runTest {
      legalStatusDpsApi.stubGetLatestImprisonmentStatus("A1234KT")

      apiService.getLatestImprisonmentStatus("A1234KT")

      legalStatusDpsApi.verify(
        getRequestedFor(anyUrl()).withHeader("Authorization", equalTo("Bearer ABCDE")),
      )
    }

    @Test
    fun `will call the latest endpoint with the prison number`() = runTest {
      legalStatusDpsApi.stubGetLatestImprisonmentStatus("A1234KT")

      apiService.getLatestImprisonmentStatus("A1234KT")

      legalStatusDpsApi.verify(
        getRequestedFor(urlPathEqualTo("/sync/migration/A1234KT/latest")),
      )
    }

    @Test
    fun `will return the latest imprisonment status`() = runTest {
      legalStatusDpsApi.stubGetLatestImprisonmentStatus(
        "A1234KT",
        response = imprisonmentStatusResponse(id = imprisonmentStatusId, status = "RECEP_REM", comment = "a comment"),
      )

      val imprisonmentStatus = apiService.getLatestImprisonmentStatus("A1234KT")!!

      assertThat(imprisonmentStatus.id).isEqualTo(imprisonmentStatusId)
      assertThat(imprisonmentStatus.status).isEqualTo("RECEP_REM")
      assertThat(imprisonmentStatus.comment).isEqualTo("a comment")
    }

    @Test
    fun `will return null when prisoner has no imprisonment statuses`() = runTest {
      legalStatusDpsApi.stubGetLatestImprisonmentStatus("A1234KT", status = 404)

      assertThat(apiService.getLatestImprisonmentStatus("A1234KT")).isNull()
    }

    @Test
    fun `will throw exception for other errors`() = runTest {
      legalStatusDpsApi.stubGetLatestImprisonmentStatus("A1234KT", status = 500)

      assertThrows<WebClientResponseException.InternalServerError> {
        apiService.getLatestImprisonmentStatus("A1234KT")
      }
    }
  }
}
