package com.wokant.luminostudy.features.guardianfinance

import com.wokant.luminostudy.network.ApiBaseUrl
import javax.inject.Provider
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query
import javax.inject.Inject
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import retrofit2.Response

@Serializable data class FinanceYear(val id: String, val name: String)
@Serializable data class FinanceTotals(val totalObligations: String, val totalPaid: String,
    val totalAdjusted: String, val balance: String, val overdueAmount: String, val overdueCount: Int)
@Serializable data class FinanceSummary(val academicYears: List<FinanceYear>, val academicYear: FinanceYear?, val summary: FinanceTotals)
@Serializable data class FinanceObligation(val id: String, val description: String, val originalAmount: String,
    val balance: String, val currency: String, val status: String, val totalPaid: String, val totalAdjusted: String, val dueAt: String?)
@Serializable data class FinancePayment(val id: String, val amount: String, val currency: String,
    val paymentDate: String, val status: String, val method: String)
@Serializable data class FinancePage<T>(val data: List<T>, val page: Int, val limit: Int, val total: Int)
@Serializable data class FinanceAllocation(val chargeId: String, val concept: String, val amount: String, val balance: String)
@Serializable data class FinancePaymentDetail(val payment: FinancePayment, val allocations: List<FinanceAllocation>)
@Serializable data class FinanceObligationDetail(val id: String, val description: String, val originalAmount: String,
    val balance: String, val currency: String, val status: String, val totalPaid: String, val totalAdjusted: String)

interface GuardianFinanceRepository {
    suspend fun summary(school: String, student: String, year: String?): FinanceSummary
    suspend fun obligations(school: String, student: String, year: String?, status: String?, page: Int): FinancePage<FinanceObligation>
    suspend fun payments(school: String, student: String, year: String?, status: String?, page: Int): FinancePage<FinancePayment>
    suspend fun obligation(school: String, student: String, id: String): FinanceObligationDetail
    suspend fun payment(school: String, student: String, id: String): FinancePaymentDetail
}
class RemoteGuardianFinanceRepository @Inject constructor(private val api: GuardianFinanceApi) : GuardianFinanceRepository {
    private suspend fun <T> request(school: String, student: String, call: suspend () -> Response<T>): T {
        require(school.isNotBlank() && student.isNotBlank())
        val response = call()
        return response.body()?.takeIf { response.isSuccessful } ?: throw IllegalStateException("Finance request failed")
    }
    override suspend fun summary(school: String, student: String, year: String?) =
        request(school, student) { api.financeSummary(school, student, year) }
    override suspend fun obligations(school: String, student: String, year: String?, status: String?, page: Int) =
        request(school, student) { api.financeObligations(school, student, year, status, page) }
    override suspend fun payments(school: String, student: String, year: String?, status: String?, page: Int) =
        request(school, student) { api.financePayments(school, student, year, status, page) }
    override suspend fun obligation(school: String, student: String, id: String) =
        request(school, student) { api.financeObligation(school, student, id) }
    override suspend fun payment(school: String, student: String, id: String) =
        request(school, student) { api.financePayment(school, student, id) }
}

data class FinanceCurrencyTotals(
    val currency: String,
    val obligations: java.math.BigDecimal = java.math.BigDecimal.ZERO,
    val paid: java.math.BigDecimal = java.math.BigDecimal.ZERO,
    val adjusted: java.math.BigDecimal = java.math.BigDecimal.ZERO,
    val balance: java.math.BigDecimal = java.math.BigDecimal.ZERO,
    val overdue: java.math.BigDecimal = java.math.BigDecimal.ZERO,
)

suspend fun financeCurrencyTotals(repository: GuardianFinanceRepository, school: String,
    student: String, year: String): List<FinanceCurrencyTotals> {
    val totals = mutableMapOf<String, FinanceCurrencyTotals>()
    val seen = mutableSetOf<String>()
    var page = 1
    var expected: Int? = null
    val decimalPattern = Regex("-?[0-9]+(\\.[0-9]+)?")
    fun amount(value: String): java.math.BigDecimal {
        require(decimalPattern.matches(value))
        return value.toBigDecimal()
    }
    while (true) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        require(page <= 100)
        val result = repository.obligations(school, student, year, null, page)
        require(result.page == page && result.limit > 0 && result.total in 0..10_000)
        require(result.data.size <= result.limit)
        require(expected == null || expected == result.total)
        expected = result.total
        require(result.data.isNotEmpty() || seen.size == result.total)
        for (row in result.data) {
            require(seen.add(row.id))
            if (row.status == "CANCELLED") continue
            val t = totals[row.currency] ?: FinanceCurrencyTotals(row.currency)
            totals[row.currency] = t.copy(
                obligations = t.obligations + amount(row.originalAmount),
                paid = t.paid + amount(row.totalPaid),
                adjusted = t.adjusted + amount(row.totalAdjusted),
                balance = t.balance + amount(row.balance),
                overdue = t.overdue + if (row.status == "OVERDUE") amount(row.balance) else java.math.BigDecimal.ZERO,
            )
        }
        require(seen.size <= result.total)
        if (seen.size == result.total) break
        page++
    }
    return totals.values.sortedBy { it.currency }
}

interface GuardianFinanceApi {
    @GET("guardian-portal/finance/students/{student}/summary")
    suspend fun financeSummary(@Header("X-School-Id") school: String, @Path("student") student: String,
        @Query("academicYearId") year: String?): Response<FinanceSummary>
    @GET("guardian-portal/finance/students/{student}/obligations")
    suspend fun financeObligations(@Header("X-School-Id") school: String, @Path("student") student: String,
        @Query("academicYearId") year: String?, @Query("status") status: String?, @Query("page") page: Int): Response<FinancePage<FinanceObligation>>
    @GET("guardian-portal/finance/students/{student}/payments")
    suspend fun financePayments(@Header("X-School-Id") school: String, @Path("student") student: String,
        @Query("academicYearId") year: String?, @Query("paymentStatus") status: String?, @Query("page") page: Int): Response<FinancePage<FinancePayment>>
    @GET("guardian-portal/finance/students/{student}/obligations/{id}")
    suspend fun financeObligation(@Header("X-School-Id") school: String, @Path("student") student: String, @Path("id") id: String): Response<FinanceObligationDetail>
    @GET("guardian-portal/finance/students/{student}/payments/{id}")
    suspend fun financePayment(@Header("X-School-Id") school: String, @Path("student") student: String, @Path("id") id: String): Response<FinancePaymentDetail>

}

fun createGuardianFinanceApi(baseUrl: String?, json: Json, client: Provider<OkHttpClient>): GuardianFinanceApi =
    Retrofit.Builder().baseUrl(ApiBaseUrl.requireConfigured(baseUrl))
        .client(client.get().newBuilder().cache(null).followRedirects(false).followSslRedirects(false).build())
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build().create(GuardianFinanceApi::class.java)
