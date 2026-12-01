@file:Suppress("RECEIVER_NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")

package uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson

import com.microsoft.applicationinsights.TelemetryClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.telemetryOf
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.config.trackEventOrSuppress
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonAddress
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonAlias
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.PrisonIdentifier
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.model.SyncReconciliation
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.ReconciliationErrorPageResult
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.ReconciliationPageResult
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.ReconciliationSuccessPageResult
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.generateReconciliationReport
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CoreOffender
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CorePerson
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.Identifier
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.OffenderAddress
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PrisonerIds
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.NomisApiService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.awaitBoth
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Objects

@Service
class CorePersonReconciliationService(
  private val telemetryClient: TelemetryClient,
  private val cprCorePersonApiService: CorePersonCprApiService,
  private val nomisCorePersonApiService: CorePersonNomisApiService,
  private val nomisApiService: NomisApiService,
  @Value($$"${reports.core-person.reconciliation.page-size}")
  private val prisonerPageSize: Int = 20,
  @Value($$"${reports.core-person.reconciliation.fields:#{null}}")
  fields: String?,
) {
  private val reconciliationFields: Set<String> = fields?.split(",")?.toSet() ?: emptySet()

  private companion object {
    private val log: Logger = LoggerFactory.getLogger(this::class.java)
    private const val TELEMETRY_CORE_PERSON_PREFIX = "coreperson-reports-reconciliation"
  }

  suspend fun generateReconciliationReport(activeOnly: Boolean) {
    telemetryClient.trackEvent(
      "$TELEMETRY_CORE_PERSON_PREFIX-requested",
      mapOf(
        "activeOnly" to activeOnly.toString(),
        "fields" to reconciliationFields.joinToString(),
      ),
    )
    runCatching {
      generateReconciliationReport(
        threadCount = prisonerPageSize,
        checkMatch = { checkCorePersonMatch(it, suppressEvents = false) },
        nextPage = if (activeOnly) ::getNextActiveBookingsForPage else ::getNextAllBookingsForPage,
      )
    }
      .onSuccess {
        log.info("Core person reconciliation report completed with ${it.mismatches.size} mismatches")
        telemetryClient.trackEvent(
          "$TELEMETRY_CORE_PERSON_PREFIX-report",
          mapOf(
            "activeOnly" to activeOnly.toString(),
            "fields" to reconciliationFields.joinToString(),
            "prisoners-count" to it.itemsChecked.toString(),
            "pages-count" to it.pagesChecked.toString(),
            "mismatch-count" to it.mismatches.size.toString(),
            "success" to "true",
          ) +
            it.mismatches.take(5).asPrisonerMap(),
        )
      }
      .onFailure {
        telemetryClient.trackEvent("$TELEMETRY_CORE_PERSON_PREFIX-report", mapOf("success" to "false", "error" to (it.message ?: "unknown")))
        log.error("Core person reconciliation report failed", it)
      }
  }

  private fun List<MismatchCorePerson>.asPrisonerMap(): Map<String, String> = associate { it.prisonNumber to "differences5=${it.differences.keys.asSequence().take(5).joinToString()}" }

  private suspend fun getNextActiveBookingsForPage(lastBookingId: Long): ReconciliationPageResult<PrisonerIds> = nextBookingsForPage(lastBookingId, activeOnly = true)

  private suspend fun getNextAllBookingsForPage(lastBookingId: Long): ReconciliationPageResult<PrisonerIds> = nextBookingsForPage(lastBookingId, activeOnly = false)

  private suspend fun nextBookingsForPage(lastBookingId: Long, activeOnly: Boolean): ReconciliationPageResult<PrisonerIds> = runCatching {
    nomisApiService.getAllLatestBookings(
      lastBookingId = lastBookingId,
      activeOnly = activeOnly,
      pageSize = prisonerPageSize,
    )
  }.onFailure {
    telemetryClient.trackEvent(
      "$TELEMETRY_CORE_PERSON_PREFIX-mismatch-page-error",
      mapOf(
        "booking" to lastBookingId.toString(),
      ),
    )
    log.error("Unable to match entire page of bookings from booking: $lastBookingId", it)
  }
    .map {
      ReconciliationSuccessPageResult(
        ids = it.prisonerIds,
        last = it.lastBookingId,
      )
    }
    .getOrElse { ReconciliationErrorPageResult(it) }
    .also { log.info("Page requested from booking: $lastBookingId, with $prisonerPageSize bookings") }

  suspend fun checkCorePersonMatch(prisonerId: PrisonerIds, suppressEvents: Boolean): MismatchCorePerson? = runCatching {
    val (nomisCorePerson, cprCorePerson) = withContext(Dispatchers.Unconfined) {
      async { nomisCorePersonApiService.getPrisonerForReconciliation(prisonerId.offenderNo)?.toPerson() ?: PrisonerPerson() } to
        async { cprCorePersonApiService.getReconciliation(prisonerId.offenderNo)?.toPerson() ?: PrisonerPerson() }
    }.awaitBoth()

    return findDifferences(prisonerId, nomisCorePerson, cprCorePerson, suppressEvents)
  }.onFailure { e ->
    log.error("Unable to match core person for prisoner with ${prisonerId.offenderNo} booking: ${prisonerId.bookingId}", e)
    telemetryClient.trackEvent(
      "$TELEMETRY_CORE_PERSON_PREFIX-mismatch-error",
      telemetryOf(
        "prisonNumber" to prisonerId.offenderNo,
        "error" to "${e.message}",
      ).also { telemetry ->
        // booking will be 0 if reconciliation is run for a single prisoner, in which case ignore
        prisonerId.bookingId.takeIf { it != 0L }?.let { telemetry["bookingId"] = it }
      },
    )
  }.getOrNull()

  private fun findDifferences(
    prisonerId: PrisonerIds,
    nomisCorePerson: PrisonerPerson,
    cprCorePerson: PrisonerPerson,
    suppressEvents: Boolean,
  ): MismatchCorePerson? {
    val differences = mutableMapOf<String, String>()

    appendDifference(nomisCorePerson.religion, cprCorePerson.religion, differences, "religion")
    appendReligionsDifference(nomisCorePerson.religions, cprCorePerson.religions, differences)
    appendAddressesDifference(nomisCorePerson.addresses, cprCorePerson.addresses, differences)
    appendDifference(nomisCorePerson.contacts, cprCorePerson.contacts, differences, "contacts")
    appendAliasesDifference(nomisCorePerson.aliases, cprCorePerson.aliases, differences)
    appendIdentifiersDifference(nomisCorePerson.aliases, cprCorePerson.aliases, differences)

    return differences.takeIf { it.isNotEmpty() }
      ?.let { MismatchCorePerson(prisonNumber = prisonerId.offenderNo, differences = it) }?.also { mismatch ->
        log.info("CorePerson mismatch found {}", mismatch)
        telemetryClient.trackEventOrSuppress(
          "$TELEMETRY_CORE_PERSON_PREFIX-mismatch",
          telemetryOf(
            "prisonNumber" to mismatch.prisonNumber,
          ).also { telemetry ->
            // only put the first 5 differences into telemetry
            telemetry["differences5"] = differences.keys.asSequence().take(5).joinToString()
            // booking will be 0 if reconciliation is run for a single prisoner, in which case ignore
            prisonerId.bookingId.takeIf { it != 0L }?.let { telemetry["bookingId"] = it }
          },
          suppressEvent = suppressEvents,
        )
      }
  }

  private fun appendReligionsDifference(
    nomisField: List<PrisonerReligion>,
    cprField: List<PrisonerReligion>,
    differences: MutableMap<String, String>,
  ) {
    val fieldName = "religions"
    if (shouldNotReconcile(fieldName)) return
    if (nomisField.size != cprField.size) {
      differences[fieldName] = "nomis=${nomisField.size}, cpr=${cprField.size}"
    } else {
      nomisField.mapIndexedNotNull { i, n ->
        val cpr = cprField[i]
        when {
          n.religion != cpr.religion -> "$i-code:nomis=${n.religion}, cpr=${cpr.religion}"
          n.comments != cpr.comments?.ifEmpty { null } -> "$i-comments:nomis=${n.comments}, cpr=${cpr.comments}"
          !Objects.equals(n.startDate, cpr.startDate) -> "$i-startDate:nomis=${n.startDate}, cpr=${cpr.startDate}"
          !Objects.equals(n.endDate, cpr.endDate) -> "$i-endDate:nomis=${n.endDate}, cpr=${cpr.endDate}"
          n.current != cpr.current -> "$i-current:nomis=${n.current}, cpr=${cpr.current}"
          n.createDatetime.notEqualsWithinOneDay(cpr.createDatetime) -> "$i-createDatetime:nomis=${n.createDatetime}, cpr=${cpr.createDatetime}"
          else -> null
        }
      }
        .takeIf { it.isNotEmpty() }
        ?.joinToString(separator = ",")
        ?.apply { differences[fieldName] = this }
    }
  }

  private fun shouldNotReconcile(fieldName: String): Boolean = !reconciliationFields.contains(fieldName)

  private fun appendAddressesDifference(
    nomisAddresses: List<PrisonerAddress>,
    cprAddresses: List<PrisonerAddress>,
    differences: MutableMap<String, String>,
  ) {
    val fieldName = "addresses"
    if (shouldNotReconcile(fieldName)) return
    if (nomisAddresses.size != cprAddresses.size) {
      differences[fieldName] = "nomis=${nomisAddresses.size}, cpr=${cprAddresses.size}"
    } else {
      nomisAddresses.mapIndexedNotNull { i, n ->
        val cpr = cprAddresses[i]
        when {
          n.noFixedAbode != cpr.noFixedAbode -> "$i-noFixedAbode:nomis=${n.noFixedAbode}, cpr=${cpr.noFixedAbode}"
          !Objects.equals(n.startDate, cpr.startDate) -> "$i-startDate:nomis=${n.startDate}, cpr=${cpr.startDate}"
          !Objects.equals(n.endDate, cpr.endDate) -> "$i-endDate:nomis=${n.endDate}, cpr=${cpr.endDate}"
          n.postcode != cpr.postcode -> "$i-postcode:nomis=${n.postcode}, cpr=${cpr.postcode}"
          n.subBuildingName != cpr.subBuildingName -> "$i-subBuildingName:nomis=${n.subBuildingName}, cpr=${cpr.subBuildingName}"
          n.buildingName != cpr.buildingName -> "$i-buildingName:nomis=${n.buildingName}, cpr=${cpr.buildingName}"
          n.thoroughfareName != cpr.thoroughfareName -> "$i-thoroughfareName:nomis=${n.thoroughfareName}, cpr=${cpr.thoroughfareName}"
          n.dependentLocality != cpr.dependentLocality -> "$i-dependentLocality:nomis=${n.dependentLocality}, cpr=${cpr.dependentLocality}"
          n.postTown != cpr.postTown -> "$i-postTown:nomis=${n.postTown}, cpr=${cpr.postTown}"
          n.county != cpr.county -> "$i-county:nomis=${n.county}, cpr=${cpr.county}"
          n.countryCode != cpr.countryCode -> "$i-countryCode:nomis=${n.countryCode}, cpr=${cpr.countryCode}"
          n.comment != cpr.comment -> "$i-comment:nomis=${n.comment}, cpr=${cpr.comment}"
          n.usages != cpr.usages -> "$i-usages:nomis=${n.usages}, cpr=${cpr.usages}"
          n.contacts != cpr.contacts -> "$i-contacts:nomis=${n.contacts}, cpr=${cpr.contacts}"
          else -> null
        }
      }
        .takeIf { it.isNotEmpty() }
        ?.joinToString(separator = ",")
        ?.apply { differences[fieldName] = this }
    }
  }

  private fun appendAliasesDifference(
    nomisAliases: List<PrisonerAlias>,
    cprAliases: List<PrisonerAlias>,
    differences: MutableMap<String, String>,
  ) {
    val fieldName = "aliases"
    if (shouldNotReconcile(fieldName)) return
    if (nomisAliases.size != cprAliases.size) {
      differences[fieldName] = "nomis=${nomisAliases.size}, cpr=${cprAliases.size}"
    } else {
      nomisAliases.mapIndexedNotNull { i, n ->
        val cpr = cprAliases[i]
        when {
          n.isPrimary != cpr.isPrimary -> "$i-isPrimary:nomis=${n.isPrimary}, cpr=${cpr.isPrimary}"
          n.title != cpr.title -> "$i-title:nomis=${n.title}, cpr=${cpr.title}"
          n.firstName != cpr.firstName -> "$i-firstName:nomis=${n.firstName}, cpr=${cpr.firstName}"
          n.middleNames != cpr.middleNames -> "$i-middleNames:nomis=${n.middleNames}, cpr=${cpr.middleNames}"
          n.lastName != cpr.lastName -> "$i-lastName:nomis=${n.lastName}, cpr=${cpr.lastName}"
          !Objects.equals(n.dateOfBirth, cpr.dateOfBirth) -> "$i-dateOfBirth:nomis=${n.dateOfBirth}, cpr=${cpr.dateOfBirth}"
          n.sex != cpr.sex -> "$i-sex:nomis=${n.sex}, cpr=${cpr.sex}"
          n.birthPlace != cpr.birthPlace -> "$i-birthPlace:nomis=${n.birthPlace}, cpr=${cpr.birthPlace}"
          n.birthCountry != cpr.birthCountry -> "$i-birthCountry:nomis=${n.birthCountry}, cpr=${cpr.birthCountry}"
          n.ethnicity != cpr.ethnicity -> "$i-ethnicity:nomis=${n.ethnicity}, cpr=${cpr.ethnicity}"
          n.suffix != cpr.suffix -> "$i-suffix:nomis=${n.suffix}, cpr=${cpr.suffix}"
          n.nameType != cpr.nameType -> "$i-nameType:nomis=${n.nameType}, cpr=${cpr.nameType}"
          else -> null
        }
      }
        .takeIf { it.isNotEmpty() }
        ?.joinToString(separator = ",")
        ?.apply { differences[fieldName] = this }
    }
  }

  // Identifiers are compared per alias (in the same sorted alias order) to ensure each identifier is on the correct alias
  private fun appendIdentifiersDifference(
    nomisAliases: List<PrisonerAlias>,
    cprAliases: List<PrisonerAlias>,
    differences: MutableMap<String, String>,
  ) {
    val fieldName = "identifiers"
    if (shouldNotReconcile(fieldName)) return
    if (nomisAliases.size != cprAliases.size) {
      // can't match identifiers to aliases, and the alias count mismatch is already reported if aliases are being reconciled
      if (shouldNotReconcile("aliases")) differences[fieldName] = "aliases:nomis=${nomisAliases.size}, cpr=${cprAliases.size}"
      return
    }
    nomisAliases.flatMapIndexed { a, nomisAlias ->
      val nomisIdentifiers = nomisAlias.identifiers
      val cprIdentifiers = cprAliases[a].identifiers
      if (nomisIdentifiers.size != cprIdentifiers.size) {
        listOf("$a-count:nomis=${nomisIdentifiers.size}, cpr=${cprIdentifiers.size}")
      } else {
        nomisIdentifiers.mapIndexedNotNull { i, n ->
          val cpr = cprIdentifiers[i]
          when {
            n.type != cpr.type -> "$a-$i-type:nomis=${n.type}, cpr=${cpr.type}"
            n.value != cpr.value -> "$a-$i-value:nomis=${n.value}, cpr=${cpr.value}"
            n.comment != cpr.comment -> "$a-$i-comment:nomis=${n.comment}, cpr=${cpr.comment}"
            n.verified != cpr.verified -> "$a-$i-verified:nomis=${n.verified}, cpr=${cpr.verified}"
            else -> null
          }
        }
      }
    }
      .takeIf { it.isNotEmpty() }
      ?.joinToString(separator = ",")
      ?.apply { differences[fieldName] = this }
  }

  private fun <T> appendDifference(
    nomisField: T,
    cprField: T,
    differences: MutableMap<String, String>,
    fieldName: String,
  ) {
    if (shouldNotReconcile(fieldName)) return
    if (nomisField != cprField) differences[fieldName] = "nomis=$nomisField, cpr=$cprField"
  }

  suspend fun checkCorePersonMatch(offenderNo: String, suppressEvents: Boolean = false): MismatchCorePerson? = checkCorePersonMatch(PrisonerIds(0, offenderNo), suppressEvents)
}

private fun LocalDateTime?.notEqualsWithinOneDay(other: LocalDateTime?): Boolean = when {
  this == null || other == null -> this != other
  Duration.between(this, other).abs() > Duration.ofDays(1) -> true
  else -> false
}

// NOMIS and CPR return addresses in arbitrary order, so sort both sides into the same deterministic order
private val addressComparator = compareBy<PrisonerAddress, LocalDateTime?>(nullsFirst()) { it.createdDateTime }
  .thenBy(nullsFirst()) { it.startDate }
  .thenBy(nullsFirst()) { it.endDate }
  .thenBy(nullsFirst()) { it.postcode }

private val usageComparator = compareBy<PrisonerAddressUsage, String?>(nullsFirst()) { it.code }

private val religionComparator = compareBy<PrisonerReligion, LocalDate?>(nullsFirst()) { it.startDate }
  .thenBy(nullsFirst()) { it.createDatetime }
  .thenBy(nullsFirst()) { it.endDate }
  .thenBy(nullsFirst()) { it.modifyDatetime }

private val contactComparator = compareBy<PrisonerContact, String?>(nullsFirst()) { it.type }
  .thenBy(nullsFirst()) { it.value }
  .thenBy(nullsFirst()) { it.extension }

// NOMIS and CPR return aliases in arbitrary order, so sort both sides into the same deterministic order with the primary alias first
private val aliasComparator = compareByDescending<PrisonerAlias> { it.isPrimary }
  .thenBy(nullsFirst()) { it.lastName }
  .thenBy(nullsFirst()) { it.firstName }
  .thenBy(nullsFirst()) { it.middleNames }
  .thenBy(nullsFirst()) { it.dateOfBirth }
  .thenBy(nullsFirst()) { it.createdDateTime }

private val identifierComparator = compareBy<PrisonerIdentifier, String?>(nullsFirst()) { it.type }
  .thenBy(nullsFirst()) { it.value }
  .thenBy(nullsFirst()) { it.comment }
  .thenBy { it.verified }

fun SyncReconciliation.toPerson() = PrisonerPerson(
  religion = religion.code?.value,
  religions = religions.map {
    PrisonerReligion(
      religion = it.religionCode.name,
      startDate = it.startDate,
      endDate = it.endDate,
      current = it.current,
      comments = it.comments,
      createDatetime = it.createDateTime,
      modifyDatetime = it.modifyDateTime,
    )
  }.sortedWith(religionComparator),
  addresses = addresses.map { it.toPrisonerAddress() }.sortedWith(addressComparator),
  contacts = contacts.map { PrisonerContact(type = it.type.value, value = it.value, extension = it.extension) }.sortedWith(contactComparator),
  aliases = aliases.map { it.toPrisonerAlias() }.sortedWith(aliasComparator),
)

private fun PrisonAlias.toPrisonerAlias() = PrisonerAlias(
  isPrimary = isPrimary,
  title = titleCode?.value,
  firstName = firstName,
  middleNames = middleNames?.ifBlank { null },
  lastName = lastName,
  dateOfBirth = dateOfBirth,
  sex = sexCode?.value,
  birthPlace = birthPlace,
  birthCountry = birthCountry?.value,
  ethnicity = ethnicity?.value,
  suffix = suffix?.value,
  nameType = nameType?.value,
  createdDateTime = createDateTime,
  identifiers = identifiers.map { it.toPrisonerIdentifier() }.sortedWith(identifierComparator),
)

private fun PrisonIdentifier.toPrisonerIdentifier() = PrisonerIdentifier(
  type = type.value,
  value = value,
  comment = comment,
  verified = verified,
)

private fun PrisonAddress.toPrisonerAddress() = PrisonerAddress(
  noFixedAbode = noFixedAbode,
  startDate = startDate,
  endDate = endDate,
  postcode = postcode,
  subBuildingName = subBuildingName,
  buildingName = buildingName,
  thoroughfareName = thoroughfareName,
  dependentLocality = dependentLocality,
  postTown = postTown,
  county = county,
  countryCode = countryCode?.value,
  comment = comment,
  createdDateTime = createDateTime,
  usages = addressUsage.map { PrisonerAddressUsage(code = it.addressUsageCode.value, active = it.isActive) }.sortedWith(usageComparator),
  contacts = contacts.map { PrisonerContact(type = it.type.value, value = it.value, extension = it.extension) }.sortedWith(contactComparator),
)

fun CorePerson.toPerson() = PrisonerPerson(
  religion = beliefs?.firstOrNull()?.belief?.code,
  religions = beliefs?.mapIndexed { i, r ->
    PrisonerReligion(
      religion = r.belief.code,
      startDate = r.startDate,
      endDate = r.endDate,
      current = i == 0,
      comments = r.comments,
      createDatetime = r.audit.createDatetime,
      modifyDatetime = r.audit.modifyDatetime,
    )
  }?.sortedWith(religionComparator) ?: emptyList(),
  addresses = addresses?.map { it.toPrisonerAddress() }?.sortedWith(addressComparator) ?: emptyList(),
  contacts = (
    phoneNumbers.orEmpty().map { PrisonerContact(type = it.type.code.toCprContactType(), value = it.number, extension = it.extension) } +
      emailAddresses.orEmpty().map { PrisonerContact(type = "EMAIL", value = it.email, extension = null) }
    ).sortedWith(contactComparator),
  aliases = offenders.orEmpty().map { it.toPrisonerAlias() }.sortedWith(aliasComparator),
)

private fun CoreOffender.toPrisonerAlias() = PrisonerAlias(
  isPrimary = workingName,
  title = title?.code?.toCprTitleCode(),
  firstName = firstName,
  middleNames = listOfNotNull(middleName1, middleName2).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null },
  lastName = lastName,
  dateOfBirth = dateOfBirth,
  sex = sex?.code?.toCprSexCode(),
  birthPlace = birthPlace,
  birthCountry = birthCountry?.code?.toCprCountryCode(),
  ethnicity = ethnicity?.code?.toCprEthnicityCode(),
  suffix = suffix?.code?.toCprSuffixCode(),
  nameType = nameType?.code?.toCprNameTypeCode(),
  createdDateTime = createdDateTime,
  identifiers = identifiers.map { it.toPrisonerIdentifier() }.sortedWith(identifierComparator),
)

// CPR stores valid PNC and CRO identifiers in canonical form, so convert the NOMIS values to match
private fun Identifier.toPrisonerIdentifier() = PrisonerIdentifier(
  type = type.code.toCprIdentifierTypeCode(),
  value = CprIdentifierFormatter.format(type.code, identifier),
  comment = issuedAuthority,
  verified = verified,
)

private fun OffenderAddress.toPrisonerAddress() = PrisonerAddress(
  noFixedAbode = noFixedAddress,
  startDate = startDate,
  endDate = endDate,
  postcode = postcode,
  subBuildingName = flat,
  buildingName = premise,
  thoroughfareName = street,
  dependentLocality = locality,
  postTown = city?.description,
  county = county?.description,
  countryCode = country?.code?.toCprCountryCode(),
  comment = comment,
  createdDateTime = createdDateTime,
  usages = usages?.map { PrisonerAddressUsage(code = it.usage, active = it.active) }?.sortedWith(usageComparator) ?: emptyList(),
  contacts = phoneNumbers?.map { PrisonerContact(type = it.type.code.toCprContactType(), value = it.number, extension = it.extension) }?.sortedWith(contactComparator) ?: emptyList(),
)

// NOMIS and CPR have slightly different contact type codes so need to translate
private fun String.toCprContactType(): String = if (this == "MOB") "MOBILE" else this

// NOMIS and CPR have slightly different country codes so need to translate
private fun String.toCprCountryCode(): String = when (this) {
  "IOM" -> "IMN"
  "ROM" -> "ROU"
  else -> this
}

// The following NOMIS to CPR code translations match those used when migrating aliases and identifiers to CPR
private fun String.toCprTitleCode(): String = when (this) {
  "DAME" -> "DME"
  "LADY" -> "LDY"
  "LORD" -> "LRD"
  else -> this
}

private fun String.toCprSexCode(): String = if (this == "NK") "N" else this

private fun String.toCprEthnicityCode(): String = if (this == "W10") "W5" else this

private fun String.toCprSuffixCode(): String = when (this) {
  "JR" -> "Junior"
  "SR" -> "Senior"
  else -> this
}

private fun String.toCprNameTypeCode(): String = if (this == "A") "ALIAS" else this

private fun String.toCprIdentifierTypeCode(): String = when (this) {
  "PORT REF" -> "PORT_REF"
  "SHARED ALIAS" -> "SHARED_ALIAS"
  else -> this
}

data class MismatchCorePerson(
  val prisonNumber: String,
  val differences: Map<String, String>,
)

data class PrisonerPerson(
  val religion: String? = null,
  val religions: List<PrisonerReligion> = emptyList(),
  val addresses: List<PrisonerAddress> = emptyList(),
  val contacts: List<PrisonerContact> = emptyList(),
  val aliases: List<PrisonerAlias> = emptyList(),
)

data class PrisonerAlias(
  val isPrimary: Boolean,
  val title: String?,
  val firstName: String?,
  val middleNames: String?,
  val lastName: String?,
  val dateOfBirth: LocalDate?,
  val sex: String?,
  val birthPlace: String?,
  val birthCountry: String?,
  val ethnicity: String?,
  val suffix: String?,
  val nameType: String?,
  val createdDateTime: LocalDateTime?,
  val identifiers: List<PrisonerIdentifier> = emptyList(),
)

data class PrisonerIdentifier(
  val type: String?,
  val value: String?,
  val comment: String?,
  val verified: Boolean,
)

data class PrisonerReligion(
  val religion: String?,
  val startDate: LocalDate?,
  val endDate: LocalDate?,
  val current: Boolean?,
  val comments: String?,
  val createDatetime: LocalDateTime,
  val modifyDatetime: LocalDateTime?,
)

data class PrisonerAddress(
  val noFixedAbode: Boolean?,
  val startDate: LocalDate?,
  val endDate: LocalDate?,
  val postcode: String?,
  val subBuildingName: String?,
  val buildingName: String?,
  val thoroughfareName: String?,
  val dependentLocality: String?,
  val postTown: String?,
  val county: String?,
  val countryCode: String?,
  val comment: String?,
  val createdDateTime: LocalDateTime?,
  val usages: List<PrisonerAddressUsage> = emptyList(),
  val contacts: List<PrisonerContact> = emptyList(),
)

data class PrisonerAddressUsage(
  val code: String?,
  val active: Boolean,
) {
  override fun toString(): String = "$code/${if (active) "active" else "inactive"}"
}

data class PrisonerContact(
  val type: String?,
  val value: String?,
  val extension: String?,
) {
  override fun toString(): String = "$type/$value" + (extension?.let { "/$it" } ?: "")
}
