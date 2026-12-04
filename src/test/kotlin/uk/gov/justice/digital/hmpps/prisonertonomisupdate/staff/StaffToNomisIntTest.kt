package uk.gov.justice.digital.hmpps.prisonertonomisupdate.staff

import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.SqsIntegrationTestBase
import java.util.UUID

class StaffToNomisIntTest : SqsIntegrationTestBase() {
  @Autowired
  private lateinit var service: StaffSynchronisationService

  private val staffId = 1234L
  private val dpsStaffId = UUID.fromString("e312a74d-ca98-4fbc-b212-608bc41558e7")
  private val username = "TEST.USER"

  private fun staffEvent(eventType: String) = StaffEvent(
    eventType = eventType,
    additionalInformation = StaffAdditionalInformation(
      legacyStaffId = staffId,
      userId = dpsStaffId,
      username = username,
    ),
  )

  @Nested
  @DisplayName("prison-users.user.name.updated")
  inner class UsernameUpdated {
    @Test
    fun `will send telemetry showing the event was received`() = runTest {
      service.usernameUpdated(staffEvent("prison-users.user.name.updated"))

      verify(telemetryClient).trackEvent(
        eq("staff-username-updated-not-implemented"),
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
  @DisplayName("prison-users.user.account.locked")
  inner class AccountLocked {
    @Test
    fun `will send telemetry showing the event was received`() = runTest {
      service.accountLocked(staffEvent("prison-users.user.account.locked"))

      verify(telemetryClient).trackEvent(
        eq("staff-account-locked-not-implemented"),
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
  @DisplayName("prison-users.user.account.unlocked")
  inner class AccountUnlocked {
    @Test
    fun `will send telemetry showing the event was received`() = runTest {
      service.accountUnlocked(staffEvent("prison-users.user.account.unlocked"))

      verify(telemetryClient).trackEvent(
        eq("staff-account-unlocked-not-implemented"),
        check {
          assertThat(it).containsEntry("nomisStaffId", staffId.toString())
          assertThat(it).containsEntry("dpsStaffId", dpsStaffId.toString())
          assertThat(it).containsEntry("username", username)
        },
        isNull(),
      )
    }
  }
}
