package uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesDpsApiExtension.Companion.legacySentenceCalculationDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesNomisApiMockServer.Companion.offenderSentenceCalculationResponse
import java.time.LocalDate

class SentenceCalculationTest {
  private val crds = legacySentenceCalculationDto().copy(
    hdcedCalculatedDate = LocalDate.parse("2026-01-01").plusDays(0),
    hdcedOverriddenDate = LocalDate.parse("2026-01-01").plusDays(1),
    hdcadCalculatedDate = LocalDate.parse("2026-01-01").plusDays(2),
    hdcadOverriddenDate = LocalDate.parse("2026-01-01").plusDays(3),
    etdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(4),
    etdOverriddenDate = LocalDate.parse("2026-01-01").plusDays(5),
    mtdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(6),
    mtdOverriddenDate = LocalDate.parse("2026-01-01").plusDays(7),
    ltdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(8),
    ltdOverriddenDate = LocalDate.parse("2026-01-01").plusDays(9),
    ardCalculatedDate = LocalDate.parse("2026-01-01").plusDays(10),
    ardOverriddenDate = LocalDate.parse("2026-01-01").plusDays(11),
    crdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(12),
    crdOverriddenDate = LocalDate.parse("2026-01-01").plusDays(13),
    pedCalculatedDate = LocalDate.parse("2026-01-01").plusDays(14),
    pedOverriddenDate = LocalDate.parse("2026-01-01").plusDays(15),
    apdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(16),
    apdOverriddenDate = LocalDate.parse("2026-01-01").plusDays(17),
    npdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(18),
    npdOverriddenDate = LocalDate.parse("2026-01-01").plusDays(19),
    ledCalculatedDate = LocalDate.parse("2026-01-01").plusDays(20),
    ledOverriddenDate = LocalDate.parse("2026-01-01").plusDays(21),
    sedCalculatedDate = LocalDate.parse("2026-01-01").plusDays(22),
    sedOverriddenDate = LocalDate.parse("2026-01-01").plusDays(23),
    prrdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(24),
    prrdOverriddenDate = LocalDate.parse("2026-01-01").plusDays(25),
    tariffCalculatedDate = LocalDate.parse("2026-01-01").plusDays(26),
    tariffOverriddenDate = LocalDate.parse("2026-01-01").plusDays(27),
    dprrdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(28),
    dprrdOverriddenDate = LocalDate.parse("2026-01-01").plusDays(29),
    ersedOverriddenDate = LocalDate.parse("2026-01-01").plusDays(30),
    tersedOverriddenDate = LocalDate.parse("2026-01-01").plusDays(31),
    rotlOverriddenDate = LocalDate.parse("2026-01-01").plusDays(32),
    tusedCalculatedDate = LocalDate.parse("2026-01-01").plusDays(33),
    tusedOverriddenDate = LocalDate.parse("2026-01-01").plusDays(34),
  )
  private val nomis = offenderSentenceCalculationResponse().copy(
    hdcedCalculatedDate = LocalDate.parse("2026-01-01").plusDays(0),
    hdcedOverridedDate = LocalDate.parse("2026-01-01").plusDays(1),
    hdcadCalculatedDate = LocalDate.parse("2026-01-01").plusDays(2),
    hdcadOverridedDate = LocalDate.parse("2026-01-01").plusDays(3),
    etdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(4),
    etdOverridedDate = LocalDate.parse("2026-01-01").plusDays(5),
    mtdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(6),
    mtdOverridedDate = LocalDate.parse("2026-01-01").plusDays(7),
    ltdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(8),
    ltdOverridedDate = LocalDate.parse("2026-01-01").plusDays(9),
    ardCalculatedDate = LocalDate.parse("2026-01-01").plusDays(10),
    ardOverridedDate = LocalDate.parse("2026-01-01").plusDays(11),
    crdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(12),
    crdOverridedDate = LocalDate.parse("2026-01-01").plusDays(13),
    pedCalculatedDate = LocalDate.parse("2026-01-01").plusDays(14),
    pedOverridedDate = LocalDate.parse("2026-01-01").plusDays(15),
    apdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(16),
    apdOverridedDate = LocalDate.parse("2026-01-01").plusDays(17),
    npdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(18),
    npdOverridedDate = LocalDate.parse("2026-01-01").plusDays(19),
    ledCalculatedDate = LocalDate.parse("2026-01-01").plusDays(20),
    ledOverridedDate = LocalDate.parse("2026-01-01").plusDays(21),
    sedCalculatedDate = LocalDate.parse("2026-01-01").plusDays(22),
    sedOverridedDate = LocalDate.parse("2026-01-01").plusDays(23),
    prrdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(24),
    prrdOverridedDate = LocalDate.parse("2026-01-01").plusDays(25),
    tariffCalculatedDate = LocalDate.parse("2026-01-01").plusDays(26),
    tariffOverridedDate = LocalDate.parse("2026-01-01").plusDays(27),
    dprrdCalculatedDate = LocalDate.parse("2026-01-01").plusDays(28),
    dprrdOverridedDate = LocalDate.parse("2026-01-01").plusDays(29),
    ersedOverridedDate = LocalDate.parse("2026-01-01").plusDays(30),
    tersedOverridedDate = LocalDate.parse("2026-01-01").plusDays(31),
    rotlOverridedDate = LocalDate.parse("2026-01-01").plusDays(32),
    tusedCalculatedDate = LocalDate.parse("2026-01-01").plusDays(33),
    tusedOverridedDate = LocalDate.parse("2026-01-01").plusDays(34),
  )

  @Nested
  inner class Mapping {
    @Test
    fun `will map every comparable NOMIS and CRDS field to the same value`() {
      assertThat(nomis.toSentenceCalculation()).isEqualTo(crds.toSentenceCalculation())
    }

    @Test
    fun `will map NOMIS calculation id`() {
      assertThat(nomis.copy(id = 99).toSentenceCalculation().nomisCalculationId).isEqualTo(99)
    }

    @Test
    fun `will map NOMIS overrided dates to overridden dates`() {
      assertThat(nomis.toSentenceCalculation().rotlOverriddenDate).isEqualTo(nomis.rotlOverridedDate)
    }
  }

  @Nested
  inner class DifferencesFrom {
    @Test
    fun `will return no differences when calculations match`() {
      assertThat(nomis.toSentenceCalculation().differencesFrom(crds.toSentenceCalculation())).isEmpty()
    }

    @Test
    fun `will return the names of all fields that differ`() {
      val different = crds.copy(crdCalculatedDate = null, commentText = "different", tusedOverriddenDate = LocalDate.parse("2030-01-01"))

      assertThat(nomis.toSentenceCalculation().differencesFrom(different.toSentenceCalculation()))
        .containsExactly("commentText", "crdCalculatedDate", "tusedOverriddenDate")
    }

    @Test
    fun `will ignore NOMIS audit fields`() {
      val nomisWithDifferentAudit = nomis.copy(createUsername = "SOMEONE_ELSE", modifyUserId = "ANOTHER")

      assertThat(nomisWithDifferentAudit.toSentenceCalculation().differencesFrom(crds.toSentenceCalculation())).isEmpty()
    }
  }
}
