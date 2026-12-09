package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.delete
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.okJson
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.status
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder
import com.github.tomakehurst.wiremock.stubbing.Scenario
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.DuplicateErrorContent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.DuplicateErrorResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ErrorResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ImprisonmentStatusMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.MappingExtension.Companion.mappingServer
import java.util.UUID

@Component
class LegalStatusMappingApiMockServer(private val jsonMapper: JsonMapper) {
  companion object {
    fun imprisonmentStatusMapping(
      dpsId: UUID = UUID.fromString("c88a6c48-97e2-4c04-93b5-98619966447b"),
      nomisBookingId: Long = 12345,
      nomisSequenceNumber: Int = 1,
      mappingType: ImprisonmentStatusMappingDto.MappingType = ImprisonmentStatusMappingDto.MappingType.DPS_CREATED,
    ) = ImprisonmentStatusMappingDto(
      dpsId = dpsId,
      nomisBookingId = nomisBookingId,
      nomisSequenceNumber = nomisSequenceNumber,
      mappingType = mappingType,
    )
  }

  fun stubPostMapping() {
    mappingServer.stubFor(
      post("/mapping/legal-status").willReturn(status(201)),
    )
  }

  fun stubPostMapping(status: HttpStatus, error: ErrorResponse = ErrorResponse(status = status.value())) {
    mappingServer.stubFor(
      post("/mapping/legal-status").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(status.value())
          .withBody(jsonMapper.writeValueAsString(error)),
      ),
    )
  }

  fun stubPostMappingDuplicate(duplicate: ImprisonmentStatusMappingDto, existing: ImprisonmentStatusMappingDto) {
    mappingServer.stubFor(
      post("/mapping/legal-status").willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(HttpStatus.CONFLICT.value())
          .withBody(
            jsonMapper.writeValueAsString(
              DuplicateErrorResponse(
                moreInfo = DuplicateErrorContent(
                  duplicate = jsonMapper.convertValue(duplicate, Map::class.java) as Map<String, *>,
                  existing = jsonMapper.convertValue(existing, Map::class.java) as Map<String, *>,
                ),
              ),
            ),
          ),
      ),
    )
  }

  fun stubPostMappingErrorFollowedBySuccess(status: HttpStatus, error: ErrorResponse = ErrorResponse(status = status.value())) {
    mappingServer.stubFor(
      post("/mapping/legal-status")
        .inScenario("Retry Mapping Legal Status Scenario")
        .whenScenarioStateIs(Scenario.STARTED)
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(status.value())
            .withBody(jsonMapper.writeValueAsString(error)),
        ).willSetStateTo("Cause Mapping Legal Status Success"),
    )

    mappingServer.stubFor(
      post("/mapping/legal-status")
        .inScenario("Retry Mapping Legal Status Scenario")
        .whenScenarioStateIs("Cause Mapping Legal Status Success")
        .willReturn(status(201))
        .willSetStateTo(Scenario.STARTED),
    )
  }

  fun stubGetByDpsId(
    dpsId: UUID,
    mapping: ImprisonmentStatusMappingDto = imprisonmentStatusMapping(dpsId = dpsId),
  ) {
    mappingServer.stubFor(
      get(urlEqualTo("/mapping/legal-status/dps-id/$dpsId")).willReturn(
        okJson(jsonMapper.writeValueAsString(mapping)),
      ),
    )
  }

  fun stubGetByDpsId(status: HttpStatus, error: ErrorResponse = ErrorResponse(status = status.value())) {
    mappingServer.stubFor(
      get(urlPathMatching("/mapping/legal-status/dps-id/.*")).willReturn(
        aResponse()
          .withHeader("Content-Type", "application/json")
          .withStatus(status.value())
          .withBody(jsonMapper.writeValueAsString(error)),
      ),
    )
  }

  fun stubDeleteByDpsId(dpsId: UUID) {
    mappingServer.stubFor(
      delete("/mapping/legal-status/dps-id/$dpsId").willReturn(status(204)),
    )
  }

  fun stubDeleteByDpsId(dpsId: UUID, status: HttpStatus) {
    mappingServer.stubFor(
      delete("/mapping/legal-status/dps-id/$dpsId").willReturn(status(status.value())),
    )
  }

  fun verify(pattern: RequestPatternBuilder) = mappingServer.verify(pattern)
  fun verify(count: Int, pattern: RequestPatternBuilder) = mappingServer.verify(count, pattern)
}
