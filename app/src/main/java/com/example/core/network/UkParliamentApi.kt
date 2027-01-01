package com.example.core.network

import com.example.core.protocol.ParliamentContact
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class ParliamentMembersSearchResponse(
  val items: List<ParliamentMemberWrapper> = emptyList(),
  val totalResults: Int = 0,
)

data class ParliamentMemberWrapper(
  val value: ParliamentMemberValue? = null,
)

data class ParliamentMemberValue(
  val id: Int = 0,
  val nameDisplayAs: String? = null,
  val latestParty: ParliamentParty? = null,
  val latestHouseMembership: ParliamentHouseMembership? = null,
)

data class ParliamentParty(
  val name: String? = null,
)

data class ParliamentHouseMembership(
  val membershipFrom: String? = null,
  val house: Int? = null,
)

data class ParliamentConstituencySearchResponse(
  val items: List<ParliamentConstituencyWrapper> = emptyList(),
)

data class ParliamentConstituencyWrapper(
  val value: ParliamentConstituencyValue? = null,
)

data class ParliamentConstituencyValue(
  val id: Int = 0,
  val name: String? = null,
  val currentRepresentation: ParliamentRepresentation? = null,
)

data class ParliamentRepresentation(
  val member: ParliamentMemberWrapper? = null,
)

data class ParliamentContactResponse(
  val value: List<ParliamentContactDetail> = emptyList(),
)

data class ParliamentContactDetail(
  val type: String? = null,
  val email: String? = null,
  val phone: String? = null,
  val fax: String? = null,
  val line1: String? = null,
  val postcode: String? = null,
  @Json(name = "isPreferred") val isPreferred: Boolean? = null,
)

interface UkParliamentService {
  @GET("api/Members/Search")
  suspend fun searchMembers(
    @Query("Name") name: String? = null,
    @Query("House") house: Int? = null,
    @Query("IsCurrentMember") isCurrentMember: Boolean = true,
    @Query("skip") skip: Int = 0,
    @Query("take") take: Int = 12,
  ): ParliamentMembersSearchResponse

  @GET("api/Location/Constituency/Search")
  suspend fun searchConstituencies(
    @Query("searchText") searchText: String,
    @Query("skip") skip: Int = 0,
    @Query("take") take: Int = 5,
  ): ParliamentConstituencySearchResponse

  @GET("api/Members/{id}/Contact")
  suspend fun getMemberContact(
    @Path("id") memberId: Int,
  ): ParliamentContactResponse
}

class UkParliamentClient(
  private val service: UkParliamentService = createDefaultService(),
) {
  suspend fun lookupByQuery(query: String, houseFilter: Int?): Result<List<ParliamentContact>> = runCatching {
    val trimmed = query.trim()
    val results = mutableListOf<ParliamentContact>()

    // 1. Live Members/Search query
    val memberResp = service.searchMembers(
      name = trimmed.takeIf { it.isNotEmpty() },
      house = houseFilter,
      isCurrentMember = true,
      take = 8,
    )
    memberResp.items.mapNotNull { it.value }.forEach { member ->
      val contactInfo = runCatching { service.getMemberContact(member.id) }.getOrNull()
        ?.value
        ?.firstOrNull { !it.email.isNullOrBlank() || !it.phone.isNullOrBlank() }
      val houseInt = member.latestHouseMembership?.house ?: houseFilter ?: 1
      val houseName = if (houseInt == 2) "House of Lords" else "House of Commons"
      val defaultAddress = if (houseInt == 2) {
        "House of Lords, London SW1A 0AA"
      } else {
        "House of Commons, London SW1A 0AA"
      }
      results += ParliamentContact(
        id = "live-mp-${member.id}",
        name = member.nameDisplayAs.orEmpty().ifBlank { "Member #${member.id}" },
        house = houseName,
        party = member.latestParty?.name.orEmpty().ifBlank { "Independent / Crossbench" },
        seat = member.latestHouseMembership?.membershipFrom.orEmpty().ifBlank { houseName },
        email = contactInfo?.email.orEmpty(),
        phone = contactInfo?.phone.orEmpty(),
        address = listOfNotNull(contactInfo?.line1, contactInfo?.postcode)
          .joinToString(", ")
          .ifBlank { defaultAddress },
        profileUrl = "https://members.parliament.uk/member/${member.id}/contact",
        source = "Live members-api.parliament.uk",
      )
    }

    // 2. Also query Constituency search if query looks like a place or postcode
    if (trimmed.length >= 3) {
      val constResp = runCatching { service.searchConstituencies(trimmed, take = 3) }.getOrNull()
      constResp?.items?.mapNotNull { it.value }?.forEach { constituency ->
        val rep = constituency.currentRepresentation?.member?.value
        if (rep != null && results.none { it.id == "live-mp-${rep.id}" }) {
          val contactInfo = runCatching { service.getMemberContact(rep.id) }.getOrNull()
            ?.value
            ?.firstOrNull { !it.email.isNullOrBlank() || !it.phone.isNullOrBlank() }
          results += ParliamentContact(
            id = "live-const-${rep.id}",
            name = rep.nameDisplayAs.orEmpty().ifBlank { "MP #${rep.id}" },
            house = "House of Commons",
            party = rep.latestParty?.name.orEmpty().ifBlank { "MP" },
            seat = constituency.name.orEmpty(),
            email = contactInfo?.email.orEmpty(),
            phone = contactInfo?.phone.orEmpty(),
            address = "House of Commons, London SW1A 0AA",
            profileUrl = "https://members.parliament.uk/member/${rep.id}/contact",
            source = "Live Constituency Lookup",
          )
        }
      }
    }
    results
  }

  companion object {
    private const val BASE_URL = "https://members-api.parliament.uk/"

    fun createDefaultService(): UkParliamentService {
      val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
      val client = com.example.core.security.I2pTransportManager.buildGuardedOkHttpClient(
        connectTimeoutSec = 12L,
        readTimeoutSec = 15L,
        extraInterceptors = listOf(
          HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
          }
        ),
      )
      return Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(UkParliamentService::class.java)
    }
  }
}
