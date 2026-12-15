package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import org.junit.jupiter.api.extension.AfterAllCallback
import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext
import org.springframework.test.context.junit.jupiter.SpringExtension
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusDpsApiExtension.Companion.imprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusDpsApiExtension.Companion.jsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.model.ImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.model.ImprisonmentStatusesResponse
import java.time.LocalDateTime
import java.util.UUID

class LegalStatusDpsApiExtension :
  BeforeAllCallback,
  AfterAllCallback,
  BeforeEachCallback {
  companion object {
    @JvmField
    val legalStatusDpsApi = LegalStatusDpsApiMockServer()
    lateinit var jsonMapper: JsonMapper

    fun imprisonmentStatusResponse(
      id: UUID = UUID.fromString("c88a6c48-97e2-4c04-93b5-98619966447b"),
      prisonNumber: String = "A1234KT",
      prisonId: String = "MDI",
      status: String = "SENT",
      source: ImprisonmentStatusResponse.Source = ImprisonmentStatusResponse.Source.DPS,
      comment: String? = null,
      createdAt: LocalDateTime = LocalDateTime.parse("2026-01-02T10:15:30"),
    ) = ImprisonmentStatusResponse(
      id = id,
      prisonNumber = prisonNumber,
      prisonId = prisonId,
      status = status,
      source = source,
      comment = comment,
      createdBy = "JANE_SMITH",
      createdAt = createdAt,
      updatedBy = "JANE_SMITH",
      updatedAt = LocalDateTime.parse("2026-01-02T10:15:30"),
    )
  }

  override fun beforeAll(context: ExtensionContext) {
    legalStatusDpsApi.start()
    jsonMapper = (SpringExtension.getApplicationContext(context).getBean("jacksonJsonMapper") as JsonMapper)
  }

  override fun beforeEach(context: ExtensionContext) {
    legalStatusDpsApi.resetAll()
  }

  override fun afterAll(context: ExtensionContext) {
    legalStatusDpsApi.stop()
  }
}

class LegalStatusDpsApiMockServer : WireMockServer(WIREMOCK_PORT) {
  companion object {
    private const val WIREMOCK_PORT = 8114
  }

  fun stubHealthPing(status: Int) {
    stubFor(
      get("/health/ping").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withBody(if (status == 200) "pong" else "some error")
          .withStatus(status),
      ),
    )
  }

  fun stubGetImprisonmentStatus(
    imprisonmentStatusId: UUID,
    response: ImprisonmentStatusResponse = imprisonmentStatusResponse(id = imprisonmentStatusId),
  ) {
    stubFor(
      get("/sync/imprisonment-status/$imprisonmentStatusId").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withBody(jsonMapper.writeValueAsString(response))
          .withStatus(200),
      ),
    )
  }

  fun stubGetImprisonmentStatus(imprisonmentStatusId: UUID, status: Int) {
    stubFor(
      get("/sync/imprisonment-status/$imprisonmentStatusId").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withBody("""{"status":$status,"userMessage":"error"}""")
          .withStatus(status),
      ),
    )
  }

  fun stubGetImprisonmentStatuses(
    prisonNumber: String,
    response: List<ImprisonmentStatusResponse> = listOf(imprisonmentStatusResponse(prisonNumber = prisonNumber)),
  ) {
    stubFor(
      get("/sync/migration/$prisonNumber").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withBody(jsonMapper.writeValueAsString(ImprisonmentStatusesResponse(imprisonmentStatuses = response)))
          .withStatus(200),
      ),
    )
  }

  fun stubGetLatestImprisonmentStatus(
    prisonNumber: String,
    response: ImprisonmentStatusResponse = imprisonmentStatusResponse(prisonNumber = prisonNumber),
  ) {
    stubFor(
      get("/sync/migration/$prisonNumber/latest").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withBody(jsonMapper.writeValueAsString(response))
          .withStatus(200),
      ),
    )
  }

  fun stubGetLatestImprisonmentStatus(prisonNumber: String, status: Int) {
    stubFor(
      get("/sync/migration/$prisonNumber/latest").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withBody("""{"status":$status,"userMessage":"error"}""")
          .withStatus(status),
      ),
    )
  }
}
