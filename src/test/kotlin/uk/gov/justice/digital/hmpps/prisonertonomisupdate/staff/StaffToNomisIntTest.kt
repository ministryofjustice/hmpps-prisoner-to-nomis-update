package uk.gov.justice.digital.hmpps.prisonertonomisupdate.staff

import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath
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
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import software.amazon.awssdk.services.sns.model.MessageAttributeValue
import software.amazon.awssdk.services.sns.model.PublishRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.SqsIntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.countAllMessagesOnDLQQueue
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.staff.StaffDpsApiExtension.Companion.dpsStaffServer
import java.util.UUID

class StaffToNomisIntTest : SqsIntegrationTestBase() {
  @Autowired
  private lateinit var nomisApi: StaffNomisApiMockServer

  private val staffId = 1234L
  private val dpsStaffId = UUID.fromString("e312a74d-ca98-4fbc-b212-608bc41558e7")
  private val username = "TEST_USER"

  @Nested
  @DisplayName("prison-users.user.created")
  inner class UserCreated {
    @BeforeEach
    fun setUp() {
      publishStaffDomainEvent("prison-users.user.created", username)
      waitForAnyProcessingToComplete("staff-user-created-not-implemented")
    }

    @Test
    fun `will send telemetry showing the event was received`() {
      verify(telemetryClient).trackEvent(
        eq("staff-user-created-not-implemented"),
        check {
          assertThat(it).containsEntry("nomisStaffId", staffId.toString())
          assertThat(it).containsEntry("dpsStaffId", dpsStaffId.toString())
          assertThat(it).containsEntry("username", username)
        },
        isNull(),
      )
    }
  }

  @Nested
  @DisplayName("prison-users.user.name.updated")
  inner class UsernameUpdated {
    @BeforeEach
    fun setUp() {
      publishStaffDomainEvent("prison-users.user.name.updated")
      waitForAnyProcessingToComplete("staff-username-updated-not-implemented")
    }

    @Test
    fun `will send telemetry showing the event was received`() {
      verify(telemetryClient).trackEvent(
        eq("staff-username-updated-not-implemented"),
        check {
          assertThat(it).containsEntry("nomisStaffId", staffId.toString())
          assertThat(it).containsEntry("dpsStaffId", dpsStaffId.toString())
          assertThat(it).doesNotContainKey("username")
        },
        isNull(),
      )
    }
  }

  @Nested
  @DisplayName("prison-users.user.email.updated")
  inner class EmailUpdated {
    @Nested
    inner class HappyPath {
      @BeforeEach
      fun setUp() {
        dpsStaffServer.stubGetStaff(nomisStaffId = staffId)
        nomisApi.stubUpdateEmail(staffId)
        publishStaffDomainEvent("prison-users.user.email.updated")
        waitForAnyProcessingToComplete("staff-email-updated-success")
      }

      @Test
      fun `will retrieve the staff details from DPS`() {
        dpsStaffServer.verify(getRequestedFor(urlPathEqualTo("/reconciliation/user/$staffId")))
      }

      @Test
      fun `will call NOMIS to update the email address`() {
        nomisApi.verify(
          putRequestedFor(urlPathEqualTo("/staff/$staffId/email"))
            .withRequestBody(matchingJsonPath("emailAddress", equalTo("john.smith@justice.gov.uk"))),
        )
      }

      @Test
      fun `will send success telemetry`() {
        verify(telemetryClient).trackEvent(
          eq("staff-email-updated-success"),
          check {
            assertThat(it).containsEntry("nomisStaffId", staffId.toString())
            assertThat(it).containsEntry("dpsStaffId", dpsStaffId.toString())
            assertThat(it).doesNotContainKey("username")
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenStaffNotFoundInDps {
      @BeforeEach
      fun setUp() {
        dpsStaffServer.stubGetStaff(nomisStaffId = staffId, response = null)
        publishStaffDomainEvent("prison-users.user.email.updated")
        await untilAsserted {
          assertThat(staffQueue.countAllMessagesOnDLQQueue()).isEqualTo(1)
        }
      }

      @Test
      fun `will not call NOMIS`() {
        nomisApi.verify(0, putRequestedFor(urlPathEqualTo("/staff/$staffId/email")))
      }

      @Test
      fun `will send error telemetry`() {
        verify(telemetryClient, atLeastOnce()).trackEvent(
          eq("staff-email-updated-error"),
          check {
            assertThat(it).containsEntry("nomisStaffId", staffId.toString())
            assertThat(it).containsEntry("error", "Staff with nomisStaffId=$staffId not found in DPS")
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenNomisFails {
      @BeforeEach
      fun setUp() {
        dpsStaffServer.stubGetStaff(nomisStaffId = staffId)
        nomisApi.stubUpdateEmail(staffId, HttpStatus.INTERNAL_SERVER_ERROR)
        publishStaffDomainEvent("prison-users.user.email.updated")
        await untilAsserted {
          assertThat(staffQueue.countAllMessagesOnDLQQueue()).isEqualTo(1)
        }
      }

      @Test
      fun `will send error telemetry`() {
        verify(telemetryClient, atLeastOnce()).trackEvent(
          eq("staff-email-updated-error"),
          check {
            assertThat(it).containsEntry("nomisStaffId", staffId.toString())
            assertThat(it).containsKey("error")
          },
          isNull(),
        )
      }
    }
  }

  @Nested
  @DisplayName("prison-users.user.active.caseload.updated")
  inner class ActiveCaseloadUpdated {
    private fun dpsStaffWithActiveCaseload(activeCaseloadId: String?) = dpsStaffDetails(staffId).copy(
      accounts = listOf(prisonUserAccount().copy(username = username, activeCaseloadId = activeCaseloadId)),
    )

    @Nested
    inner class HappyPath {
      @BeforeEach
      fun setUp() {
        dpsStaffServer.stubGetStaff(nomisStaffId = staffId, response = dpsStaffWithActiveCaseload("LEI"))
        nomisApi.stubUpdateActiveCaseload(username, "LEI")
        publishStaffDomainEvent("prison-users.user.active.caseload.updated", username)
        waitForAnyProcessingToComplete("staff-active-caseload-updated-success")
      }

      @Test
      fun `will retrieve the staff details from DPS`() {
        dpsStaffServer.verify(getRequestedFor(urlPathEqualTo("/reconciliation/user/$staffId")))
      }

      @Test
      fun `will call NOMIS to set the active caseload`() {
        nomisApi.verify(putRequestedFor(urlPathEqualTo("/staff/username/$username/active-caseload/LEI")))
      }

      @Test
      fun `will send success telemetry`() {
        verify(telemetryClient).trackEvent(
          eq("staff-active-caseload-updated-success"),
          check {
            assertThat(it).containsEntry("nomisStaffId", staffId.toString())
            assertThat(it).containsEntry("dpsStaffId", dpsStaffId.toString())
            assertThat(it).containsEntry("username", username)
            assertThat(it).containsEntry("activeCaseloadId", "LEI")
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenStaffNotFoundInDps {
      @BeforeEach
      fun setUp() {
        dpsStaffServer.stubGetStaff(nomisStaffId = staffId, response = null)
        publishStaffDomainEvent("prison-users.user.active.caseload.updated", username)
        await untilAsserted {
          assertThat(staffQueue.countAllMessagesOnDLQQueue()).isEqualTo(1)
        }
      }

      @Test
      fun `will not call NOMIS`() {
        nomisApi.verify(0, putRequestedFor(urlPathMatching("/staff/username/.*/active-caseload/.*")))
      }

      @Test
      fun `will send error telemetry`() {
        verify(telemetryClient, atLeastOnce()).trackEvent(
          eq("staff-active-caseload-updated-error"),
          check {
            assertThat(it).containsEntry("username", username)
            assertThat(it).containsEntry("error", "Staff with nomisStaffId=$staffId not found in DPS")
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenNoActiveCaseloadInDps {
      @BeforeEach
      fun setUp() {
        dpsStaffServer.stubGetStaff(nomisStaffId = staffId, response = dpsStaffWithActiveCaseload(null))
        publishStaffDomainEvent("prison-users.user.active.caseload.updated", username)
        await untilAsserted {
          assertThat(staffQueue.countAllMessagesOnDLQQueue()).isEqualTo(1)
        }
      }

      @Test
      fun `will not call NOMIS`() {
        nomisApi.verify(0, putRequestedFor(urlPathMatching("/staff/username/.*/active-caseload/.*")))
      }

      @Test
      fun `will send error telemetry`() {
        verify(telemetryClient, atLeastOnce()).trackEvent(
          eq("staff-active-caseload-updated-error"),
          check {
            assertThat(it).containsEntry("username", username)
            assertThat(it).containsEntry("error", "No active caseload set in DPS for account $username")
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenNomisFails {
      @BeforeEach
      fun setUp() {
        dpsStaffServer.stubGetStaff(nomisStaffId = staffId, response = dpsStaffWithActiveCaseload("LEI"))
        nomisApi.stubUpdateActiveCaseload(username, "LEI", HttpStatus.INTERNAL_SERVER_ERROR)
        publishStaffDomainEvent("prison-users.user.active.caseload.updated", username)
        await untilAsserted {
          assertThat(staffQueue.countAllMessagesOnDLQQueue()).isEqualTo(1)
        }
      }

      @Test
      fun `will send error telemetry`() {
        verify(telemetryClient, atLeastOnce()).trackEvent(
          eq("staff-active-caseload-updated-error"),
          check {
            assertThat(it).containsEntry("username", username)
            assertThat(it).containsEntry("activeCaseloadId", "LEI")
            assertThat(it).containsKey("error")
          },
          isNull(),
        )
      }
    }
  }

  @Nested
  @DisplayName("prison-users.user.accessible.caseloads.updated")
  inner class AccessibleCaseloadsUpdated {
    @BeforeEach
    fun setUp() {
      publishStaffDomainEvent("prison-users.user.accessible.caseloads.updated", username)
      waitForAnyProcessingToComplete("staff-accessible-caseloads-updated-not-implemented")
    }

    @Test
    fun `will send telemetry showing the event was received`() {
      verify(telemetryClient).trackEvent(
        eq("staff-accessible-caseloads-updated-not-implemented"),
        check {
          assertThat(it).containsEntry("nomisStaffId", staffId.toString())
          assertThat(it).containsEntry("dpsStaffId", dpsStaffId.toString())
          assertThat(it).containsEntry("username", username)
        },
        isNull(),
      )
    }
  }

  @Nested
  @DisplayName("prison-users.user.logon.date.recorded")
  inner class LogonDateRecorded {
    @Nested
    inner class HappyPath {
      @BeforeEach
      fun setUp() {
        nomisApi.stubUpdateLastLogonDate(username)
        publishStaffDomainEvent("prison-users.user.logon.date.recorded", username)
        waitForAnyProcessingToComplete("staff-logon-date-recorded-success")
      }

      @Test
      fun `will call NOMIS to record the logon date`() {
        nomisApi.verify(putRequestedFor(urlPathEqualTo("/staff/username/$username/logon-date")))
      }

      @Test
      fun `will send success telemetry`() {
        verify(telemetryClient).trackEvent(
          eq("staff-logon-date-recorded-success"),
          check {
            assertThat(it).containsEntry("nomisStaffId", staffId.toString())
            assertThat(it).containsEntry("dpsStaffId", dpsStaffId.toString())
            assertThat(it).containsEntry("username", username)
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenNomisFails {
      @BeforeEach
      fun setUp() {
        nomisApi.stubUpdateLastLogonDate(username, HttpStatus.INTERNAL_SERVER_ERROR)
        publishStaffDomainEvent("prison-users.user.logon.date.recorded", username)
        await untilAsserted {
          assertThat(staffQueue.countAllMessagesOnDLQQueue()).isEqualTo(1)
        }
      }

      @Test
      fun `will send error telemetry`() {
        verify(telemetryClient, atLeastOnce()).trackEvent(
          eq("staff-logon-date-recorded-error"),
          check {
            assertThat(it).containsEntry("username", username)
            assertThat(it).containsKey("error")
          },
          isNull(),
        )
      }
    }
  }

  @Nested
  @DisplayName("prison-users.user.account.locked")
  inner class AccountLocked {
    @Nested
    inner class HappyPath {
      @BeforeEach
      fun setUp() {
        nomisApi.stubLockStaffUser(username)
        publishAccountLockedDomainEvent()
        waitForAnyProcessingToComplete("staff-account-locked-success")
      }

      @Test
      fun `will call NOMIS to lock the user`() {
        nomisApi.verify(putRequestedFor(urlPathEqualTo("/staff/username/$username/lock-user")))
      }

      @Test
      fun `will send success telemetry`() {
        verify(telemetryClient).trackEvent(
          eq("staff-account-locked-success"),
          check {
            assertThat(it).containsEntry("nomisStaffId", staffId.toString())
            assertThat(it).containsEntry("dpsStaffId", dpsStaffId.toString())
            assertThat(it).containsEntry("username", username)
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenNomisFails {
      @BeforeEach
      fun setUp() {
        nomisApi.stubLockStaffUser(username, HttpStatus.INTERNAL_SERVER_ERROR)
        publishAccountLockedDomainEvent()
        await untilAsserted {
          assertThat(staffQueue.countAllMessagesOnDLQQueue()).isEqualTo(1)
        }
      }

      @Test
      fun `will send error telemetry`() {
        verify(telemetryClient, atLeastOnce()).trackEvent(
          eq("staff-account-locked-error"),
          check {
            assertThat(it).containsEntry("username", username)
            assertThat(it).containsKey("error")
          },
          isNull(),
        )
      }
    }
  }

  @Nested
  @DisplayName("prison-users.user.account.unlocked")
  inner class AccountUnlocked {
    @Nested
    inner class HappyPath {
      @BeforeEach
      fun setUp() {
        nomisApi.stubUnlockStaffUser(username)
        publishAccountUnlockedDomainEvent()
        waitForAnyProcessingToComplete("staff-account-unlocked-success")
      }

      @Test
      fun `will call NOMIS to unlock the user`() {
        nomisApi.verify(putRequestedFor(urlPathEqualTo("/staff/username/$username/unlock-user")))
      }

      @Test
      fun `will send success telemetry`() {
        verify(telemetryClient).trackEvent(
          eq("staff-account-unlocked-success"),
          check {
            assertThat(it).containsEntry("nomisStaffId", staffId.toString())
            assertThat(it).containsEntry("dpsStaffId", dpsStaffId.toString())
            assertThat(it).containsEntry("username", username)
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenNomisFails {
      @BeforeEach
      fun setUp() {
        nomisApi.stubUnlockStaffUser(username, HttpStatus.INTERNAL_SERVER_ERROR)
        publishAccountUnlockedDomainEvent()

        await untilAsserted {
          assertThat(staffQueue.countAllMessagesOnDLQQueue()).isEqualTo(1)
        }
      }

      @Test
      fun `will send error telemetry`() {
        verify(telemetryClient, atLeastOnce()).trackEvent(
          eq("staff-account-unlocked-error"),
          check {
            assertThat(it).containsEntry("username", username)
            assertThat(it).containsKey("error")
          },
          isNull(),
        )
      }
    }
  }

  private fun publishAccountLockedDomainEvent() = publishStaffDomainEvent("prison-users.user.account.locked", username)
  private fun publishAccountUnlockedDomainEvent() = publishStaffDomainEvent("prison-users.user.account.unlocked", username)

  private fun publishStaffDomainEvent(eventType: String, username: String? = null) {
    val payload = """
      {
        "eventType": "$eventType",
        "additionalInformation": {
          "legacyStaffId": $staffId,
          "userId": "$dpsStaffId"
          ${username?.let { """, "username": "$it"""" } ?: ""}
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
          ),
        )
        .build(),
    ).get()
  }
}
