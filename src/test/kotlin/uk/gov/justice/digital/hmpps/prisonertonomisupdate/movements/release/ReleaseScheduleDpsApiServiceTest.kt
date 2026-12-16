package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.github.tomakehurst.wiremock.client.WireMock.anyUrl
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.SpringAPIServiceTest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleDpsApiExtension.Companion.releaseScheduleDpsApiServer
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.RetryApiService
import java.time.LocalDate
import java.util.UUID

@SpringAPIServiceTest
@Import(
  ReleaseScheduleDpsApiService::class,
  ReleaseScheduleConfiguration::class,
  RetryApiService::class,
)
class ReleaseScheduleDpsApiServiceTest {
  @Autowired
  private lateinit var apiService: ReleaseScheduleDpsApiService

  @Nested
  inner class GetReconciliation {
    @Test
    fun `will call reconcile endpoint and return data`() = runTest {
      releaseScheduleDpsApiServer.stubReconciliation("A1234BC")

      assertThat(apiService.getReconciliation("A1234BC").releases).hasSize(1)

      releaseScheduleDpsApiServer.verify(
        getRequestedFor(urlPathEqualTo("/reconciliation/releases/A1234BC")),
      )
    }
  }

  @Nested
  inner class GetRelease {
    private val id = UUID.randomUUID()

    @Test
    fun `will pass oath2 token to service`() = runTest {
      releaseScheduleDpsApiServer.stubGetRelease(id)

      apiService.getRelease(id)

      releaseScheduleDpsApiServer.verify(
        getRequestedFor(anyUrl())
          .withHeader("Authorization", equalTo("Bearer ABCDE")),
      )
    }

    @Test
    fun `will call get endpoint`() = runTest {
      releaseScheduleDpsApiServer.stubGetRelease(id)

      apiService.getRelease(id)

      releaseScheduleDpsApiServer.verify(
        getRequestedFor(urlPathEqualTo("/sync/releases/$id")),
      )
    }

    @Test
    fun `will return data`() = runTest {
      releaseScheduleDpsApiServer.stubGetRelease(id)

      with(apiService.getRelease(id)) {
        assertThat(username).isEqualTo("DPS_USER")
        assertThat(release.dpsId).isEqualTo(id)
        assertThat(release.releaseDate).isEqualTo(LocalDate.parse("2027-01-15"))
        assertThat(release.reasonCode).isEqualTo("CR")
      }
    }
  }
}
