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
import java.time.LocalDateTime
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
    fun `will return the most recently created imprisonment status`() = runTest {
      val latestId = UUID.randomUUID()
      legalStatusDpsApi.stubGetImprisonmentStatuses(
        "A1234KT",
        response = listOf(
          imprisonmentStatusResponse(id = imprisonmentStatusId, createdAt = LocalDateTime.parse("2026-01-02T10:15:30")),
          imprisonmentStatusResponse(id = latestId, createdAt = LocalDateTime.parse("2026-03-02T10:15:30")),
          imprisonmentStatusResponse(id = UUID.randomUUID(), createdAt = LocalDateTime.parse("2026-02-02T10:15:30")),
        ),
      )

      assertThat(apiService.getLatestImprisonmentStatus("A1234KT").id).isEqualTo(latestId)
    }

    @Test
    fun `will throw not found when prisoner has no imprisonment statuses`() = runTest {
      legalStatusDpsApi.stubGetImprisonmentStatuses("A1234KT", response = emptyList())

      assertThrows<WebClientResponseException.NotFound> {
        apiService.getLatestImprisonmentStatus("A1234KT")
      }
    }
  }
}
