package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.identifier

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.put
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder
import com.github.tomakehurst.wiremock.stubbing.Scenario
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ErrorResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.OffenderIdentifierMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.MappingExtension.Companion.mappingServer

@Component
class CorePersonIdentifierMappingApiMockServer(private val jsonMapper: JsonMapper) {
  fun stubGetIdentifierMapping(cprIdentifierId: String, mapping: OffenderIdentifierMappingDto? = identifierMapping(cprIdentifierId)) {
    mappingServer.stubFor(
      get(urlPathEqualTo("/mapping/core-person/identifier/cpr-id/$cprIdentifierId"))
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(if (mapping == null) HttpStatus.NOT_FOUND.value() else HttpStatus.OK.value())
            .apply {
              if (mapping != null) withBody(jsonMapper.writeValueAsString(mapping))
            },
        ),
    )
  }

  fun stubCreateIdentifierMapping() {
    mappingServer.stubFor(
      post(urlEqualTo("/mapping/core-person/identifier"))
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(HttpStatus.CREATED.value()),
        ),
    )
  }

  fun stubCreateIdentifierMappingFollowedBySuccess(status: HttpStatus = HttpStatus.INTERNAL_SERVER_ERROR) {
    mappingServer.stubFor(
      post(urlEqualTo("/mapping/core-person/identifier"))
        .inScenario("Retry Mapping Core Person Identifier Scenario")
        .whenScenarioStateIs(Scenario.STARTED)
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(status.value())
            .withBody(jsonMapper.writeValueAsString(ErrorResponse(status = status.value()))),
        ).willSetStateTo("Cause Mapping Core Person Identifier Success"),
    )
    mappingServer.stubFor(
      post(urlEqualTo("/mapping/core-person/identifier"))
        .inScenario("Retry Mapping Core Person Identifier Scenario")
        .whenScenarioStateIs("Cause Mapping Core Person Identifier Success")
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(HttpStatus.CREATED.value()),
        ),
    )
  }

  fun stubMoveIdentifierMappings() {
    mappingServer.stubFor(
      put(urlEqualTo("/mapping/core-person/identifier/move"))
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(HttpStatus.OK.value()),
        ),
    )
  }

  fun stubMoveIdentifierMappings(status: HttpStatus) {
    mappingServer.stubFor(
      put(urlEqualTo("/mapping/core-person/identifier/move"))
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(status.value())
            .withBody(jsonMapper.writeValueAsString(ErrorResponse(status = status.value()))),
        ),
    )
  }

  fun stubMoveIdentifierMappingsFollowedBySuccess(status: HttpStatus = HttpStatus.INTERNAL_SERVER_ERROR) {
    mappingServer.stubFor(
      put(urlEqualTo("/mapping/core-person/identifier/move"))
        .inScenario("Retry Move Core Person Identifier Mappings Scenario")
        .whenScenarioStateIs(Scenario.STARTED)
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(status.value())
            .withBody(jsonMapper.writeValueAsString(ErrorResponse(status = status.value()))),
        ).willSetStateTo("Cause Move Core Person Identifier Mappings Success"),
    )
    mappingServer.stubFor(
      put(urlEqualTo("/mapping/core-person/identifier/move"))
        .inScenario("Retry Move Core Person Identifier Mappings Scenario")
        .whenScenarioStateIs("Cause Move Core Person Identifier Mappings Success")
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(HttpStatus.OK.value()),
        ),
    )
  }

  fun verify(pattern: RequestPatternBuilder) = mappingServer.verify(pattern)
  fun verify(count: Int, pattern: RequestPatternBuilder) = mappingServer.verify(count, pattern)
}

fun identifierMapping(cprIdentifierId: String) = OffenderIdentifierMappingDto(
  cprId = cprIdentifierId,
  nomisOffenderId = 12345L,
  nomisIdentifierSequence = 1,
  nomisPrisonNumber = "A1234AA",
  mappingType = OffenderIdentifierMappingDto.MappingType.CPR_CREATED,
)
