package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.alias

import com.github.tomakehurst.wiremock.client.WireMock.absent
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import software.amazon.awssdk.services.sns.model.MessageAttributeValue
import software.amazon.awssdk.services.sns.model.PublishRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonCprApiExtension.Companion.corePersonCprApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonNomisApiMockServer
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.cprPrisonAlias
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.identifier.CorePersonIdentifierMappingApiMockServer
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncPrisonAlias
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.SqsIntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.MovedOffenderIdentifier
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.withRequestBodyJsonPath

class CorePersonAliasToNomisIntTest(
  @Autowired private val nomisApi: CorePersonNomisApiMockServer,
  @Autowired private val mappingApi: CorePersonAliasMappingApiMockServer,
  @Autowired private val identifierMappingApi: CorePersonIdentifierMappingApiMockServer,
) : SqsIntegrationTestBase() {

  @Nested
  @DisplayName("core-person-record.prison.alias.created")
  inner class AliasCreated {
    private val prisonNumber = "A1234BC"
    private val cprAliasId = "11111111-2222-3333-4444-555555555555"
    private val nomisOffenderId = 98765L

    @Nested
    @DisplayName("when NOMIS is the origin of an alias create")
    inner class WhenNomisCreated {
      @BeforeEach
      fun setUp() {
        publishAliasCreatedDomainEvent(prisonNumber, cprAliasId, source = "nomis")
        waitForAnyProcessingToComplete("core-person-alias-create-ignored")
      }

      @Test
      fun `will send telemetry event showing the ignore`() {
        verify(telemetryClient).trackEvent(
          eq("core-person-alias-create-ignored"),
          check {
            assertThat(it).containsEntry("prisonNumber", prisonNumber)
            assertThat(it).containsEntry("cprAliasId", cprAliasId)
          },
          isNull(),
        )
      }

      @Test
      fun `will not create the alias in NOMIS`() {
        nomisApi.verify(0, postRequestedFor(urlPathMatching("/core-person/.*/alias")))
      }
    }

    @Nested
    @DisplayName("when CPR is the origin of an alias create")
    inner class WhenCprCreated {
      @Nested
      @DisplayName("when mapping already exists")
      inner class MappingExists {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId)

          publishAliasCreatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-create-duplicate")
        }

        @Test
        fun `will not create the alias in NOMIS`() {
          nomisApi.verify(0, postRequestedFor(urlPathMatching("/core-person/.*/alias")))
        }

        @Test
        fun `will not create a mapping`() {
          mappingApi.verify(0, postRequestedFor(urlPathEqualTo("/mapping/core-person/alias")))
        }
      }

      @Nested
      @DisplayName("when the alias is not yet mapped")
      inner class HappyPath {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, mapping = null)
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId)
          nomisApi.stubCreateAlias(prisonNumber, offenderId = nomisOffenderId)
          mappingApi.stubCreateAliasMapping()

          publishAliasCreatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-create-success")
        }

        @Test
        fun `will get the alias from CPR`() {
          corePersonCprApi.verify(
            getRequestedFor(urlPathEqualTo("/syscon-sync/person/$prisonNumber/alias/$cprAliasId")),
          )
        }

        @Test
        fun `will create the alias in NOMIS`() {
          nomisApi.verify(
            postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/alias"))
              .withRequestBodyJsonPath("firstName", "JOHN")
              .withRequestBodyJsonPath("lastName", "SMITH")
              .withRequestBodyJsonPath("middleName1", "FRED")
              .withRequestBodyJsonPath("middleName2", "JAMES")
              .withRequestBodyJsonPath("dateOfBirth", "1980-01-01")
              .withRequestBodyJsonPath("sexCode", "M")
              .withRequestBodyJsonPath("titleCode", "MR")
              .withRequestBodyJsonPath("suffixCode", "JR")
              .withRequestBodyJsonPath("ethnicityCode", "W1")
              .withRequestBodyJsonPath("nameTypeCode", "CN")
              .withRequestBodyJsonPath("birthPlace", "LEEDS")
              .withRequestBodyJsonPath("birthCountryCode", "GBR")
              .withRequestBodyJsonPath("workingName", true),
          )
        }

        @Test
        fun `will not move any identifier mappings when no identifiers moved`() {
          identifierMappingApi.verify(0, putRequestedFor(urlPathEqualTo("/mapping/core-person/identifier/move")))
        }

        @Test
        fun `will create a mapping for the alias`() {
          mappingApi.verify(
            postRequestedFor(urlPathEqualTo("/mapping/core-person/alias"))
              .withRequestBodyJsonPath("cprId", cprAliasId)
              .withRequestBodyJsonPath("nomisOffenderId", nomisOffenderId)
              .withRequestBodyJsonPath("nomisPrisonNumber", prisonNumber)
              .withRequestBodyJsonPath("mappingType", "CPR_CREATED"),
          )
        }

        @Test
        fun `will send success telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-alias-create-success"),
            check {
              assertThat(it).containsEntry("prisonNumber", prisonNumber)
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
              assertThat(it).containsEntry("nomisOffenderId", nomisOffenderId.toString())
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when the alias is not the working name")
      inner class NotWorkingName {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, mapping = null)
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId, cprPrisonAlias().copy(cprAliasId = cprAliasId, isPrimary = false))
          nomisApi.stubCreateAlias(prisonNumber, offenderId = nomisOffenderId)
          mappingApi.stubCreateAliasMapping()

          publishAliasCreatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-create-success")
        }

        @Test
        fun `will not make the alias the working name in NOMIS`() {
          nomisApi.verify(
            postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/alias"))
              .withRequestBodyJsonPath("workingName", false),
          )
        }
      }

      @Nested
      @DisplayName("when the alias becomes the working name and identifiers are moved")
      inner class WorkingNameChanged {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, mapping = null)
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId)
          nomisApi.stubCreateAlias(prisonNumber, offenderId = nomisOffenderId, movedIdentifiers = movedIdentifiers(newOffenderId = nomisOffenderId))
          identifierMappingApi.stubMoveIdentifierMappings()
          mappingApi.stubCreateAliasMapping()

          publishAliasCreatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-create-success")
        }

        @Test
        fun `will make the alias the working name in NOMIS`() {
          nomisApi.verify(
            postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/alias"))
              .withRequestBodyJsonPath("workingName", true),
          )
        }

        @Test
        fun `will move the identifier mappings`() {
          identifierMappingApi.verify(
            putRequestedFor(urlPathEqualTo("/mapping/core-person/identifier/move"))
              .withRequestBodyJsonPath("$[0].oldOffenderId", previousWorkingNameOffenderId)
              .withRequestBodyJsonPath("$[0].oldSequence", 1)
              .withRequestBodyJsonPath("$[0].newOffenderId", nomisOffenderId)
              .withRequestBodyJsonPath("$[0].newSequence", 1)
              .withRequestBodyJsonPath("$[1].oldSequence", 2)
              .withRequestBodyJsonPath("$[1].newSequence", 2),
          )
        }

        @Test
        fun `will create a mapping for the alias`() {
          mappingApi.verify(postRequestedFor(urlPathEqualTo("/mapping/core-person/alias")))
        }

        @Test
        fun `will send telemetry for the moved identifiers`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-move-success"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
              assertThat(it).containsEntry("nomisOffenderId", nomisOffenderId.toString())
              assertThat(it).containsEntry("movedIdentifierCount", "2")
            },
            isNull(),
          )
        }

        @Test
        fun `will send success telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-alias-create-success"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
              assertThat(it).containsEntry("workingName", "true")
              assertThat(it).containsEntry("movedIdentifierCount", "2")
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when moving the identifier mappings fails once")
      inner class WorkingNameMoveFailure {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, mapping = null)
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId)
          nomisApi.stubCreateAlias(prisonNumber, offenderId = nomisOffenderId, movedIdentifiers = movedIdentifiers(newOffenderId = nomisOffenderId))
          identifierMappingApi.stubMoveIdentifierMappingsFollowedBySuccess()
          mappingApi.stubCreateAliasMapping()

          publishAliasCreatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-identifier-move-success")
        }

        @Test
        fun `will send telemetry for initial failure`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-move-mapping-create-failed"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
            },
            isNull(),
          )
        }

        @Test
        fun `will create the alias in NOMIS once`() {
          nomisApi.verify(1, postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/alias")))
        }

        @Test
        fun `will create the alias mapping once`() {
          mappingApi.verify(1, postRequestedFor(urlPathEqualTo("/mapping/core-person/alias")))
        }

        @Test
        fun `will try to move the identifier mappings twice`() {
          identifierMappingApi.verify(2, putRequestedFor(urlPathEqualTo("/mapping/core-person/identifier/move")))
        }
      }

      @Nested
      @DisplayName("when CPR codes differ from NOMIS codes")
      inner class CodeTranslation {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, mapping = null)
          corePersonCprApi.stubGetPrisonerAlias(
            prisonNumber,
            cprAliasId,
            cprPrisonAlias().copy(
              cprAliasId = cprAliasId,
              titleCode = SyncPrisonAlias.TitleCode.DME,
              sexCode = SyncPrisonAlias.SexCode.N,
              ethnicity = SyncPrisonAlias.Ethnicity.W5,
              suffix = SyncPrisonAlias.Suffix.Senior,
              nameType = SyncPrisonAlias.NameType.ALIAS,
              birthCountry = SyncPrisonAlias.BirthCountry.ROU,
            ),
          )
          nomisApi.stubCreateAlias(prisonNumber, offenderId = nomisOffenderId)
          mappingApi.stubCreateAliasMapping()

          publishAliasCreatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-create-success")
        }

        @Test
        fun `will translate CPR codes to NOMIS codes`() {
          nomisApi.verify(
            postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/alias"))
              .withRequestBodyJsonPath("titleCode", "DAME")
              .withRequestBodyJsonPath("sexCode", "NK")
              .withRequestBodyJsonPath("ethnicityCode", "W10")
              .withRequestBodyJsonPath("suffixCode", "SR")
              .withRequestBodyJsonPath("nameTypeCode", "A")
              .withRequestBodyJsonPath("birthCountryCode", "ROM"),
          )
        }
      }

      @Nested
      @DisplayName("when a mandatory field is missing in CPR")
      inner class MandatoryFieldMissing {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, mapping = null)
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId, cprPrisonAlias().copy(cprAliasId = cprAliasId, sexCode = null))

          publishAliasCreatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-create-failed")
        }

        @Test
        fun `will not create the alias in NOMIS`() {
          nomisApi.verify(0, postRequestedFor(urlPathMatching("/core-person/.*/alias")))
        }

        @Test
        fun `will send failure telemetry`() {
          verify(telemetryClient, atLeastOnce()).trackEvent(
            eq("core-person-alias-create-failed"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
              assertThat(it["reason"]).contains("sexCode")
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when mapping service fails once")
      inner class MappingFailure {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, mapping = null)
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId)
          nomisApi.stubCreateAlias(prisonNumber, offenderId = nomisOffenderId)
          mappingApi.stubCreateAliasMappingFollowedBySuccess()

          publishAliasCreatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-create-success")
        }

        @Test
        fun `will send telemetry for initial failure`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-alias-mapping-create-failed"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
            },
            isNull(),
          )
        }

        @Test
        fun `will create the alias in NOMIS once`() {
          nomisApi.verify(1, postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/alias")))
        }

        @Test
        fun `will try to create the mapping twice`() {
          mappingApi.verify(2, postRequestedFor(urlPathEqualTo("/mapping/core-person/alias")))
        }

        @Test
        fun `will eventually send success telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-alias-create-success"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
              assertThat(it).containsEntry("nomisOffenderId", nomisOffenderId.toString())
            },
            isNull(),
          )
        }
      }
    }
  }

  @Nested
  @DisplayName("core-person-record.prison.alias.updated")
  inner class AliasUpdated {
    private val prisonNumber = "A1234BC"
    private val cprAliasId = "11111111-2222-3333-4444-555555555555"
    private val nomisOffenderId = 98765L

    @Nested
    @DisplayName("when NOMIS is the origin of an alias update")
    inner class WhenNomisUpdated {
      @BeforeEach
      fun setUp() {
        publishAliasUpdatedDomainEvent(prisonNumber, cprAliasId, source = "nomis")
        waitForAnyProcessingToComplete("core-person-alias-update-ignored")
      }

      @Test
      fun `will send telemetry event showing the ignore`() {
        verify(telemetryClient).trackEvent(
          eq("core-person-alias-update-ignored"),
          check {
            assertThat(it).containsEntry("prisonNumber", prisonNumber)
            assertThat(it).containsEntry("cprAliasId", cprAliasId)
          },
          isNull(),
        )
      }

      @Test
      fun `will not update the alias in NOMIS`() {
        nomisApi.verify(0, putRequestedFor(urlPathMatching("/core-person/.*/alias")))
      }
    }

    @Nested
    @DisplayName("when CPR is the origin of an alias update")
    inner class WhenCprUpdated {
      @Nested
      @DisplayName("when the alias is mapped")
      inner class HappyPath {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, aliasMapping(cprAliasId).copy(nomisOffenderId = nomisOffenderId))
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId)
          nomisApi.stubUpdateAlias(nomisOffenderId)

          publishAliasUpdatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-update-success")
        }

        @Test
        fun `will get the alias from CPR`() {
          corePersonCprApi.verify(
            getRequestedFor(urlPathEqualTo("/syscon-sync/person/$prisonNumber/alias/$cprAliasId")),
          )
        }

        @Test
        fun `will update the alias in NOMIS using the mapped offender id`() {
          nomisApi.verify(
            putRequestedFor(urlPathEqualTo("/core-person/$nomisOffenderId/alias"))
              .withRequestBodyJsonPath("firstName", "JOHN")
              .withRequestBodyJsonPath("lastName", "SMITH")
              .withRequestBodyJsonPath("middleName1", "FRED")
              .withRequestBodyJsonPath("middleName2", "JAMES")
              .withRequestBodyJsonPath("dateOfBirth", "1980-01-01")
              .withRequestBodyJsonPath("sexCode", "M")
              .withRequestBodyJsonPath("titleCode", "MR")
              .withRequestBodyJsonPath("suffixCode", "JR")
              .withRequestBodyJsonPath("ethnicityCode", "W1")
              .withRequestBodyJsonPath("nameTypeCode", "CN")
              .withRequestBodyJsonPath("birthPlace", "LEEDS")
              .withRequestBodyJsonPath("birthCountryCode", "GBR")
              .withRequestBodyJsonPath("workingName", true),
          )
        }

        @Test
        fun `will not move any identifier mappings when no identifiers moved`() {
          identifierMappingApi.verify(0, putRequestedFor(urlPathEqualTo("/mapping/core-person/identifier/move")))
        }

        @Test
        fun `will send success telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-alias-update-success"),
            check {
              assertThat(it).containsEntry("prisonNumber", prisonNumber)
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
              assertThat(it).containsEntry("nomisOffenderId", nomisOffenderId.toString())
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when the alias is not the working name")
      inner class NotWorkingName {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, aliasMapping(cprAliasId).copy(nomisOffenderId = nomisOffenderId))
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId, cprPrisonAlias().copy(cprAliasId = cprAliasId, isPrimary = false))
          nomisApi.stubUpdateAlias(nomisOffenderId)

          publishAliasUpdatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-update-success")
        }

        @Test
        fun `will not make the alias the working name in NOMIS`() {
          nomisApi.verify(
            putRequestedFor(urlPathEqualTo("/core-person/$nomisOffenderId/alias"))
              .withRequestBodyJsonPath("workingName", false),
          )
        }
      }

      @Nested
      @DisplayName("when the alias becomes the working name and identifiers are moved")
      inner class WorkingNameChanged {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, aliasMapping(cprAliasId).copy(nomisOffenderId = nomisOffenderId))
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId)
          nomisApi.stubUpdateAlias(nomisOffenderId, movedIdentifiers = movedIdentifiers(newOffenderId = nomisOffenderId, sequenceOffset = 2))
          identifierMappingApi.stubMoveIdentifierMappings()

          publishAliasUpdatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-update-success")
        }

        @Test
        fun `will make the alias the working name in NOMIS`() {
          nomisApi.verify(
            putRequestedFor(urlPathEqualTo("/core-person/$nomisOffenderId/alias"))
              .withRequestBodyJsonPath("workingName", true),
          )
        }

        @Test
        fun `will move the identifier mappings`() {
          identifierMappingApi.verify(
            putRequestedFor(urlPathEqualTo("/mapping/core-person/identifier/move"))
              .withRequestBodyJsonPath("$[0].oldOffenderId", previousWorkingNameOffenderId)
              .withRequestBodyJsonPath("$[0].oldSequence", 1)
              .withRequestBodyJsonPath("$[0].newOffenderId", nomisOffenderId)
              .withRequestBodyJsonPath("$[0].newSequence", 3)
              .withRequestBodyJsonPath("$[1].oldSequence", 2)
              .withRequestBodyJsonPath("$[1].newSequence", 4),
          )
        }

        @Test
        fun `will send telemetry for the moved identifiers`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-move-success"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
              assertThat(it).containsEntry("nomisOffenderId", nomisOffenderId.toString())
              assertThat(it).containsEntry("movedIdentifierCount", "2")
            },
            isNull(),
          )
        }

        @Test
        fun `will send success telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-alias-update-success"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
              assertThat(it).containsEntry("workingName", "true")
              assertThat(it).containsEntry("movedIdentifierCount", "2")
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when moving the identifier mappings fails once")
      inner class WorkingNameMoveFailure {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, aliasMapping(cprAliasId).copy(nomisOffenderId = nomisOffenderId))
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId)
          nomisApi.stubUpdateAlias(nomisOffenderId, movedIdentifiers = movedIdentifiers(newOffenderId = nomisOffenderId))
          identifierMappingApi.stubMoveIdentifierMappingsFollowedBySuccess()

          publishAliasUpdatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-identifier-move-success")
        }

        @Test
        fun `will send telemetry for initial failure`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-move-mapping-create-failed"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
            },
            isNull(),
          )
        }

        @Test
        fun `will update the alias in NOMIS once`() {
          nomisApi.verify(1, putRequestedFor(urlPathEqualTo("/core-person/$nomisOffenderId/alias")))
        }

        @Test
        fun `will still report the update as successful`() {
          verify(telemetryClient).trackEvent(eq("core-person-alias-update-success"), check {}, isNull())
        }

        @Test
        fun `will try to move the identifier mappings twice`() {
          identifierMappingApi.verify(2, putRequestedFor(urlPathEqualTo("/mapping/core-person/identifier/move")))
        }
      }

      @Nested
      @DisplayName("when moving the identifier mappings conflicts once")
      inner class WorkingNameMoveConflict {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, aliasMapping(cprAliasId).copy(nomisOffenderId = nomisOffenderId))
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId)
          nomisApi.stubUpdateAlias(nomisOffenderId, movedIdentifiers = movedIdentifiers(newOffenderId = nomisOffenderId))
          identifierMappingApi.stubMoveIdentifierMappingsFollowedBySuccess(HttpStatus.CONFLICT)

          publishAliasUpdatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-identifier-move-success")
        }

        @Test
        fun `will not treat the conflict as a duplicate`() {
          verify(telemetryClient, never()).trackEvent(eq("to-nomis-synch-core-person-identifier-move-duplicate"), any(), isNull())
        }

        @Test
        fun `will retry moving the identifier mappings`() {
          identifierMappingApi.verify(2, putRequestedFor(urlPathEqualTo("/mapping/core-person/identifier/move")))
        }
      }

      @Nested
      @DisplayName("when CPR codes differ from NOMIS codes")
      inner class CodeTranslation {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, aliasMapping(cprAliasId).copy(nomisOffenderId = nomisOffenderId))
          corePersonCprApi.stubGetPrisonerAlias(
            prisonNumber,
            cprAliasId,
            cprPrisonAlias().copy(
              cprAliasId = cprAliasId,
              titleCode = SyncPrisonAlias.TitleCode.LDY,
              sexCode = SyncPrisonAlias.SexCode.N,
              ethnicity = SyncPrisonAlias.Ethnicity.W5,
              suffix = SyncPrisonAlias.Suffix.Senior,
              nameType = SyncPrisonAlias.NameType.ALIAS,
              birthCountry = SyncPrisonAlias.BirthCountry.IMN,
              middleNames = "  FRED  JAMES  PETER ",
            ),
          )
          nomisApi.stubUpdateAlias(nomisOffenderId)

          publishAliasUpdatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-update-success")
        }

        @Test
        fun `will translate CPR codes to NOMIS codes`() {
          nomisApi.verify(
            putRequestedFor(urlPathEqualTo("/core-person/$nomisOffenderId/alias"))
              .withRequestBodyJsonPath("titleCode", "LADY")
              .withRequestBodyJsonPath("sexCode", "NK")
              .withRequestBodyJsonPath("ethnicityCode", "W10")
              .withRequestBodyJsonPath("suffixCode", "SR")
              .withRequestBodyJsonPath("nameTypeCode", "A")
              .withRequestBodyJsonPath("birthCountryCode", "IOM"),
          )
        }

        @Test
        fun `will split middle names into the first and the rest`() {
          nomisApi.verify(
            putRequestedFor(urlPathEqualTo("/core-person/$nomisOffenderId/alias"))
              .withRequestBodyJsonPath("middleName1", "FRED")
              .withRequestBodyJsonPath("middleName2", "JAMES  PETER"),
          )
        }
      }

      @Nested
      @DisplayName("when optional fields are not set in CPR")
      inner class NullableFields {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, aliasMapping(cprAliasId).copy(nomisOffenderId = nomisOffenderId))
          corePersonCprApi.stubGetPrisonerAlias(
            prisonNumber,
            cprAliasId,
            cprPrisonAlias().copy(
              cprAliasId = cprAliasId,
              titleCode = null,
              middleNames = " ",
              suffix = null,
              ethnicity = null,
              nameType = null,
              birthPlace = null,
              birthCountry = null,
            ),
          )
          nomisApi.stubUpdateAlias(nomisOffenderId)

          publishAliasUpdatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-update-success")
        }

        @Test
        fun `will not send optional fields to NOMIS`() {
          nomisApi.verify(
            putRequestedFor(urlPathEqualTo("/core-person/$nomisOffenderId/alias"))
              .withRequestBody(matchingJsonPath("$.titleCode", absent()))
              .withRequestBody(matchingJsonPath("$.middleName1", absent()))
              .withRequestBody(matchingJsonPath("$.middleName2", absent()))
              .withRequestBody(matchingJsonPath("$.suffixCode", absent()))
              .withRequestBody(matchingJsonPath("$.ethnicityCode", absent()))
              .withRequestBody(matchingJsonPath("$.nameTypeCode", absent()))
              .withRequestBody(matchingJsonPath("$.birthPlace", absent()))
              .withRequestBody(matchingJsonPath("$.birthCountryCode", absent())),
          )
        }
      }

      @Nested
      @DisplayName("when a mandatory field is missing in CPR")
      inner class MandatoryFieldMissing {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, aliasMapping(cprAliasId).copy(nomisOffenderId = nomisOffenderId))
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId, cprPrisonAlias().copy(cprAliasId = cprAliasId, dateOfBirth = null))

          publishAliasUpdatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-update-failed")
        }

        @Test
        fun `will not update NOMIS`() {
          nomisApi.verify(0, putRequestedFor(urlPathMatching("/core-person/.*/alias")))
        }

        @Test
        fun `will send failure telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-alias-update-failed"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
              assertThat(it["reason"]).contains("dateOfBirth")
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when the alias is not mapped")
      inner class MappingMissing {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, mapping = null)

          publishAliasUpdatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-update-failed")
        }

        @Test
        fun `will not update NOMIS`() {
          nomisApi.verify(0, putRequestedFor(urlPathMatching("/core-person/.*/alias")))
        }

        @Test
        fun `will send failure telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-alias-update-failed"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
              assertThat(it).containsKey("reason")
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when NOMIS rejects the update")
      inner class NomisFailure {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetAliasMapping(cprAliasId, aliasMapping(cprAliasId).copy(nomisOffenderId = nomisOffenderId))
          corePersonCprApi.stubGetPrisonerAlias(prisonNumber, cprAliasId)
          nomisApi.stubUpdateAlias(nomisOffenderId, status = HttpStatus.BAD_REQUEST)

          publishAliasUpdatedDomainEvent(prisonNumber, cprAliasId)
          waitForAnyProcessingToComplete("core-person-alias-update-failed")
        }

        @Test
        fun `will send failure telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-alias-update-failed"),
            check {
              assertThat(it).containsEntry("cprAliasId", cprAliasId)
              assertThat(it).containsEntry("nomisOffenderId", nomisOffenderId.toString())
              assertThat(it["reason"]).contains("400")
            },
            isNull(),
          )
        }
      }
    }
  }

  private val previousWorkingNameOffenderId = 55555L

  private fun movedIdentifiers(newOffenderId: Long, sequenceOffset: Long = 0) = listOf(1L, 2L).map {
    MovedOffenderIdentifier(oldOffenderId = previousWorkingNameOffenderId, oldSequence = it, newOffenderId = newOffenderId, newSequence = it + sequenceOffset)
  }

  private fun publishAliasCreatedDomainEvent(prisonNumber: String, cprAliasId: String, source: String = "core-person-record") = publishAliasDomainEvent("core-person-record.prison.alias.created", prisonNumber, cprAliasId, source)

  private fun publishAliasUpdatedDomainEvent(prisonNumber: String, cprAliasId: String, source: String = "core-person-record") = publishAliasDomainEvent("core-person-record.prison.alias.updated", prisonNumber, cprAliasId, source)

  private fun publishAliasDomainEvent(eventType: String, prisonNumber: String, cprAliasId: String, source: String) {
    val payload = """
      {
        "eventType": "$eventType",
        "additionalInformation": { "cprAliasId": "$cprAliasId" },
        "personReference": {
          "identifiers": [{ "type": "prisonNumber", "value": "$prisonNumber" }]
        }
      }
    """.trimIndent()

    awsSnsClient.publish(
      PublishRequest.builder()
        .topicArn(topicArn)
        .message(payload)
        .messageAttributes(
          mapOf(
            "eventType" to MessageAttributeValue.builder().dataType("String").stringValue(eventType).build(),
            "eventSource" to MessageAttributeValue.builder().dataType("String").stringValue(source).build(),
          ),
        )
        .build(),
    ).get()
  }
}
