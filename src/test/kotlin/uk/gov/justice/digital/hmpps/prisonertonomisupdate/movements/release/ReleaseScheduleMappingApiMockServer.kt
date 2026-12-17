package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.github.tomakehurst.wiremock.client.CountMatchingStrategy
import com.github.tomakehurst.wiremock.client.WireMock
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.put
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsBookingMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.MappingExtension.Companion.mappingServer
import uk.gov.justice.hmpps.kotlin.common.ErrorResponse
import java.util.UUID

val DEFAULT_DPS_ID: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555")

@Component
class ReleaseScheduleMappingApiMockServer(private val jsonMapper: JsonMapper) {

  fun verify(pattern: RequestPatternBuilder) = mappingServer.verify(pattern)
  fun verify(count: Int, pattern: RequestPatternBuilder) = mappingServer.verify(count, pattern)
  fun verify(count: CountMatchingStrategy, pattern: RequestPatternBuilder) = mappingServer.verify(count, pattern)

  fun stubGetReleaseDetailsMapping(
    dpsId: UUID,
    mapping: ReleaseDetailsMappingDto = releaseDetailsMapping(dpsId = dpsId),
    status: HttpStatus = HttpStatus.OK,
    error: ErrorResponse = ErrorResponse(status = status.value()),
  ) {
    mappingServer.stubFor(
      get("/mapping/release-schedule/dps-id/$dpsId").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(status.value())
          .withBody(jsonMapper.writeValueAsString(if (status == HttpStatus.OK) mapping else error)),
      ),
    )
  }

  fun stubGetReleaseDetailsMappings(
    response: List<ReleaseDetailsBookingMappingDto> = listOf(ReleaseDetailsBookingMappingDto(bookingId = 12345L, dpsId = DEFAULT_DPS_ID)),
    status: HttpStatus = HttpStatus.OK,
    error: ErrorResponse = ErrorResponse(status = status.value()),
  ) {
    mappingServer.stubFor(
      post("/mapping/release-schedule/nomis-booking-ids/get-list").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(status.value())
          .withBody(jsonMapper.writeValueAsString(if (status == HttpStatus.OK) response else error)),
      ),
    )
  }

  fun stubUpsertReleaseDetailsMapping(
    status: HttpStatus = HttpStatus.OK,
    error: Any = ErrorResponse(status = status.value()),
  ) {
    mappingServer.stubFor(
      put("/mapping/release-schedule").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(status.value())
          .apply { if (status != HttpStatus.OK) withBody(jsonMapper.writeValueAsString(error)) },
      ),
    )
  }

  fun stubUpsertReleaseDetailsMappingFailureFollowedBySuccess() = mappingServer.stubMappingCreateFailureFollowedBySuccess("/mapping/release-schedule", WireMock::put)
}

fun releaseDetailsMapping(
  nomisBookingId: Long = 12345L,
  dpsId: UUID = UUID.randomUUID(),
  mappingType: ReleaseDetailsMappingDto.MappingType = ReleaseDetailsMappingDto.MappingType.DPS_CREATED,
) = ReleaseDetailsMappingDto(
  nomisBookingId = nomisBookingId,
  dpsId = dpsId,
  mappingType = mappingType,
)
