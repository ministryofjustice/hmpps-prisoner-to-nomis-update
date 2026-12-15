package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.alias

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder
import com.github.tomakehurst.wiremock.stubbing.Scenario
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ErrorResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.OffenderAliasMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.MappingExtension.Companion.mappingServer

@Component
class CorePersonAliasMappingApiMockServer(private val jsonMapper: JsonMapper) {
  fun stubGetAliasMapping(cprAliasId: String, mapping: OffenderAliasMappingDto? = aliasMapping(cprAliasId)) {
    mappingServer.stubFor(
      get(urlPathEqualTo("/mapping/core-person/alias/cpr-id/$cprAliasId"))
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

  fun stubCreateAliasMapping() {
    mappingServer.stubFor(
      post(urlEqualTo("/mapping/core-person/alias"))
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(HttpStatus.CREATED.value()),
        ),
    )
  }

  fun stubCreateAliasMappingFollowedBySuccess(status: HttpStatus = HttpStatus.INTERNAL_SERVER_ERROR) {
    mappingServer.stubFor(
      post(urlEqualTo("/mapping/core-person/alias"))
        .inScenario("Retry Mapping Core Person Alias Scenario")
        .whenScenarioStateIs(Scenario.STARTED)
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(status.value())
            .withBody(jsonMapper.writeValueAsString(ErrorResponse(status = status.value()))),
        ).willSetStateTo("Cause Mapping Core Person Alias Success"),
    )
    mappingServer.stubFor(
      post(urlEqualTo("/mapping/core-person/alias"))
        .inScenario("Retry Mapping Core Person Alias Scenario")
        .whenScenarioStateIs("Cause Mapping Core Person Alias Success")
        .willReturn(
          aResponse()
            .withHeader("Content-Type", "application/json")
            .withStatus(HttpStatus.CREATED.value()),
        ),
    )
  }

  fun verify(pattern: RequestPatternBuilder) = mappingServer.verify(pattern)
  fun verify(count: Int, pattern: RequestPatternBuilder) = mappingServer.verify(count, pattern)
}

fun aliasMapping(cprAliasId: String) = OffenderAliasMappingDto(
  cprId = cprAliasId,
  nomisOffenderId = 12345L,
  nomisPrisonNumber = "A1234AA",
  mappingType = OffenderAliasMappingDto.MappingType.CPR_CREATED,
)
