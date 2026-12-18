package com.wokant.luminostudy.features.guardianfinance

import javax.inject.Provider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianFinanceRepositoryTest {
    @Test fun rejectsRedirectAndInvalidContextBeforeCallingApi() = runBlocking {
        MockWebServer().use { destination ->
            MockWebServer().use { source ->
                destination.start()
                source.enqueue(MockResponse().setResponseCode(302)
                    .setHeader("Location", destination.url("/other")))
                val repo = repository(source)
                assertTrue(runCatching { repo.summary(" ", "child", null) }.isFailure)
                assertTrue(runCatching { repo.payment("school", "", "p") }.isFailure)
                assertEquals(0, source.requestCount)
                assertTrue(runCatching { repo.summary("school", "child", null) }.isFailure)
                assertEquals("school", source.takeRequest().getHeader("X-School-Id"))
                assertEquals(0, destination.requestCount)
            }
        }
    }
    private fun repository(server: MockWebServer) = RemoteGuardianFinanceRepository(
        createGuardianFinanceApi(server.url("/api/v1/").toString(), Json { ignoreUnknownKeys = true }, Provider { OkHttpClient() })
    )

    @Test fun obligationsPreserveDecimalAndScopeFilters() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"data":[{"id":"charge","description":"Synthetic","originalAmount":"123456789.1234","balance":"0.10","currency":"COP","status":"PENDING","totalPaid":"1.00","totalAdjusted":"0.00","dueAt":null}],"page":2,"limit":20,"total":21}"""))
            val result = repository(server).obligations("school", "child", "year", "PENDING", 2)
            val request = server.takeRequest()
            assertEquals("123456789.1234", result.data.first().originalAmount)
            assertEquals("/api/v1/guardian-portal/finance/students/child/obligations?academicYearId=year&status=PENDING&page=2", request.path)
            assertEquals("school", request.getHeader("X-School-Id"))
        }
    }

    @Test fun paymentDetailUsesChildAndRejectsFailure() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403))
            assertTrue(runCatching { repository(server).payment("school", "child", "p") }.isFailure)
            assertEquals("/api/v1/guardian-portal/finance/students/child/payments/p", server.takeRequest().path)
        }
    }
}

private class FinanceProjectionFixture(private val duplicate: Boolean = false) : GuardianFinanceRepository {
    override suspend fun summary(school: String, student: String, year: String?): FinanceSummary = error("unused")
    override suspend fun obligations(school: String, student: String, year: String?, status: String?, page: Int): FinancePage<FinanceObligation> {
        val row = FinanceObligation(if (page == 1 || duplicate) "a" else "b", "Synthetic", "123456789.12",
            "0.10", if (page == 1) "COP" else "USD", if (page == 1) "OVERDUE" else "PENDING", "0.20", "0.00", null)
        return FinancePage(listOf(row), page, 1, 2)
    }
    override suspend fun payments(school: String, student: String, year: String?, status: String?, page: Int): FinancePage<FinancePayment> = error("unused")
    override suspend fun obligation(school: String, student: String, id: String): FinanceObligationDetail = error("unused")
    override suspend fun payment(school: String, student: String, id: String): FinancePaymentDetail = error("unused")
}
class FinanceProjectionTest {
    @Test fun totalsSeparateCurrenciesAndRejectDuplicatePages() = runBlocking {
        val totals = financeCurrencyTotals(FinanceProjectionFixture(), "s", "c", "y")
        assertEquals(listOf("COP", "USD"), totals.map { it.currency })
        assertEquals("0.10", totals[0].overdue.toPlainString())
        assertEquals("123456789.12", totals[1].obligations.toPlainString())
        assertTrue(runCatching { financeCurrencyTotals(FinanceProjectionFixture(true), "s", "c", "y") }.isFailure)
    }
}
