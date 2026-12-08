package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.identifier

import com.github.tomakehurst.wiremock.client.WireMock.absent
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import software.amazon.awssdk.services.sns.model.MessageAttributeValue
import software.amazon.awssdk.services.sns.model.PublishRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonCprApiExtension.Companion.corePersonCprApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonNomisApiMockServer
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonIdentifierResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.prisonerIdentifier
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.SqsIntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.withRequestBodyJsonPath

class CorePersonIdentifierToNomisIntTest(
  @Autowired private val nomisApi: CorePersonNomisApiMockServer,
  @Autowired private val mappingApi: CorePersonIdentifierMappingApiMockServer,
) : SqsIntegrationTestBase() {

  @Nested
  @DisplayName("core-person-record.prison.identifiers.created")
  inner class IdentifiersCreated {
    private val prisonNumber = "A1234BC"
    private val cprIdentifierId1 = "11111111-2222-3333-4444-555555555555"
    private val cprIdentifierId2 = "22222222-3333-4444-5555-666666666666"
    private val otherCprIdentifierId = "33333333-4444-5555-6666-777777777777"
    private val nomisOffenderId = 98765L

    @Nested
    @DisplayName("when NOMIS is the origin of an identifier create")
    inner class WhenNomisCreated {
      @BeforeEach
      fun setUp() {
        publishIdentifiersCreatedDomainEvent(prisonNumber, listOf(cprIdentifierId1), source = "nomis")
        waitForAnyProcessingToComplete("core-person-identifier-create-ignored")
      }

      @Test
      fun `will send telemetry event showing the ignore`() {
        verify(telemetryClient).trackEvent(
          eq("core-person-identifier-create-ignored"),
          check {
            assertThat(it).containsEntry("prisonNumber", prisonNumber)
            assertThat(it).containsEntry("cprIdentifierIds", cprIdentifierId1)
          },
          isNull(),
        )
      }

      @Test
      fun `will not create the identifier in NOMIS`() {
        nomisApi.verify(0, postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/identifiers")))
      }
    }

    @Nested
    @DisplayName("when CPR is the origin of an identifier create")
    inner class WhenCprCreated {
      @Nested
      @DisplayName("when all mappings already exist")
      inner class MappingsExist {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetIdentifierMapping(cprIdentifierId1)
          mappingApi.stubGetIdentifierMapping(cprIdentifierId2)

          publishIdentifiersCreatedDomainEvent(prisonNumber, listOf(cprIdentifierId1, cprIdentifierId2))
          waitForAnyProcessingToComplete("core-person-identifier-create-duplicate")
        }

        @Test
        fun `will not create the identifiers in NOMIS`() {
          nomisApi.verify(0, postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/identifiers")))
        }

        @Test
        fun `will send duplicate telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-create-duplicate"),
            check {
              assertThat(it).containsEntry("prisonNumber", prisonNumber)
              assertThat(it).containsEntry("cprIdentifierIds", "$cprIdentifierId1, $cprIdentifierId2")
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when multiple identifiers are created")
      inner class HappyPath {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetIdentifierMapping(cprIdentifierId1, mapping = null)
          mappingApi.stubGetIdentifierMapping(cprIdentifierId2, mapping = null)
          corePersonCprApi.stubGetPrisonerIdentifiers(
            prisonNumber,
            listOf(
              prisonerIdentifier(prisonNumber, cprIdentifierId1),
              prisonerIdentifier(prisonNumber, cprIdentifierId2).copy(
                type = PrisonIdentifierResponse.Type.PORT_REF,
                value = "PORT123",
                comment = null,
                verified = null,
              ),
              prisonerIdentifier(prisonNumber, otherCprIdentifierId),
            ),
          )
          nomisApi.stubCreateOffenderIdentifiers(prisonNumber, offenderId = nomisOffenderId, sequences = listOf(4L, 5L))
          mappingApi.stubCreateIdentifierMapping()

          publishIdentifiersCreatedDomainEvent(prisonNumber, listOf(cprIdentifierId1, cprIdentifierId2))
          await untilAsserted { verify(telemetryClient, times(2)).trackEvent(eq("core-person-identifier-create-success"), any(), isNull()) }
        }

        @Test
        fun `will call CPR once to get all the identifiers`() {
          corePersonCprApi.verify(1, getRequestedFor(urlPathEqualTo("/person/prison/$prisonNumber/identifiers")))
        }

        @Test
        fun `will only create the identifiers in the event in NOMIS`() {
          nomisApi.verify(
            postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/identifiers"))
              .withRequestBodyJsonPath("\$.identifiers.length()", 2),
          )
        }

        @Test
        fun `will create all identifiers in NOMIS in a single call`() {
          nomisApi.verify(
            1,
            postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/identifiers"))
              .withRequestBodyJsonPath("\$.identifiers.length()", 2)
              .withRequestBodyJsonPath("identifiers[0].type", "PNC")
              .withRequestBodyJsonPath("identifiers[0].identifier", "2000/1234567A")
              .withRequestBodyJsonPath("identifiers[0].issuedAuthority", "Met Police")
              .withRequestBodyJsonPath("identifiers[0].verified", true)
              .withRequestBodyJsonPath("identifiers[1].type", "PORT REF")
              .withRequestBodyJsonPath("identifiers[1].identifier", "PORT123")
              .withRequestBodyJsonPath("identifiers[1].verified", false),
          )
        }

        @Test
        fun `will create a mapping for each identifier`() {
          mappingApi.verify(
            postRequestedFor(urlPathEqualTo("/mapping/core-person/identifier"))
              .withRequestBodyJsonPath("cprId", cprIdentifierId1)
              .withRequestBodyJsonPath("nomisOffenderId", nomisOffenderId)
              .withRequestBodyJsonPath("nomisIdentifierSequence", 4)
              .withRequestBodyJsonPath("nomisPrisonNumber", prisonNumber)
              .withRequestBodyJsonPath("mappingType", "CPR_CREATED"),
          )
          mappingApi.verify(
            postRequestedFor(urlPathEqualTo("/mapping/core-person/identifier"))
              .withRequestBodyJsonPath("cprId", cprIdentifierId2)
              .withRequestBodyJsonPath("nomisOffenderId", nomisOffenderId)
              .withRequestBodyJsonPath("nomisIdentifierSequence", 5)
              .withRequestBodyJsonPath("nomisPrisonNumber", prisonNumber)
              .withRequestBodyJsonPath("mappingType", "CPR_CREATED"),
          )
        }

        @Test
        fun `will send success telemetry for each identifier`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-create-success"),
            check {
              assertThat(it).containsEntry("prisonNumber", prisonNumber)
              assertThat(it).containsEntry("cprIdentifierId", cprIdentifierId1)
              assertThat(it).containsEntry("nomisOffenderId", nomisOffenderId.toString())
              assertThat(it).containsEntry("nomisIdentifierSequence", "4")
            },
            isNull(),
          )
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-create-success"),
            check {
              assertThat(it).containsEntry("cprIdentifierId", cprIdentifierId2)
              assertThat(it).containsEntry("nomisIdentifierSequence", "5")
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when some identifiers are already mapped")
      inner class PartiallyMapped {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetIdentifierMapping(cprIdentifierId1)
          mappingApi.stubGetIdentifierMapping(cprIdentifierId2, mapping = null)
          corePersonCprApi.stubGetPrisonerIdentifiers(
            prisonNumber,
            listOf(prisonerIdentifier(prisonNumber, cprIdentifierId1), prisonerIdentifier(prisonNumber, cprIdentifierId2)),
          )
          nomisApi.stubCreateOffenderIdentifiers(prisonNumber, offenderId = nomisOffenderId, sequences = listOf(5L))
          mappingApi.stubCreateIdentifierMapping()

          publishIdentifiersCreatedDomainEvent(prisonNumber, listOf(cprIdentifierId1, cprIdentifierId2))
          waitForAnyProcessingToComplete("core-person-identifier-create-success")
        }

        @Test
        fun `will retrieve the identifiers from CPR once`() {
          corePersonCprApi.verify(1, getRequestedFor(urlPathEqualTo("/person/prison/$prisonNumber/identifiers")))
        }

        @Test
        fun `will only create the unmapped identifier in NOMIS`() {
          nomisApi.verify(
            postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/identifiers"))
              .withRequestBodyJsonPath("\$.identifiers.length()", 1),
          )
        }

        @Test
        fun `will only create a mapping for the unmapped identifier`() {
          mappingApi.verify(1, postRequestedFor(urlPathEqualTo("/mapping/core-person/identifier")))
          mappingApi.verify(
            postRequestedFor(urlPathEqualTo("/mapping/core-person/identifier"))
              .withRequestBodyJsonPath("cprId", cprIdentifierId2)
              .withRequestBodyJsonPath("nomisIdentifierSequence", 5),
          )
        }
      }

      @Nested
      @DisplayName("when NOMIS fails to create the identifiers")
      inner class NomisFailure {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetIdentifierMapping(cprIdentifierId1, mapping = null)
          corePersonCprApi.stubGetPrisonerIdentifiers(prisonNumber, listOf(prisonerIdentifier(prisonNumber, cprIdentifierId1)))
          nomisApi.stubCreateOffenderIdentifiers(prisonNumber, status = HttpStatus.INTERNAL_SERVER_ERROR)

          publishIdentifiersCreatedDomainEvent(prisonNumber, listOf(cprIdentifierId1))
          waitForAnyProcessingToComplete("core-person-identifier-create-failed")
        }

        @Test
        fun `will send failure telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-create-failed"),
            check {
              assertThat(it).containsEntry("prisonNumber", prisonNumber)
              assertThat(it).containsEntry("cprIdentifierIds", cprIdentifierId1)
              assertThat(it).containsKey("reason")
            },
            isNull(),
          )
        }

        @Test
        fun `will not create any mappings`() {
          mappingApi.verify(0, postRequestedFor(urlPathEqualTo("/mapping/core-person/identifier")))
        }
      }

      @Nested
      @DisplayName("when mapping service fails once")
      inner class MappingFailure {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetIdentifierMapping(cprIdentifierId1, mapping = null)
          corePersonCprApi.stubGetPrisonerIdentifiers(prisonNumber, listOf(prisonerIdentifier(prisonNumber, cprIdentifierId1)))
          nomisApi.stubCreateOffenderIdentifiers(prisonNumber, offenderId = nomisOffenderId, sequences = listOf(4L))
          mappingApi.stubCreateIdentifierMappingFollowedBySuccess()

          publishIdentifiersCreatedDomainEvent(prisonNumber, listOf(cprIdentifierId1))
          waitForAnyProcessingToComplete("core-person-identifier-create-success")
        }

        @Test
        fun `will send telemetry for initial failure`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-mapping-create-failed"),
            check {
              assertThat(it).containsEntry("cprIdentifierId", cprIdentifierId1)
            },
            isNull(),
          )
        }

        @Test
        fun `will create the identifier in NOMIS once`() {
          nomisApi.verify(1, postRequestedFor(urlPathEqualTo("/core-person/$prisonNumber/identifiers")))
        }

        @Test
        fun `will try to create the mapping twice`() {
          mappingApi.verify(2, postRequestedFor(urlPathEqualTo("/mapping/core-person/identifier")))
        }

        @Test
        fun `will eventually send success telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-create-success"),
            check {
              assertThat(it).containsEntry("cprIdentifierId", cprIdentifierId1)
              assertThat(it).containsEntry("nomisOffenderId", nomisOffenderId.toString())
              assertThat(it).containsEntry("nomisIdentifierSequence", "4")
            },
            isNull(),
          )
        }
      }
    }
  }

  @Nested
  @DisplayName("core-person-record.prison.identifier.updated")
  inner class IdentifierUpdated {
    private val prisonNumber = "A1234BC"
    private val cprIdentifierId = "11111111-2222-3333-4444-555555555555"
    private val nomisOffenderId = 98765L
    private val nomisSequence = 3L

    @Nested
    @DisplayName("when NOMIS is the origin of an identifier update")
    inner class WhenNomisUpdated {
      @BeforeEach
      fun setUp() {
        publishIdentifierUpdatedDomainEvent(prisonNumber, cprIdentifierId, source = "nomis")
        waitForAnyProcessingToComplete("core-person-identifier-update-ignored")
      }

      @Test
      fun `will send telemetry event showing the ignore`() {
        verify(telemetryClient).trackEvent(
          eq("core-person-identifier-update-ignored"),
          check {
            assertThat(it).containsEntry("prisonNumber", prisonNumber)
            assertThat(it).containsEntry("cprIdentifierId", cprIdentifierId)
          },
          isNull(),
        )
      }

      @Test
      fun `will not update the identifier in NOMIS`() {
        nomisApi.verify(0, putRequestedFor(urlPathEqualTo("/core-person/$nomisOffenderId/identifier/$nomisSequence")))
      }
    }

    @Nested
    @DisplayName("when CPR is the origin of an identifier update")
    inner class WhenCprUpdated {
      @Nested
      @DisplayName("when the identifier is mapped")
      inner class HappyPath {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetIdentifierMapping(
            cprIdentifierId,
            identifierMapping(cprIdentifierId).copy(nomisOffenderId = nomisOffenderId, nomisIdentifierSequence = nomisSequence.toInt()),
          )
          corePersonCprApi.stubGetPrisonerIdentifier(prisonNumber, cprIdentifierId)
          nomisApi.stubUpdateOffenderIdentifier(nomisOffenderId, nomisSequence)

          publishIdentifierUpdatedDomainEvent(prisonNumber, cprIdentifierId)
          waitForAnyProcessingToComplete("core-person-identifier-update-success")
        }

        @Test
        fun `will get the identifier from CPR`() {
          corePersonCprApi.verify(
            getRequestedFor(urlPathEqualTo("/person/prison/$prisonNumber/aliases/identifiers/$cprIdentifierId")),
          )
        }

        @Test
        fun `will update the identifier in NOMIS using the mapped offender and sequence`() {
          nomisApi.verify(
            putRequestedFor(urlPathEqualTo("/core-person/$nomisOffenderId/identifier/$nomisSequence"))
              .withRequestBodyJsonPath("identifier", "2000/1234567A")
              .withRequestBodyJsonPath("issuedAuthority", "Met Police")
              .withRequestBodyJsonPath("verified", true),
          )
        }

        @Test
        fun `will send success telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-update-success"),
            check {
              assertThat(it).containsEntry("prisonNumber", prisonNumber)
              assertThat(it).containsEntry("cprIdentifierId", cprIdentifierId)
              assertThat(it).containsEntry("nomisOffenderId", nomisOffenderId.toString())
              assertThat(it).containsEntry("nomisIdentifierSequence", nomisSequence.toString())
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when verified and comment are not set in CPR")
      inner class NullableFields {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetIdentifierMapping(
            cprIdentifierId,
            identifierMapping(cprIdentifierId).copy(nomisOffenderId = nomisOffenderId, nomisIdentifierSequence = nomisSequence.toInt()),
          )
          corePersonCprApi.stubGetPrisonerIdentifier(
            prisonNumber,
            cprIdentifierId,
            prisonerIdentifier(prisonNumber, cprIdentifierId).copy(comment = null, verified = null),
          )
          nomisApi.stubUpdateOffenderIdentifier(nomisOffenderId, nomisSequence)

          publishIdentifierUpdatedDomainEvent(prisonNumber, cprIdentifierId)
          waitForAnyProcessingToComplete("core-person-identifier-update-success")
        }

        @Test
        fun `will not send verified or issued authority to NOMIS`() {
          nomisApi.verify(
            putRequestedFor(urlPathEqualTo("/core-person/$nomisOffenderId/identifier/$nomisSequence"))
              .withRequestBody(matchingJsonPath("$.verified", absent()))
              .withRequestBody(matchingJsonPath("$.issuedAuthority", absent())),
          )
        }
      }

      @Nested
      @DisplayName("when the identifier is not mapped")
      inner class MappingMissing {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetIdentifierMapping(cprIdentifierId, mapping = null)

          publishIdentifierUpdatedDomainEvent(prisonNumber, cprIdentifierId)
          waitForAnyProcessingToComplete("core-person-identifier-update-failed")
        }

        @Test
        fun `will not update NOMIS`() {
          nomisApi.verify(0, putRequestedFor(urlPathMatching("/core-person/.*/identifier/.*")))
        }

        @Test
        fun `will send failure telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-update-failed"),
            check {
              assertThat(it).containsEntry("cprIdentifierId", cprIdentifierId)
              assertThat(it).containsKey("reason")
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when NOMIS rejects the update as a duplicate")
      inner class NomisConflict {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetIdentifierMapping(
            cprIdentifierId,
            identifierMapping(cprIdentifierId).copy(nomisOffenderId = nomisOffenderId, nomisIdentifierSequence = nomisSequence.toInt()),
          )
          corePersonCprApi.stubGetPrisonerIdentifier(prisonNumber, cprIdentifierId)
          nomisApi.stubUpdateOffenderIdentifier(nomisOffenderId, nomisSequence, status = HttpStatus.CONFLICT)

          publishIdentifierUpdatedDomainEvent(prisonNumber, cprIdentifierId)
          waitForAnyProcessingToComplete("core-person-identifier-update-failed")
        }

        @Test
        fun `will send failure telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("core-person-identifier-update-failed"),
            check {
              assertThat(it).containsEntry("cprIdentifierId", cprIdentifierId)
              assertThat(it).containsEntry("nomisOffenderId", nomisOffenderId.toString())
              assertThat(it["reason"]).contains("409")
            },
            isNull(),
          )
        }
      }
    }
  }

  private fun publishIdentifierUpdatedDomainEvent(prisonNumber: String, cprIdentifierId: String, source: String = "core-person-record") {
    val eventType = "core-person-record.prison.identifier.updated"
    val payload = """
      {
        "eventType": "$eventType",
        "additionalInformation": { "cprIdentifierId": "$cprIdentifierId", "cprAliasId": "4f2b1d8a-9f3c-4a1f-8b2d-112233445566" },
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

  private fun publishIdentifiersCreatedDomainEvent(prisonNumber: String, cprIdentifierIds: List<String>, source: String = "core-person-record") {
    val eventType = "core-person-record.prison.identifiers.created"
    val identifiers = cprIdentifierIds.joinToString { """{ "cprIdentifierId": "$it", "cprAliasId": "4f2b1d8a-9f3c-4a1f-8b2d-112233445566" }""" }
    val payload = """
      {
        "eventType": "$eventType",
        "additionalInformation": { "identifiers": [$identifiers] },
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
