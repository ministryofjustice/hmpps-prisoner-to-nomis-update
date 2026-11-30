package uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import org.junit.jupiter.api.extension.AfterAllCallback
import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.junit.jupiter.SpringExtension
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesDpsApiExtension.Companion.jsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesDpsApiExtension.Companion.legacySentenceCalculationDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.model.LegacySentenceCalculationDto
import uk.gov.justice.hmpps.kotlin.common.ErrorResponse
import java.time.LocalDate
import java.time.LocalDateTime

class CalculateReleaseDatesDpsApiExtension :
  BeforeAllCallback,
  AfterAllCallback,
  BeforeEachCallback {
  companion object {
    @JvmField
    val calculateReleaseDatesDpsApi = CalculateReleaseDatesDpsApiMockServer()
    lateinit var jsonMapper: JsonMapper

    fun legacySentenceCalculationDto(
      prisonerId: String = "A1234KT",
      nomisCalculationId: Long = 12345,
      bookingId: Long = 98765,
    ) = LegacySentenceCalculationDto(
      nomisCalculationId = nomisCalculationId,
      prisonerId = prisonerId,
      bookingId = bookingId,
      calculationDate = LocalDateTime.parse("2026-01-02T10:15:30"),
      calculationReasonCode = "NEW",
      nomisCreatedAt = LocalDateTime.parse("2026-01-02T10:15:30"),
      nomisCreatedBy = "JANE_SMITH",
      commentText = "Calculated by CRDS",
      hdcedCalculatedDate = LocalDate.parse("2026-06-01"),
      crdCalculatedDate = LocalDate.parse("2026-09-01"),
      sedCalculatedDate = LocalDate.parse("2027-03-01"),
      ledCalculatedDate = LocalDate.parse("2027-03-01"),
      tusedCalculatedDate = LocalDate.parse("2027-09-01"),
    )
  }

  override fun beforeAll(context: ExtensionContext) {
    calculateReleaseDatesDpsApi.start()
    jsonMapper = (SpringExtension.getApplicationContext(context).getBean("jacksonJsonMapper") as JsonMapper)
  }

  override fun beforeEach(context: ExtensionContext) {
    calculateReleaseDatesDpsApi.resetAll()
  }

  override fun afterAll(context: ExtensionContext) {
    calculateReleaseDatesDpsApi.stop()
  }
}

class CalculateReleaseDatesDpsApiMockServer : WireMockServer(WIREMOCK_PORT) {
  companion object {
    private const val WIREMOCK_PORT = 8113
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

  fun stubGetLegacySentenceCalculations(
    prisonerId: String,
    response: List<LegacySentenceCalculationDto> = listOf(legacySentenceCalculationDto(prisonerId = prisonerId)),
  ) {
    stubFor(
      get("/legacy-sentence-calculation/$prisonerId").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withBody(jsonMapper.writeValueAsString(response))
          .withStatus(200),
      ),
    )
  }

  fun stubGetLegacySentenceCalculations(prisonerId: String, errorHttpStatus: HttpStatus) {
    stubFor(
      get("/legacy-sentence-calculation/$prisonerId").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withBody(jsonMapper.writeValueAsString(ErrorResponse(status = errorHttpStatus.value())))
          .withStatus(errorHttpStatus.value()),
      ),
    )
  }
}
