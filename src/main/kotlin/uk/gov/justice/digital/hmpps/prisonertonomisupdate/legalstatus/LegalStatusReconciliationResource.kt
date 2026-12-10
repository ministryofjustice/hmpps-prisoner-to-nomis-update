package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController

@PreAuthorize("hasRole('PRISONER_TO_NOMIS__UPDATE__RW')")
@RestController
@Tag(name = "Legal Status Reconciliation Resource")
class LegalStatusReconciliationResource(
  private val reconciliationService: LegalStatusReconciliationService,
) {
  @GetMapping("/legal-status/{offenderNo}/reconciliation")
  suspend fun legalStatusReconciliation(
    @PathVariable offenderNo: String,
  ): List<MismatchedLegalStatus> = reconciliationService.checkPrisonersMatch(offenderNo, suppressTelemetry = true)
}
