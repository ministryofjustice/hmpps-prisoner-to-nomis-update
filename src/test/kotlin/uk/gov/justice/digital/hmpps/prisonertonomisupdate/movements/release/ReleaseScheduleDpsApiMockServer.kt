package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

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
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleDpsApiExtension.Companion.jsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.ReconciliationRelease
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.ReconciliationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.SyncRelease
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.releaseschedule.model.SyncReleaseResponse
import uk.gov.justice.hmpps.kotlin.common.ErrorResponse
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

class ReleaseScheduleDpsApiExtension :
  BeforeAllCallback,
  AfterAllCallback,
  BeforeEachCallback {
  companion object {
    @JvmField
    val releaseScheduleDpsApiServer = ReleaseScheduleDpsApiMockServer()
    lateinit var jsonMapper: JsonMapper
  }

  override fun beforeAll(context: ExtensionContext) {
    releaseScheduleDpsApiServer.start()
    jsonMapper = (SpringExtension.getApplicationContext(context).getBean("jacksonJsonMapper") as JsonMapper)
  }

  override fun beforeEach(context: ExtensionContext) {
    releaseScheduleDpsApiServer.resetAll()
  }

  override fun afterAll(context: ExtensionContext) {
    releaseScheduleDpsApiServer.stop()
  }
}

class ReleaseScheduleDpsApiMockServer : WireMockServer(WIREMOCK_PORT) {
  companion object {
    private const val WIREMOCK_PORT = 8115

    // Releases are given oldest first, so the last one is the current release
    fun reconciliationResponse(vararg releases: SyncRelease = arrayOf(syncRelease(sequence = 1), syncRelease(id = DEFAULT_DPS_ID))) = ReconciliationResponse(
      releases = releases.mapIndexed { i, release -> ReconciliationRelease(release, anchorDateTime = LocalDateTime.parse("2026-12-01T10:00:00").plusMinutes(i.toLong())) },
    )

    fun syncRelease(
      bookingId: Long? = 12345L,
      sequence: Int? = 0,
      id: UUID = UUID.randomUUID(),
    ) = syncReleaseResponse(id = id, bookingId = bookingId).release.copy(legacySequenceNumber = sequence)

    fun syncReleaseResponse(
      id: UUID = UUID.randomUUID(),
      bookingId: Long? = 12345L,
      releaseDate: LocalDate? = LocalDate.parse("2027-01-15"),
      reasonCode: String? = "CR",
      verified: Boolean = true,
      comments: String? = "Some release comment",
      statusCode: String? = "SCH",
      username: String = "DPS_USER",
    ) = SyncReleaseResponse(
      occurredAt = LocalDateTime.now(),
      username = username,
      release = SyncRelease(
        legacyBookingId = bookingId,
        dpsId = id,
        releaseDate = releaseDate,
        reasonCode = reasonCode,
        statusCode = statusCode,
        verified = verified,
        comments = comments,
      ),
    )
  }

  fun stubGetRelease(
    id: UUID,
    response: SyncReleaseResponse = syncReleaseResponse(id = id),
    status: HttpStatus = HttpStatus.OK,
    error: ErrorResponse = ErrorResponse(status = status.value()),
  ) {
    stubFor(
      get("/sync/releases/$id")
        .willReturn(
          aResponse()
            .withStatus(status.value())
            .withHeader("Content-Type", "application/json")
            .withBody(jsonMapper.writeValueAsString(if (status == HttpStatus.OK) response else error)),
        ),
    )
  }

  fun stubReconciliation(
    personIdentifier: String = "A1234BC",
    response: ReconciliationResponse = reconciliationResponse(),
    status: HttpStatus = HttpStatus.OK,
    error: ErrorResponse = ErrorResponse(status = status.value()),
  ) {
    stubFor(
      get("/reconciliation/releases/$personIdentifier")
        .willReturn(
          aResponse()
            .withStatus(status.value())
            .withHeader("Content-Type", "application/json")
            .withBody(jsonMapper.writeValueAsString(if (status == HttpStatus.OK) response else error)),
        ),
    )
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
}
